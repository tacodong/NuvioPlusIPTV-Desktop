package com.nuvio.app.forkfeatures

// Live TV (fork): checks this fork's own language and voice search code against the fixtures shared with the
// Android TV and Smart TV forks (shared/nuvio-fork-features). Desktop wrote these rules first, so
// it must agree on every case. If a change here or from upstream breaks one, either fix this
// fork's code or, if the fork is right, change the fixture in the shared repository first.

import com.nuvio.app.features.player.AvailableLanguageOptions
import com.nuvio.app.features.player.languageLabelResForCode
import com.nuvio.app.features.player.languageMatchesPreference
import com.nuvio.app.features.player.normalizeLanguageCode
import com.nuvio.app.features.search.DEVICE_LANGUAGE
import com.nuvio.app.features.search.VoiceSearchLanguages
import com.nuvio.app.features.search.tvLanguageOptions
import com.nuvio.app.features.search.voiceSearchLanguageCode
import com.nuvio.app.features.tmdb.normalizeLanguage
import com.nuvio.app.features.tmdb.normalizeOriginalLanguageOnly
import com.nuvio.app.features.tmdb.normalizeTmdbLanguage
import kotlin.test.Test
import kotlin.test.assertEquals
import nuvio.forkfeatures.Fixtures
import nuvio.forkfeatures.bool
import nuvio.forkfeatures.label
import nuvio.forkfeatures.list
import nuvio.forkfeatures.obj
import nuvio.forkfeatures.str
import nuvio.forkfeatures.strOrNull
import nuvio.forkfeatures.strings

class SharedFixtureParityTest {
    private val codes = Fixtures.read("multi-language", "language-codes.json")
    private val tmdb = Fixtures.read("multi-language", "tmdb-language.json")
    private val catalog = Fixtures.read("multi-language", "language-catalog.json")
    private val voice = Fixtures.read("voice-search-languages", "voice-search-languages.json")

    @Test
    fun languageList() {
        assertEquals(
            catalog.list("player").map { it.str("code") to it.str("labelKey") },
            AvailableLanguageOptions.map { it.code to it.labelRes.key },
        )
    }

    @Test
    fun languageCodes() {
        for (case in codes.list("normalize")) {
            assertEquals(case.strOrNull("expected"), normalizeLanguageCode(case.strOrNull("input")), case.label())
        }
        for (case in codes.list("matchesPreference")) {
            assertEquals(case.bool("expected"), languageMatchesPreference(case.strOrNull("track"), case.str("target")), case.toString())
        }
        for (case in codes.list("labelKeyFor")) {
            assertEquals(case.strOrNull("expected"), languageLabelResForCode(case.strOrNull("input"))?.key, case.label())
        }
    }

    @Test
    fun tmdbLanguage() {
        for (case in tmdb.list("requestCode")) {
            assertEquals(case.str("expected"), normalizeTmdbLanguage(case.strOrNull("input")), case.label())
        }
        for (case in tmdb.list("normalizeSetting")) {
            assertEquals(case.str("expected"), normalizeLanguage(case.strOrNull("input")), case.label())
        }
        for (case in tmdb.list("originalLanguageCodes")) {
            assertEquals(case.getValue("expected").strings(), normalizeOriginalLanguageOnly(case.str("input").split(',')), case.label())
        }
    }

    @Test
    fun voiceSearchLanguages() {
        assertEquals(voice.getValue("options").strings(), listOf(DEVICE_LANGUAGE) + tvLanguageOptions)
        for (case in voice.list("normalize")) {
            val actual = VoiceSearchLanguages.normalize(case.getValue("chosen").strings(), case.strOrNull("active"))
            val expected = case.obj("expected")
            assertEquals(expected.getValue("chosen").strings(), actual.chosen, case.toString())
            assertEquals(expected.str("active"), actual.active, case.toString())
            assertEquals(case.str("nextActive"), actual.cycle().active, case.toString())
        }
    }

    @Test
    fun voiceSearchLanguageCodes() {
        for (case in voice.list("codes")) {
            val chosen = case.getValue("chosen").strings()
            val expected = case.obj("expected")
            // Device language has no code: its button says "Auto".
            assertEquals(
                expected.mapValues { (tag, _) -> expected.str(tag) },
                chosen.filter { it != DEVICE_LANGUAGE }.associateWith { voiceSearchLanguageCode(it, chosen) },
                case.toString(),
            )
        }
    }
}
