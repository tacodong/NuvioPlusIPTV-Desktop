#pragma once

// Windows' media keys and the media panel beside the volume slider, as macOS has in Control Center.
// Include after <windows.h> and the classic COM headers.
#include <systemmediatransportcontrolsinterop.h>
#include <winrt/Windows.Foundation.h>
#include <winrt/Windows.Media.h>
#include <winrt/Windows.Storage.Streams.h>

#include <algorithm>
#include <chrono>
#include <cmath>
#include <functional>
#include <string>

enum class MediaKey { Play, Pause, Next, Previous };

// Everything but the key callback runs on the thread that made the window. Nothing here throws:
// a PC without these controls plays as before.
class WindowsMediaControls {
public:
    // The window must be a top-level one of its own. Keys arrive on a Windows thread.
    void start(HWND window, std::function<void(MediaKey)> onKey) {
        try {
            namespace Media = winrt::Windows::Media;
            auto interop = winrt::get_activation_factory<
                Media::SystemMediaTransportControls, ISystemMediaTransportControlsInterop>();
            winrt::check_hresult(interop->GetForWindow(
                window, winrt::guid_of<Media::SystemMediaTransportControls>(), winrt::put_abi(controls)));
            controls.IsPlayEnabled(true);
            controls.IsPauseEnabled(true);
            controls.IsNextEnabled(true);
            controls.IsPreviousEnabled(true);
            pressed = controls.ButtonPressed(winrt::auto_revoke, [onKey](auto &&, const auto &args) {
                switch (args.Button()) {
                    case Media::SystemMediaTransportControlsButton::Play: onKey(MediaKey::Play); break;
                    case Media::SystemMediaTransportControlsButton::Pause: onKey(MediaKey::Pause); break;
                    case Media::SystemMediaTransportControlsButton::Next: onKey(MediaKey::Next); break;
                    case Media::SystemMediaTransportControlsButton::Previous: onKey(MediaKey::Previous); break;
                    default: break;
                }
            });
            showText(L"", L"", L"");
            controls.IsEnabled(true);
        } catch (const winrt::hresult_error &) {
            stop();
        }
    }

    void stop() {
        pressed = {};
        if (!controls) return;
        try {
            controls.DisplayUpdater().ClearAll();
            controls.DisplayUpdater().Update();
            controls.PlaybackStatus(winrt::Windows::Media::MediaPlaybackStatus::Closed);
            controls.IsEnabled(false);
        } catch (const winrt::hresult_error &) {
        }
        controls = nullptr;
    }

    void showText(const std::wstring &title, const std::wstring &subtitle, const std::wstring &pictureUrl) {
        if (!controls) return;
        try {
            auto display = controls.DisplayUpdater();
            display.ClearAll();
            display.Type(winrt::Windows::Media::MediaPlaybackType::Video);
            display.VideoProperties().Title(title.empty() ? L"Nuvio" : title);
            display.VideoProperties().Subtitle(subtitle);
            try {
                if (!pictureUrl.empty()) {
                    display.Thumbnail(winrt::Windows::Storage::Streams::RandomAccessStreamReference::CreateFromUri(
                        winrt::Windows::Foundation::Uri(pictureUrl)));
                }
            } catch (const winrt::hresult_error &) {
                // An address Windows cannot open leaves the title without a picture.
            }
            display.Update();
        } catch (const winrt::hresult_error &) {
        }
    }

    // Called twice a second. Windows moves the position on by itself, so only changes and jumps are sent.
    void showState(bool paused, double durationSeconds, double positionSeconds) {
        if (!controls) return;
        const auto now = std::chrono::steady_clock::now();
        const double duration = std::isfinite(durationSeconds) ? std::max(durationSeconds, 0.0) : 0.0;
        const double position = std::isfinite(positionSeconds) ? std::clamp(positionSeconds, 0.0, duration) : 0.0;
        const double elapsed = shownPaused ? 0.0 : std::chrono::duration<double>(now - shownAt).count();
        const bool first = shownAt == std::chrono::steady_clock::time_point{};
        if (!first && paused == shownPaused && std::abs(duration - shownDuration) <= 0.5 &&
            std::abs(position - (shownPosition + elapsed)) <= 2.0 && elapsed < 5.0) return;
        shownPaused = paused;
        shownDuration = duration;
        shownPosition = position;
        shownAt = now;
        try {
            using Status = winrt::Windows::Media::MediaPlaybackStatus;
            controls.PlaybackStatus(paused ? Status::Paused : Status::Playing);
            winrt::Windows::Media::SystemMediaTransportControlsTimelineProperties timeline;
            timeline.EndTime(toTimeSpan(duration));
            timeline.MaxSeekTime(toTimeSpan(duration));
            timeline.Position(toTimeSpan(position));
            controls.UpdateTimelineProperties(timeline);
        } catch (const winrt::hresult_error &) {
        }
    }

private:
    static winrt::Windows::Foundation::TimeSpan toTimeSpan(double seconds) {
        return std::chrono::duration_cast<winrt::Windows::Foundation::TimeSpan>(std::chrono::duration<double>(seconds));
    }

    winrt::Windows::Media::SystemMediaTransportControls controls{nullptr};
    winrt::Windows::Media::SystemMediaTransportControls::ButtonPressed_revoker pressed;
    bool shownPaused = true;
    double shownDuration = 0.0;
    double shownPosition = 0.0;
    std::chrono::steady_clock::time_point shownAt{};
};
