package com.nuvio.app.features.search

import kotlin.test.Test
import kotlin.test.assertEquals

class VoiceSearchLanguagesTest {
    @Test fun defaultsToAutoAndCyclesInPickOrder() {
        val auto = VoiceSearchLanguages.normalize(emptyList(), "en-GB")
        assertEquals(DEVICE_LANGUAGE, auto.active)
        assertEquals(auto, auto.cycle())
        val picks = VoiceSearchLanguages.normalize(listOf("en-GB", "fr-FR", "en-GB", DEVICE_LANGUAGE), "fr-FR")
        assertEquals(listOf("en-GB", "fr-FR", DEVICE_LANGUAGE), picks.chosen)
        assertEquals(DEVICE_LANGUAGE, picks.cycle().active)
        assertEquals("en-GB", picks.cycle().cycle().active)
        assertEquals(picks, picks.cycle().cycle().cycle())
        assertEquals("fr-FR", VoiceSearchLanguages.normalize(listOf("fr-FR"), "en-GB").active)
    }

    @Test fun matchesNativeLocaleIdentifiersWithoutGuessingRegionsOrChineseScripts() {
        assertEquals(
            mapOf(DEVICE_LANGUAGE to "", "en-GB" to "en_GB", "zh-TW" to "zh_Hant_TW", "he-IL" to "iw_IL"),
            supportedVoiceSearchLanguages(listOf("en_GB", "en-AU", "zh_Hans_TW", "zh_Hant_TW", "iw_IL")),
        )
        assertEquals(mapOf(DEVICE_LANGUAGE to ""), supportedVoiceSearchLanguages(emptyList()))
    }
}
