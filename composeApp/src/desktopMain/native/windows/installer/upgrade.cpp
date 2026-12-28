#include <windows.h>
#include <msiquery.h>
#include <shlobj.h>
#include <wrl/client.h>
#include <cwchar>
#include <string>
#include <vector>

namespace {
using Microsoft::WRL::ComPtr;

constexpr const wchar_t* productKeys[] = {
    L"SOFTWARE\\Nuvio Media\\Nuvio",
    L"SOFTWARE\\Nuvio Media\\Nuvio+IPTV",
};
constexpr wchar_t cleanupPrefix[] = L"RM_RF";
constexpr DWORD cleanupPrefixLength = ARRAYSIZE(cleanupPrefix) - 1;
constexpr DWORD cleanupValueLength = cleanupPrefixLength + 32;

LSTATUS removeCleanupValues(HKEY key) {
    DWORD valueCount = 0;
    auto result = RegQueryInfoKeyW(key, nullptr, nullptr, nullptr, nullptr, nullptr, nullptr,
        &valueCount, nullptr, nullptr, nullptr, nullptr);
    if (result != ERROR_SUCCESS) return result;

    // Walk backwards so removing a value does not skip entries still to be checked.
    while (valueCount > 0) {
        wchar_t name[cleanupValueLength + 1];
        DWORD length = ARRAYSIZE(name);
        result = RegEnumValueW(key, --valueCount, name, &length, nullptr, nullptr, nullptr, nullptr);
        if (result == ERROR_MORE_DATA) continue;
        if (result != ERROR_SUCCESS) return result;
        if (length != cleanupValueLength ||
            std::wcsncmp(name, cleanupPrefix, cleanupPrefixLength) != 0 ||
            std::wcsspn(name + cleanupPrefixLength, L"0123456789ABCDEF") != 32) continue;

        result = RegDeleteValueW(key, name);
        if (result != ERROR_SUCCESS && result != ERROR_FILE_NOT_FOUND) return result;
        const auto check = RegQueryValueExW(key, name, nullptr, nullptr, nullptr, nullptr);
        if (check != ERROR_FILE_NOT_FOUND) return ERROR_ACCESS_DENIED;
    }
    return ERROR_SUCCESS;
}

LSTATUS disableCleanup(HKEY product, const wchar_t* version) {
    HKEY key;
    auto result = RegOpenKeyExW(product, version, 0, KEY_QUERY_VALUE | KEY_SET_VALUE | KEY_WOW64_64KEY, &key);
    if (result != ERROR_SUCCESS) return result;

    result = removeCleanupValues(key);
    RegCloseKey(key);
    return result;
}

LSTATUS disableLegacyCleanup(const wchar_t* productKey) {
    HKEY product;
    auto result = RegOpenKeyExW(HKEY_LOCAL_MACHINE, productKey, 0, KEY_ENUMERATE_SUB_KEYS | KEY_WOW64_64KEY, &product);
    if (result == ERROR_FILE_NOT_FOUND) return ERROR_SUCCESS;
    if (result != ERROR_SUCCESS) return result;

    for (DWORD index = 0; ; ++index) {
        wchar_t version[256];
        DWORD size = ARRAYSIZE(version);
        result = RegEnumKeyExW(product, index, version, &size, nullptr, nullptr, nullptr, nullptr);
        if (result == ERROR_NO_MORE_ITEMS) {
            result = ERROR_SUCCESS;
            break;
        }
        if (result != ERROR_SUCCESS) break;
        result = disableCleanup(product, version);
        if (result != ERROR_SUCCESS) break;
    }
    RegCloseKey(product);
    return result;
}

struct ComScope {
    HRESULT result = CoInitializeEx(nullptr, COINIT_APARTMENTTHREADED);
    ~ComScope() { if (SUCCEEDED(result)) CoUninitialize(); }
};

std::vector<std::wstring> sharedShortcuts() {
    std::vector<std::wstring> paths;
    const auto add = [&](REFKNOWNFOLDERID folder, const wchar_t* name) {
        PWSTR root = nullptr;
        if (SUCCEEDED(SHGetKnownFolderPath(folder, 0, nullptr, &root))) {
            const auto path = std::wstring(root) + name;
            if (GetFileAttributesW(path.c_str()) != INVALID_FILE_ATTRIBUTES) paths.push_back(path);
        }
        CoTaskMemFree(root);
    };
    // The shortcuts are named after the app, and an upgrade can start from either name.
    for (const auto* name : { L"\\Nuvio+IPTV.lnk", L"\\Nuvio.lnk" }) {
        add(FOLDERID_PublicDesktop, name);
        add(FOLDERID_CommonPrograms, (std::wstring(L"\\Nuvio") + name).c_str());
    }
    return paths;
}

ComPtr<IShellLinkW> openShortcut(const std::wstring& path, DWORD mode) {
    ComPtr<IShellLinkW> link;
    ComPtr<IPersistFile> file;
    if (FAILED(CoCreateInstance(CLSID_ShellLink, nullptr, CLSCTX_INPROC_SERVER, IID_PPV_ARGS(&link))) ||
        FAILED(link.As(&file)) || FAILED(file->Load(path.c_str(), mode))) return nullptr;
    return link;
}

std::wstring shortcutIcon() {
    for (const auto& path : sharedShortcuts()) {
        const auto link = openShortcut(path, STGM_READ);
        wchar_t icon[MAX_PATH] = {};
        int index = 0;
        if (link && link->GetIconLocation(icon, ARRAYSIZE(icon), &index) == S_OK && icon[0] &&
            GetFileAttributesW(icon) != INVALID_FILE_ATTRIBUTES) return icon;
    }
    return {};
}

void setShortcutIcon(const std::wstring& icon) {
    for (const auto& path : sharedShortcuts()) {
        const auto link = openShortcut(path, STGM_READWRITE);
        ComPtr<IPersistFile> file;
        if (link && SUCCEEDED(link->SetIconLocation(icon.c_str(), 0)) && SUCCEEDED(link.As(&file))) {
            file->Save(path.c_str(), TRUE);
        }
    }
}

std::wstring property(MSIHANDLE install, const wchar_t* name) {
    wchar_t empty[1] = {};
    DWORD size = 0;
    if (MsiGetPropertyW(install, name, empty, &size) != ERROR_MORE_DATA) return {};
    std::wstring value(++size, L'\0');
    if (MsiGetPropertyW(install, name, &value[0], &size) != ERROR_SUCCESS) return {};
    value.resize(size);
    return value;
}
}

extern "C" __declspec(dllexport) UINT __stdcall DisableLegacyCleanup(MSIHANDLE install) {
    for (const auto* productKey : productKeys) {
        const auto result = disableLegacyCleanup(productKey);
        if (result == ERROR_SUCCESS) continue;

        PMSIHANDLE message = MsiCreateRecord(1);
        MsiRecordSetStringW(message, 0, L"Setup stopped to protect your files. The previous installation could not be updated safely (Windows error [1]). Please contact support before uninstalling.");
        MsiRecordSetInteger(message, 1, result);
        MsiProcessMessage(install, INSTALLMESSAGE_ERROR, message);
        return ERROR_INSTALL_FAILURE;
    }
    return ERROR_SUCCESS;
}

extern "C" __declspec(dllexport) UINT __stdcall SaveShortcutIcon(MSIHANDLE install) {
    ComScope com;
    const auto icon = shortcutIcon();
    if (!icon.empty()) MsiSetPropertyW(install, L"RestoreShortcutIcon", icon.c_str());
    return ERROR_SUCCESS;
}

extern "C" __declspec(dllexport) UINT __stdcall RestoreShortcutIcon(MSIHANDLE install) {
    ComScope com;
    const auto icon = property(install, L"CustomActionData");
    if (!icon.empty()) setShortcutIcon(icon);
    return ERROR_SUCCESS;
}
