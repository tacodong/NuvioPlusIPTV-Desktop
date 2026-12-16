package com.nuvio.app.features.settings

import kotlin.test.Test
import kotlin.test.assertEquals

class TmdbLanguagePickerTest {
    @Test
    fun metadataChoiceMatchesExistingRegionalSpellingAndRetainsUnlistedCodes() {
        val brazil = TmdbLanguageChoice("pt-BR", "Portuguese (Brazil)")
        val choices = listOf(brazil)

        assertEquals(brazil, tmdbLanguageChoice(choices, "pt_br"))
        assertEquals(TmdbLanguageChoice("fr-CA", "fr-CA"), tmdbLanguageChoice(choices, "fr-CA"))
    }

    @Test
    fun originalCodesKeepTheExistingTwoLetterContractAndBlankMeansAll() {
        assertEquals(emptyList(), tmdbOriginalLanguageCodes(""))
        assertEquals(listOf("ja", "zh"), tmdbOriginalLanguageCodes(" ZH, ja, zh, zh-TW, yue "))
    }
}
