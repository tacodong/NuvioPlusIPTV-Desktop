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
import com.nuvio.app.features.tmdb.OriginalLanguagePreference
import com.nuvio.app.features.tmdb.OriginalLanguageText
import com.nuvio.app.features.tmdb.TmdbDetailsResponse
import com.nuvio.app.features.tmdb.TmdbImage
import com.nuvio.app.features.tmdb.TmdbProductionCountry
import com.nuvio.app.features.tmdb.TmdbTranslation
import com.nuvio.app.features.tmdb.TmdbTranslationData
import com.nuvio.app.features.tmdb.TmdbTranslationsResponse
import com.nuvio.app.features.tmdb.normalizeLanguage
import com.nuvio.app.features.tmdb.normalizeOriginalLanguageOnly
import com.nuvio.app.features.tmdb.normalizeTmdbLanguage
import com.nuvio.app.features.tmdb.originalEpisodeLocale
import com.nuvio.app.features.tmdb.originalLanguageText
import com.nuvio.app.features.tmdb.originalLogoLanguages
import com.nuvio.app.features.tmdb.pickOriginalLogo
import com.nuvio.app.features.tmdb.tmdbOriginalLanguageKey
import com.nuvio.app.features.tmdb.wantsOriginalSearchText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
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
    private val original = Fixtures.read("multi-language", "original-language.json")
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

    /** The case's "Original languages" setting; null when the option doesn't apply. */
    private fun JsonObject.preference(): OriginalLanguagePreference? =
        getValue("languages").takeUnless { it is JsonNull }?.let { OriginalLanguagePreference(it.strings()) }

    @Test
    fun originalLanguageApplies() {
        for (case in original.list("applies")) {
            assertEquals(
                case.bool("expected"),
                wantsOriginalSearchText(case.preference(), case.strOrNull("originalLanguage"), case.str("locale")),
                case.toString(),
            )
        }
    }

    @Test
    fun originalLanguageEpisodes() {
        for (case in original.list("episodeLocale")) {
            assertEquals(
                case.strOrNull("expected"),
                originalEpisodeLocale(
                    case.preference(), case.strOrNull("originalLanguage"), case.strOrNull("originCountry"), case.str("locale"),
                ),
                case.toString(),
            )
        }
    }

    @Test
    fun originalLanguageTitles() {
        for (case in original.list("text")) {
            val expected = case.getValue("expected").takeUnless { it is JsonNull }?.let {
                val text = case.obj("expected")
                OriginalLanguageText(text.strOrNull("title"), text.strOrNull("overview"))
            }
            // TMDB puts a movie's title and a show's name in different fields; the rules are the same for both.
            for (isMovie in listOf(true, false)) {
                val title = case.strOrNull("originalTitle")
                val details = TmdbDetailsResponse(
                    originalTitle = title.takeIf { isMovie },
                    originalName = title.takeUnless { isMovie },
                    originalLanguage = case.strOrNull("originalLanguage"),
                    originCountry = case.getValue("originCountries").strings(),
                    productionCountries = case.getValue("productionCountries").strings().map { TmdbProductionCountry(it) },
                    translations = TmdbTranslationsResponse(
                        case.list("translations").map {
                            TmdbTranslation(
                                iso6391 = it.strOrNull("language"),
                                iso31661 = it.strOrNull("region"),
                                data = TmdbTranslationData(
                                    title = it.strOrNull("title").takeIf { isMovie },
                                    name = it.strOrNull("title").takeUnless { isMovie },
                                    overview = it.strOrNull("overview"),
                                ),
                            )
                        },
                    ),
                )
                assertEquals(
                    expected,
                    originalLanguageText(details, isMovie, case.str("locale"), case.preference()),
                    "${case.str("note")} (movie: $isMovie)",
                )
            }
        }
    }

    @Test
    fun originalLanguageLogos() {
        for (case in original.list("logoLanguages")) {
            assertEquals(case.getValue("expected").strings(), originalLogoLanguages(case.str("originalLanguage")), case.toString())
        }
        for (case in original.list("pickLogo")) {
            val logos = case.list("logos").map {
                TmdbImage(
                    filePath = it.strOrNull("path"),
                    iso6391 = it.strOrNull("language"),
                    iso31661 = it.strOrNull("region"),
                    voteAverage = it.strOrNull("rating")?.toDouble(),
                )
            }
            assertEquals(
                case.strOrNull("expected"),
                pickOriginalLogo(logos, case.str("originalLanguage"), case.str("locale")),
                case.toString(),
            )
        }
    }

    @Test
    fun originalLanguageTitleKeys() {
        for (case in original.list("titleKey")) {
            val type = if (case.bool("isSeries")) "series" else "movie"
            assertEquals(case.str("expected"), tmdbOriginalLanguageKey(case.str("tmdbId"), type), case.toString())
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
