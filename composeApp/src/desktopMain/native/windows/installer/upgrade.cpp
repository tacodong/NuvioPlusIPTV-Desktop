#include <windows.h>
#include <msiquery.h>
#include <cwchar>

namespace {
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
