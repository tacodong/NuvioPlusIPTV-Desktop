package com.nuvio.app.features.search

import com.nuvio.app.features.player.desktop.DesktopHostOs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class VoicePrivacySettingsTest {
    @Test
    fun eachPermissionOpensItsOwnPage() {
        assertEquals("x-apple.systempreferences:com.apple.preference.security?Privacy_Microphone",
            voicePrivacyPage(DesktopHostOs.MACOS, "mic_permission"))
        assertEquals("x-apple.systempreferences:com.apple.preference.security?Privacy_SpeechRecognition",
            voicePrivacyPage(DesktopHostOs.MACOS, "speech_permission"))
        assertEquals("ms-settings:privacy-microphone", voicePrivacyPage(DesktopHostOs.WINDOWS, "mic_permission"))
        assertEquals("ms-settings:privacy-speech", voicePrivacyPage(DesktopHostOs.WINDOWS, "online_privacy"))
    }

    @Test
    fun otherErrorsOfferNoSettingsButton() {
        for (status in listOf("no_mic", "failed", "unavailable", "language")) {
            assertNull(voicePrivacyPage(DesktopHostOs.MACOS, status))
            assertNull(voicePrivacyPage(DesktopHostOs.WINDOWS, status))
        }
    }
}
