package com.nuvio.app.features.search

import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.width
import com.nuvio.app.core.ui.NuvioTheme
import org.junit.Rule
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

// The first four cases match Android TV's VoiceSearchLanguageCodeTest.kt.
class VoiceSearchLanguageCodeTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun aLanguageShowsItsCodeWithoutTheRegion() {
        val chosen = listOf("en-US", "hu-HU", "yue-HK")
        assertEquals(listOf("EN", "HU", "YUE"), chosen.map { voiceSearchLanguageCode(it, chosen) })
    }

    @Test
    fun twoPickedVersionsOfALanguageShowTheirRegions() {
        val chosen = listOf("en-US", "en-GB", "zh-CN")
        assertEquals(listOf("EN-US", "EN-GB", "ZH"), chosen.map { voiceSearchLanguageCode(it, chosen) })
    }

    @Test
    fun hebrewAndIndonesianUseTheirCurrentCodes() {
        assertEquals("HE", voiceSearchLanguageCode("he-IL", listOf("he-IL")))
        assertEquals("ID", voiceSearchLanguageCode("id-ID", listOf("id-ID")))
    }

    @Test
    fun everyOfferedLanguageCanBeToldApartAndFitsTheButton() {
        val codes = tvLanguageOptions.map { voiceSearchLanguageCode(it, tvLanguageOptions) }
        assertEquals(codes.size, codes.toSet().size)
        assertTrue(codes.all { it.length <= 5 })
    }

    @Test
    fun theButtonKeepsItsWidthWhenTheLanguageChanges() {
        var active by mutableStateOf(DEVICE_LANGUAGE)
        compose.setContent {
            NuvioTheme { Row { VoiceSearchLanguageChip(active, listOf(DEVICE_LANGUAGE) + tvLanguageOptions, false, {}, {}) } }
        }
        fun width(label: String) = compose.onNode(hasText(label) and hasClickAction()).getUnclippedBoundsInRoot().width
        val auto = width("Auto")
        for (tag in tvLanguageOptions) {
            compose.runOnIdle { active = tag }
            val label = voiceSearchLanguageCode(tag, tvLanguageOptions)
            assertEquals(auto, width(label), label)
        }
    }
}
