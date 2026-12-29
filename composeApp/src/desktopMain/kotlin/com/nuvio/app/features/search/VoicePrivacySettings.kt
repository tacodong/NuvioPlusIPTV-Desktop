package com.nuvio.app.features.search

import com.nuvio.app.features.player.desktop.DesktopHostOs

/** The system settings page that fixes a voice search [status], or null when no privacy setting would. */
internal fun voicePrivacyPage(os: DesktopHostOs, status: String): String? = when (os) {
    DesktopHostOs.MACOS -> when (status) {
        "mic_permission" -> "x-apple.systempreferences:com.apple.preference.security?Privacy_Microphone"
        "speech_permission" -> "x-apple.systempreferences:com.apple.preference.security?Privacy_SpeechRecognition"
        else -> null
    }
    DesktopHostOs.WINDOWS -> when (status) {
        "mic_permission" -> "ms-settings:privacy-microphone"
        "online_privacy" -> "ms-settings:privacy-speech"
        else -> null
    }
    else -> null
}

internal fun openVoicePrivacyPage(page: String) {
    val opener = if (DesktopHostOs.current == DesktopHostOs.WINDOWS) "explorer.exe" else "open"
    runCatching { ProcessBuilder(opener, page).start() }
}
