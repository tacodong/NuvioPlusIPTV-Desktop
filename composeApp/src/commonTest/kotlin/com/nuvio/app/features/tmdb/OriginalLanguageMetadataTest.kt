package com.nuvio.app.features.tmdb

import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.Test

class OriginalLanguageMetadataTest {
    private val enabled = OriginalLanguagePreference()
    private val simplified = translation("zh", "CN", "霸王别姬", "两位京剧演员的故事。")
    private val traditional = translation("zh", "TW", "霸王別姬", "兩位京劇演員的故事。")
    private val farewell = TmdbDetailsResponse(
        title = "Farewell My Concubine",
        overview = "Two Peking opera performers.",
        originalLanguage = "zh",
        originalTitle = "霸王别姬",
        translations = TmdbTranslationsResponse(listOf(traditional, simplified))
    )

    @Test
    fun `episode locale follows Chinese script preference and TV origin country`() {
        val preference = OriginalLanguagePreference()
        assertEquals("zh-HK", originalEpisodeLocale(preference, "cn", "CN", "en-US"))
        assertEquals("zh-TW", originalEpisodeLocale(preference, "cn", null, "zh-TW"))
        assertEquals("zh-CN", originalEpisodeLocale(preference, "cn", null, "zh-SG"))
        assertEquals("zh-HK", originalEpisodeLocale(preference, "zh", null, "zh-HK"))
        assertEquals("ko-KR", originalEpisodeLocale(preference, "ko", "KR", "en"))
        assertEquals("ko", originalEpisodeLocale(preference, "ko", null, "en"))
        assertEquals(null, originalEpisodeLocale(preference, "ko", "KR", "ko-KR"))
        assertEquals(null, originalEpisodeLocale(OriginalLanguagePreference(listOf("ja")), "ko", "KR", "en"))
        assertEquals(null, originalEpisodeLocale(null, "ko", "KR", "en"))
    }

    @Test
    fun `original language override uses a typed TMDB key`() {
        val settings = TmdbSettings(
            enabled = true,
            preferOriginalLanguage = true,
            originalLanguageOnly = listOf("ko"),
            originalLanguageOptOut = setOf("tv:118759")
        )
        assertEquals("tv:118759", tmdbOriginalLanguageKey("118759", "series"))
        assertEquals("tv:118759", tmdbOriginalLanguageKey("118759", "tv"))
        assertEquals("movie:118759", tmdbOriginalLanguageKey("118759", "movie"))
        assertEquals(null, settings.originalLanguagePreferenceFor("118759", "series"))
        assertEquals(settings.originalLanguagePreference, settings.originalLanguagePreferenceFor("118759", "movie"))
        assertEquals(settings.originalLanguagePreference, settings.originalLanguagePreferenceFor("118760", "series"))
    }

    @Test
    fun `Farewell My Concubine uses the locale's Chinese variant`() {
        for ((locale, expected) in listOf("en-US" to simplified, "zh-CN" to simplified, "zh-TW" to traditional)) {
            assertEquals(expected.text(), originalLanguageText(farewell, true, locale, enabled))
        }
    }

    @Test
    fun `blank title and synopsis fall back independently`() {
        val blank = farewell.copy(translations = TmdbTranslationsResponse(listOf(translation("zh", "CN", "", "  "))))
        assertEquals(OriginalLanguageText(farewell.originalTitle, null), originalLanguageText(blank, true, "en-US", enabled))
        val overviewOnly = farewell.copy(
            originalTitle = null,
            translations = TmdbTranslationsResponse(listOf(simplified.copy(data = simplified.data?.copy(title = null))))
        )
        assertEquals(OriginalLanguageText(null, simplified.data?.overview), originalLanguageText(overviewOnly, true, "en-US", enabled))
    }

    @Test
    fun `a series uses regional name and synopsis with origin country preferred over production country`() {
        val regional = TmdbTranslation("ko", "KR", TmdbTranslationData(name = "테스트 시리즈", overview = "한국어 줄거리"))
        val other = TmdbTranslation("ko", "US", TmdbTranslationData(name = "Other title", overview = "Other synopsis"))
        val show = TmdbDetailsResponse(
            originalLanguage = "ko",
            originalName = "테스트",
            productionCountries = listOf(TmdbProductionCountry(iso31661 = "KR")),
            translations = TmdbTranslationsResponse(listOf(other, regional))
        )
        assertEquals(OriginalLanguageText(regional.data?.name, regional.data?.overview), originalLanguageText(show, false, "en-US", enabled))
        assertEquals(OriginalLanguageText(other.data?.name, other.data?.overview), originalLanguageText(show.copy(originCountry = listOf("US")), false, "en-US", enabled))
        assertEquals(OriginalLanguageText(show.originalName, null), originalLanguageText(show.copy(translations = null), false, "en-US", enabled))
    }

    @Test
    fun `Cantonese favors Hong Kong by default and honors regional fallbacks`() {
        val hk = translation("cn", "HK", "港版片名", "港版簡介")
        val cantonese = farewell.copy(originalLanguage = "cn", translations = TmdbTranslationsResponse(listOf(simplified, traditional, hk)))
        for ((locale, expected) in listOf("en-US" to hk, "zh-HK" to hk, "zh-TW" to traditional, "zh-SG" to simplified)) {
            assertEquals(expected.text(), originalLanguageText(cantonese, true, locale, enabled))
        }
        assertEquals(hk.text(), originalLanguageText(cantonese.copy(translations = TmdbTranslationsResponse(listOf(simplified, hk))), true, "zh-TW", enabled))
    }

    @Test
    fun `normalized zh allowlist applies to Chinese and Cantonese but not Japanese`() {
        val preference = OriginalLanguagePreference(listOf(" ZH ", "zh", "ja-JP"))
        assertEquals(listOf("zh"), preference.languages)
        for (original in listOf("zh", "cn")) {
            assertEquals(traditional.text(), originalLanguageText(farewell.copy(originalLanguage = original), true, "zh-TW", preference))
        }
        assertFalse(wantsOriginalSearchText(preference, "ja", "en-US"))
    }

    @Test
    fun `empty and invalid-only allowlists are unrestricted`() {
        for (preference in listOf(enabled, OriginalLanguagePreference(listOf("zh-CN", "#z", " ")))) {
            assertEquals(simplified.text(), originalLanguageText(farewell, true, "en-US", preference))
            assertTrue(wantsOriginalSearchText(preference, "ja", "en-US"))
        }
    }

    @Test
    fun `off absent and same-language English leave localized text unchanged`() {
        assertNull(originalLanguageText(farewell, true, "en-US", TmdbSettings(enabled = true).originalLanguagePreference))
        assertNull(originalLanguageText(farewell, true, "en-US", TmdbSettings(preferOriginalLanguage = true).originalLanguagePreference))
        assertNull(originalLanguageText(farewell, true, "en-US", null))
        assertNull(originalLanguageText(farewell.copy(originalLanguage = null), true, "en-US", enabled))
        assertNull(originalLanguageText(farewell.copy(originalLanguage = "en"), true, "en-US", enabled))
    }

    @Test
    fun `logo preference uses Chinese region then rating and keeps the first on ties`() {
        val logos = listOf(
            TmdbImage("/en.png", "en", "US", 5.0),
            TmdbImage("/low.png", "zh", "CN", 1.75),
            TmdbImage("/best.png", "zh", "CN", 3.334),
            TmdbImage("/tie.png", "cn", "CN", 3.334),
            TmdbImage("/tw.png", "cn", "TW", 1.0)
        )
        assertEquals("/best.png", pickOriginalLogo(logos, "zh", "en-US"))
        assertEquals("/tw.png", pickOriginalLogo(logos, "zh", "zh-TW"))
        assertEquals("/tw.png", pickOriginalLogo(logos, "cn", "en-US"))
        assertNull(pickOriginalLogo(logos.take(1), "zh", "en-US"))
    }

    @Test
    fun `cache separates enabled allowlists independent of ordering and duplicates`() {
        val restricted = OriginalLanguagePreference(listOf("zh", "ja")).enrichmentCacheSuffix()
        val reordered = OriginalLanguagePreference(listOf(" JA ", "zh", "JA", "ja-JP")).enrichmentCacheSuffix()
        assertEquals(restricted, reordered)
        assertNotEquals(restricted, OriginalLanguagePreference(listOf("zh")).enrichmentCacheSuffix())
        assertNotEquals(restricted, enabled.enrichmentCacheSuffix())
        assertEquals(enabled.enrichmentCacheSuffix(), OriginalLanguagePreference(listOf("invalid")).enrichmentCacheSuffix())
        val off = TmdbSettings(enabled = true, originalLanguageOnly = listOf("zh", "ja")).originalLanguagePreference
        assertEquals("", off.enrichmentCacheSuffix())
        assertNotEquals(off.enrichmentCacheSuffix(), enabled.enrichmentCacheSuffix())
    }

    private fun translation(language: String, region: String, title: String, overview: String) =
        TmdbTranslation(language, region, TmdbTranslationData(title = title, overview = overview))

    private fun TmdbTranslation.text() = OriginalLanguageText(data?.title, data?.overview)
}
