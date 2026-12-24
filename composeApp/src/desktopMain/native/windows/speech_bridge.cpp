#include <jni.h>
#include <mmdeviceapi.h>
#include <winrt/Windows.Foundation.Collections.h>
#include <winrt/Windows.Globalization.h>
#include <winrt/Windows.Media.SpeechRecognition.h>
#include <atomic>
#include <chrono>
#include <memory>
#include <mutex>
#include <thread>
#include <vector>
#include <string>
#include <cstdint>

namespace {
using namespace winrt;
using namespace Windows::Foundation;
using namespace Windows::Globalization;
using namespace Windows::Media::SpeechRecognition;
using namespace std::chrono_literals;

struct Apartment {
    Apartment() { init_apartment(apartment_type::multi_threaded); }
    ~Apartment() { uninit_apartment(); }
};

struct Session {
    std::atomic<bool> cancelled{false};
    std::mutex mutex;
    std::wstring status = L"listening", transcript;

    void hypothesis(const hstring& text) {
        std::lock_guard lock(mutex);
        if (status == L"listening" && !text.empty()) transcript.assign(text.c_str(), text.size());
    }
    void finish(const wchar_t* code, const hstring& text = {}) {
        std::lock_guard lock(mutex);
        if (!text.empty()) transcript.assign(text.c_str(), text.size());
        status = code;
    }
};

// Called on Compose's UI thread. The MTA worker and WinRT callbacks only use their own session.
std::shared_ptr<Session> current;
std::mutex microphoneSession;

std::wstring fromJava(JNIEnv* env, jstring text) {
    const jchar* chars = env->GetStringChars(text, nullptr);
    if (!chars) return {};
    std::wstring result(chars, chars + env->GetStringLength(text));
    env->ReleaseStringChars(text, chars);
    return result;
}

jstring toJava(JNIEnv* env, const std::wstring& text) {
    std::vector<jchar> chars(text.begin(), text.end());
    return env->NewString(chars.data(), static_cast<jsize>(chars.size()));
}

bool hasMicrophone() {
    auto enumerator = create_instance<IMMDeviceEnumerator>(__uuidof(MMDeviceEnumerator));
    com_ptr<IMMDevice> endpoint;
    HRESULT result = enumerator->GetDefaultAudioEndpoint(eCapture, eCommunications, endpoint.put());
    const auto notFound = HRESULT_FROM_WIN32(ERROR_NOT_FOUND);
    if (result == notFound) result = enumerator->GetDefaultAudioEndpoint(eCapture, eConsole, endpoint.put());
    if (result == notFound) return false;
    check_hresult(result);
    return true;
}

// Keep all WinRT calls, including cancellation, in the worker's apartment.
template<typename Result>
Result await(const IAsyncOperation<Result>& operation, const Session& session,
             std::chrono::steady_clock::time_point deadline) {
    while (operation.Status() == AsyncStatus::Started) {
        if (session.cancelled || std::chrono::steady_clock::now() >= deadline) {
            operation.Cancel();
            throw hresult_canceled();
        }
        std::this_thread::sleep_for(30ms);
    }
    return operation.GetResults();
}

const wchar_t* statusCode(SpeechRecognitionResultStatus status) {
    switch (status) {
        case SpeechRecognitionResultStatus::Success: return L"done";
        case SpeechRecognitionResultStatus::TopicLanguageNotSupported: return L"language";
        case SpeechRecognitionResultStatus::MicrophoneUnavailable: return L"no_mic";
        default: return L"failed";
    }
}

void recognize(const std::shared_ptr<Session>& session, const std::wstring& tag) {
    std::lock_guard captureLock(microphoneSession);
    if (session->cancelled) return;
    bool selectingLanguage = false;
    try {
        Apartment apartment;
        if (!hasMicrophone()) { session->finish(L"no_mic"); return; }
        selectingLanguage = !tag.empty();
        SpeechRecognizer recognizer = tag.empty() ? SpeechRecognizer() : SpeechRecognizer(Language(tag));
        selectingLanguage = false;
        recognizer.Constraints().Append(SpeechRecognitionTopicConstraint(SpeechRecognitionScenario::Dictation, L"nuvio"));
        recognizer.Timeouts().InitialSilenceTimeout(7s);
        recognizer.Timeouts().EndSilenceTimeout(2s);
        recognizer.Timeouts().BabbleTimeout(7s);
        const auto compiled = await(recognizer.CompileConstraintsAsync(), *session, std::chrono::steady_clock::now() + 20s);
        if (compiled.Status() != SpeechRecognitionResultStatus::Success) {
            session->finish(statusCode(compiled.Status()));
            return;
        }
        if (session->cancelled) return;
        auto hypothesis = recognizer.HypothesisGenerated(auto_revoke, [weak = std::weak_ptr<Session>(session)](auto&&, const auto& args) {
            if (auto target = weak.lock()) target->hypothesis(args.Hypothesis().Text());
        });
        const auto result = await(recognizer.RecognizeAsync(), *session, std::chrono::steady_clock::now() + 45s);
        session->finish(statusCode(result.Status()), result.Text());
    } catch (const hresult_error& error) {
        constexpr uint32_t speechPrivacyPolicyNotAccepted = 0x80045509u;
        const auto code = error.code();
        if (session->cancelled) return;
        if (static_cast<uint32_t>(code.value) == speechPrivacyPolicyNotAccepted) session->finish(L"online_privacy");
        else if (code == E_ACCESSDENIED) session->finish(L"mic_permission");
        else if (selectingLanguage || code == HRESULT_FROM_WIN32(ERROR_NOT_FOUND)) session->finish(L"language");
        else session->finish(L"failed");
    } catch (...) {
        session->finish(L"failed");
    }
}
}

extern "C" JNIEXPORT jobjectArray JNICALL
Java_com_nuvio_app_features_search_NativeVoiceSearch_supportedLocales(JNIEnv* env, jobject) {
    // A dedicated thread avoids conflicts with the JVM or UI thread's COM apartment.
    std::vector<std::wstring> tags;
    bool available = false;
    try {
        std::thread worker([&] {
            try {
                Apartment apartment;
                for (const auto& language : SpeechRecognizer::SupportedTopicLanguages()) {
                    tags.emplace_back(language.LanguageTag());
                }
                available = true;
            } catch (...) { }
        });
        worker.join();
    } catch (...) { return nullptr; }
    if (!available) return nullptr;
    const auto result = env->NewObjectArray(static_cast<jsize>(tags.size()), env->FindClass("java/lang/String"), nullptr);
    for (jsize i = 0; i < static_cast<jsize>(tags.size()); ++i) {
        auto tag = toJava(env, tags[i]);
        env->SetObjectArrayElement(result, i, tag);
        env->DeleteLocalRef(tag);
    }
    return result;
}

extern "C" JNIEXPORT void JNICALL
Java_com_nuvio_app_features_search_NativeVoiceSearch_start(JNIEnv* env, jobject, jstring locale) {
    if (current) current->cancelled = true;
    current = std::make_shared<Session>();
    try {
        std::thread(recognize, current, fromJava(env, locale)).detach();
    } catch (...) { current->finish(L"failed"); }
}

extern "C" JNIEXPORT jobjectArray JNICALL
Java_com_nuvio_app_features_search_NativeVoiceSearch_poll(JNIEnv* env, jobject) {
    std::wstring status = L"done", text;
    if (current) {
        std::lock_guard lock(current->mutex);
        status = current->status;
        text = current->transcript;
    }
    const auto result = env->NewObjectArray(2, env->FindClass("java/lang/String"), nullptr);
    env->SetObjectArrayElement(result, 0, toJava(env, status));
    env->SetObjectArrayElement(result, 1, toJava(env, text));
    return result;
}

extern "C" JNIEXPORT void JNICALL
Java_com_nuvio_app_features_search_NativeVoiceSearch_cancel(JNIEnv*, jobject) {
    if (current) current->cancelled = true;
    current.reset();
}
