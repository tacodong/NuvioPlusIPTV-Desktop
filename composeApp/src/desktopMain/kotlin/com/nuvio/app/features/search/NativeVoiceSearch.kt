package com.nuvio.app.features.search

import com.nuvio.app.features.player.desktop.DesktopHostOs
import com.nuvio.app.features.player.desktop.NativePlayerBridge

internal actual val voiceSearchAvailable: Boolean
    get() = DesktopHostOs.current in listOf(DesktopHostOs.MACOS, DesktopHostOs.WINDOWS)

/** Separate JNI entry points in the existing player library; no player instance is needed. */
internal object NativeVoiceSearch {
    fun availableLocales(): List<String>? {
        if (!voiceSearchAvailable) return null
        return runCatching {
            NativePlayerBridge.ensureLoaded()
            supportedLocales()?.toList()
        }.getOrNull()
    }

    external fun supportedLocales(): Array<String>?
    external fun start(locale: String)
    // [status, transcript]. The transcript is the full current hypothesis, not a delta.
    external fun poll(): Array<String>
    external fun cancel()
}
