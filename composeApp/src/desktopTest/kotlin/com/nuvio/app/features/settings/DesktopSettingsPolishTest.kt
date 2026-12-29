package com.nuvio.app.features.settings

import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlinx.coroutines.test.runTest
import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.dlp_this_phone
import nuvio.composeapp.generated.resources.settings_appearance_app_icon_android_confirmation_message
import org.jetbrains.compose.resources.getString

class DesktopSettingsPolishTest {
    @Test
    fun resolvesDesktopEnglishThroughComposeResources() = runTest {
        val previousLocale = Locale.getDefault()
        try {
            Locale.setDefault(Locale.ENGLISH)
            assertEquals("This computer", getString(Res.string.dlp_this_phone))
            assertEquals(
                "Changing to Original may restart Nuvio.",
                getString(Res.string.settings_appearance_app_icon_android_confirmation_message, "Original"),
            )
            Locale.setDefault(Locale.forLanguageTag("es"))
            assertEquals("Este teléfono", getString(Res.string.dlp_this_phone))
        } finally {
            Locale.setDefault(previousLocale)
        }
    }

    @Test
    fun androidAudioSettingsAreHiddenFromPlaybackAndSearch() {
        assertFalse(showAndroidAudioSettings)
    }
}
