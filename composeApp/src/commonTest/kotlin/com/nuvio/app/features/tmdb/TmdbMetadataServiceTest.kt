package com.nuvio.app.features.tmdb

import com.nuvio.app.features.details.MetaCompany
import com.nuvio.app.features.details.MetaDetails
import com.nuvio.app.features.details.MetaPerson
import com.nuvio.app.features.details.MetaTrailer
import com.nuvio.app.features.details.MetaVideo
import io.ktor.http.Url
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TmdbMetadataServiceTest {
    @Test
    fun `original language partitions the cache and keeps the localized logo as fallback`() = runTest {
        val queries = mutableListOf<String?>()
        val imageLanguages = mutableListOf<String?>()
        val englishLogo = """{"file_path":"/english.png","iso_639_1":"en"}"""
        val chineseLogo = """{"file_path":"/chinese.png","iso_639_1":"zh","iso_3166_1":"CN"}"""
        val request: suspend (String) -> String = { rawUrl ->
            val url = Url(rawUrl)
            when {
                url.encodedPath.endsWith("/movie/10997") -> {
                    queries += url.parameters["append_to_response"]
                    """{"title":"Farewell My Concubine","original_title":"霸王别姬","original_language":"zh","overview":"Two Peking opera performers."}"""
                }
                url.encodedPath.endsWith("/images") -> {
                    val languages = url.parameters["include_image_language"]
                    imageLanguages += languages
                    val logos = if (languages?.startsWith("zh,") == true && imageLanguages.size == 2) "$englishLogo,$chineseLogo" else englishLogo
                    """{"logos":[$logos]}"""
                }
                else -> "{}"
            }
        }
        val settings = TmdbSettings(enabled = true, apiKey = "test-key", useMoreLikeThis = false, useTrailers = false)
        suspend fun fetch(settings: TmdbSettings) = TmdbMetadataService.fetchEnrichment("10997", "movie", "en_US", settings, request)

        val off = fetch(settings)
        val on = fetch(settings.copy(preferOriginalLanguage = true))
        assertEquals("Farewell My Concubine", off?.localizedTitle)
        assertEquals("霸王别姬", on?.localizedTitle)
        assertEquals(off?.description, on?.description)
        assertEquals("https://image.tmdb.org/t/p/w500/chinese.png", on?.logo)
        assertEquals(off, fetch(settings.copy(originalLanguageOnly = listOf("zh"))))
        assertEquals(off, fetch(settings.copy(preferOriginalLanguage = true, originalLanguageOptOut = setOf("movie:10997"))))
        val restricted = settings.copy(preferOriginalLanguage = true, originalLanguageOnly = listOf("zh", "ja"))
        val restrictedResult = fetch(restricted)
        assertEquals(on?.localizedTitle, restrictedResult?.localizedTitle)
        assertEquals(off?.logo, restrictedResult?.logo)
        assertEquals(restrictedResult, fetch(restricted.copy(originalLanguageOnly = listOf(" JA ", "zh", "ja"))))
        assertEquals(listOf(null, "translations", "translations"), queries)
        assertEquals(listOf<String?>("en,en-US,null", "zh,cn,en,en-US,null", "zh,cn,en,en-US,null"), imageLanguages)
    }

    @Test
    fun `episode translations only replace nonblank text and partition the season cache`() = runTest {
        val requests = mutableListOf<String>()
        val request: suspend (String) -> String = { rawUrl ->
            val language = Url(rawUrl).parameters["language"].orEmpty()
            requests += language
            when (language) {
                "en-US" -> """{"poster_path":"/season.jpg","episodes":[
                    {"episode_number":1,"name":"Display title","overview":"Display overview","still_path":"/still.jpg","air_date":"2024-01-01","runtime":45},
                    {"episode_number":2,"name":"Display title 2","overview":"Display overview 2"},
                    {"episode_number":3,"name":"Display title 3","overview":"Display overview 3"}]}
                """.trimIndent()
                "ko-KR" -> """{"poster_path":"/other-season.jpg","episodes":[
                    {"episode_number":1,"name":"원제","overview":" ","still_path":"/other.jpg","air_date":"2020-01-01","runtime":60},
                    {"episode_number":2,"name":" ","overview":"원문"}]}
                """.trimIndent()
                else -> error("Unexpected language $language")
            }
        }
        suspend fun fetch(preference: OriginalLanguagePreference? = null) = TmdbMetadataService.fetchEpisodeEnrichment(
            tmdbId = "118759",
            seasonNumbers = listOf(1),
            language = "en_US",
            originalLocale = originalEpisodeLocale(preference, "ko", "KR", "en-US"),
            apiKey = "test-key",
            request = request,
        )

        val plain = fetch()
        assertEquals(plain, fetch(OriginalLanguagePreference(listOf("ja"))))
        assertEquals(listOf("en-US"), requests)
        val original = fetch(OriginalLanguagePreference())
        assertEquals("Display title", plain[1 to 1]?.title)
        assertEquals(plain[1 to 1]?.copy(title = "원제"), original[1 to 1])
        assertEquals(plain[1 to 2]?.copy(overview = "원문"), original[1 to 2])
        assertEquals(plain[1 to 3], original[1 to 3])
        assertEquals(original, fetch(OriginalLanguagePreference(listOf("ko"))))
        assertEquals(plain, fetch())
        assertEquals(listOf("en-US", "en-US", "ko-KR"), requests)
    }

    @Test
    fun `buildStandaloneMeta maps tmdb enrichment without addon meta`() {
        val enrichment = TmdbEnrichment(
            localizedTitle = "TMDB Movie",
            description = "TMDB description",
            genres = listOf("Adventure"),
            backdrop = "backdrop",
            logo = "logo",
            poster = "poster",
            people = listOf(MetaPerson(name = "Cast Member", role = "Hero")),
            director = listOf("Director"),
            writer = listOf("Writer"),
            releaseInfo = "2026-01-01",
            rating = 8.4,
            runtimeMinutes = 105,
            ageRating = "PG-13",
            status = "Released",
            countries = listOf("US", "GB"),
            language = "en",
            productionCompanies = listOf(MetaCompany(name = "Studio")),
            networks = emptyList(),
        )

        val result = TmdbMetadataService.buildStandaloneMeta(
            type = "movie",
            id = "tmdb:123",
            tmdbId = 123,
            enrichment = enrichment,
        )

        assertEquals("tmdb:123", result.id)
        assertEquals("movie", result.type)
        assertEquals("TMDB Movie", result.name)
        assertEquals("TMDB description", result.description)
        assertEquals("8.4", result.imdbRating)
        assertEquals("105m", result.runtime)
        assertEquals("US, GB", result.country)
        assertEquals(listOf("Cast Member"), result.cast.map { it.name })
        assertEquals(listOf("Studio"), result.productionCompanies.map { it.name })
    }

    @Test
    fun `applyEnrichment replaces enabled metadata groups`() {
        val base = MetaDetails(
            id = "tt1234567",
            type = "series",
            name = "Original",
            description = "Addon description",
            videos = listOf(
                MetaVideo(
                    id = "ep1",
                    title = "Episode 1",
                    released = "2023-12-31T19:00:00Z",
                    season = 1,
                    episode = 1,
                ),
            ),
        )
        val enrichment = TmdbEnrichment(
            localizedTitle = "Localized",
            description = "TMDB description",
            genres = listOf("Drama", "Mystery"),
            backdrop = "https://example.com/backdrop.jpg",
            logo = "https://example.com/logo.png",
            poster = "https://example.com/poster.jpg",
            people = listOf(MetaPerson(name = "Person", role = "Creator")),
            director = listOf("Director Name"),
            writer = emptyList(),
            releaseInfo = "2024-01-01",
            rating = 8.4,
            runtimeMinutes = 52,
            ageRating = "TV-MA",
            status = "Returning Series",
            countries = listOf("US"),
            language = "en",
            productionCompanies = listOf(MetaCompany(name = "A24")),
            networks = listOf(MetaCompany(name = "HBO")),
        )
        val episodes = mapOf(
            (1 to 1) to TmdbEpisodeEnrichment(
                title = "Pilot",
                overview = "Episode overview",
                thumbnail = "https://example.com/thumb.jpg",
                airDate = "2024-01-01",
                runtimeMinutes = 58,
            ),
        )

        val result = TmdbMetadataService.applyEnrichment(
            meta = base,
            enrichment = enrichment,
            episodeMap = episodes,
            settings = TmdbSettings(enabled = true),
        )

        assertEquals("Localized", result.name)
        assertEquals("TMDB description", result.description)
        assertEquals(listOf("Drama", "Mystery"), result.genres)
        assertEquals("8.4", result.imdbRating)
        assertEquals("TV-MA", result.ageRating)
        assertEquals("52m", result.runtime)
        assertEquals(listOf("Director Name"), result.director)
        assertEquals(listOf("A24"), result.productionCompanies.map { it.name })
        assertEquals(listOf("HBO"), result.networks.map { it.name })
        assertEquals("Pilot", result.videos.first().title)
        assertEquals(58, result.videos.first().runtime)
        assertEquals("2023-12-31T19:00:00Z", result.videos.first().released)
    }

    @Test
    fun `applyEnrichment does not replace episode release dates from TMDB`() {
        val addonRelease = "2023-12-31T19:00:00Z"
        val base = MetaDetails(
            id = "tt1234567",
            type = "series",
            name = "Original",
            videos = listOf(
                MetaVideo(
                    id = "ep1",
                    title = "Episode 1",
                    released = addonRelease,
                    season = 1,
                    episode = 1,
                ),
            ),
        )
        val episodes = mapOf(
            (1 to 1) to TmdbEpisodeEnrichment(
                title = null,
                overview = null,
                thumbnail = null,
                airDate = "2024-01-01",
                runtimeMinutes = null,
            ),
        )

        val result = TmdbMetadataService.applyEnrichment(
            meta = base,
            enrichment = null,
            episodeMap = episodes,
            settings = TmdbSettings(enabled = true),
        )

        assertEquals(addonRelease, result.videos.first().released)
    }

    @Test
    fun `applyEnrichment does not replace top level release dates from TMDB`() {
        val base = MetaDetails(
            id = "tt1234567",
            type = "series",
            name = "Original",
            releaseInfo = "2023-12-31T19:00:00Z",
            lastAirDate = "2023-12-31T20:00:00Z",
        )
        val enrichment = TmdbEnrichment(
            localizedTitle = null,
            description = null,
            genres = emptyList(),
            backdrop = null,
            logo = null,
            poster = null,
            people = emptyList(),
            director = emptyList(),
            writer = emptyList(),
            releaseInfo = "2024-01-01",
            lastAirDate = "2024-12-31",
            rating = null,
            runtimeMinutes = null,
            ageRating = null,
            status = null,
            countries = emptyList(),
            language = null,
            productionCompanies = emptyList(),
            networks = emptyList(),
        )

        val result = TmdbMetadataService.applyEnrichment(
            meta = base,
            enrichment = enrichment,
            episodeMap = emptyMap(),
            settings = TmdbSettings(enabled = true),
        )

        assertEquals(base.releaseInfo, result.releaseInfo)
        assertEquals(base.lastAirDate, result.lastAirDate)
    }

    @Test
    fun `applyEnrichment merges addon trailers with TMDB trailers`() {
        val addonYouTube = MetaTrailer(id = "yt", key = "aaaaaaaaaaa", name = "Addon", site = "YouTube")
        val addonDirect = MetaTrailer(
            id = "https://cdn.example/trailer.mp4",
            key = "https://cdn.example/trailer.mp4",
            name = "Direct",
            site = "Direct",
            url = "https://cdn.example/trailer.mp4",
        )
        val tmdbTrailer = MetaTrailer(id = "tmdb", key = "bbbbbbbbbbb", name = "TMDB", site = "YouTube", fromTmdb = true)
        val tmdbDuplicate = MetaTrailer(id = "tmdb-dup", key = "aaaaaaaaaaa", name = "TMDB copy", site = "YouTube", fromTmdb = true)
        val base = MetaDetails(
            id = "tt1234567",
            type = "movie",
            name = "Movie",
            trailers = listOf(addonYouTube, addonDirect),
        )

        val result = TmdbMetadataService.applyEnrichment(
            meta = base,
            enrichment = TmdbEnrichment(
                localizedTitle = null,
                description = null,
                genres = emptyList(),
                backdrop = null,
                logo = null,
                poster = null,
                people = emptyList(),
                director = emptyList(),
                writer = emptyList(),
                releaseInfo = null,
                rating = null,
                runtimeMinutes = null,
                ageRating = null,
                status = null,
                countries = emptyList(),
                language = null,
                productionCompanies = emptyList(),
                networks = emptyList(),
                trailers = listOf(tmdbTrailer, tmdbDuplicate),
            ),
            episodeMap = emptyMap(),
            settings = TmdbSettings(enabled = true),
        )

        assertEquals(listOf("tmdb", "tmdb-dup", "https://cdn.example/trailer.mp4"), result.trailers.map { it.id })
    }

    @Test
    fun `applyEnrichment preserves disabled groups`() {
        val base = MetaDetails(
            id = "tt7654321",
            type = "movie",
            name = "Original",
            description = "Original description",
            videos = listOf(
                MetaVideo(
                    id = "movie",
                    title = "Original title",
                ),
            ),
        )
        val enrichment = TmdbEnrichment(
            localizedTitle = "Localized",
            description = "TMDB description",
            genres = listOf("Sci-Fi"),
            backdrop = "backdrop",
            logo = "logo",
            poster = "poster",
            people = listOf(MetaPerson(name = "Cast Member")),
            director = listOf("Director"),
            writer = listOf("Writer"),
            releaseInfo = "2025-05-05",
            rating = 7.2,
            runtimeMinutes = 124,
            ageRating = "PG-13",
            status = "Released",
            countries = listOf("US"),
            language = "en",
            productionCompanies = listOf(MetaCompany(name = "Studio")),
            networks = emptyList(),
        )

        val result = TmdbMetadataService.applyEnrichment(
            meta = base,
            enrichment = enrichment,
            episodeMap = emptyMap(),
            settings = TmdbSettings(
                enabled = true,
                useArtwork = false,
                useBasicInfo = false,
                useDetails = false,
                useCredits = false,
                useProductions = false,
                useNetworks = false,
                useEpisodes = false,
            ),
        )

        assertEquals(base.name, result.name)
        assertEquals(base.description, result.description)
        assertEquals(base.genres, result.genres)
        assertEquals(base.director, result.director)
        assertEquals(base.cast, result.cast)
        assertEquals(base.productionCompanies, result.productionCompanies)
    }

    @Test
    fun `containsCjkOrHangul detects Japanese Chinese and Korean scripts`() {
        assertTrue(containsCjkOrHangul("田中敦子"))
        assertTrue(containsCjkOrHangul("成龙"))
        assertTrue(containsCjkOrHangul("김수현"))
        assertFalse(containsCjkOrHangul("Atsuko Tanaka"))
        assertFalse(containsCjkOrHangul("Scarlett Johansson"))
    }

    @Test
    fun `isTalkShowGuestAppearance skips talk show guests but keeps hosts and other series`() {
        assertTrue(isTalkShowGuestAppearance(listOf(10767, 35), "Self - Guest"))
        assertTrue(isTalkShowGuestAppearance(listOf(10767), "Self"))
        assertTrue(isTalkShowGuestAppearance(listOf(10767), null))
        assertFalse(isTalkShowGuestAppearance(listOf(10767), "Self - Host"))
        assertFalse(isTalkShowGuestAppearance(listOf(10767), "Co-Host"))
        assertFalse(isTalkShowGuestAppearance(listOf(18, 80), "Self"))
        assertFalse(isTalkShowGuestAppearance(emptyList(), "Detective Ghost"))
        assertTrue(isTalkShowGuestAppearance(listOf(10767), "Ghost"))
    }

    @Test
    fun `resolvePersonName falls back Japanese names to Romaji for non-Japanese locales`() {
        assertEquals(
            "Atsuko Tanaka",
            resolvePersonName("田中敦子", "Atsuko Tanaka", null, "tr-TR"),
        )
        assertEquals(
            "Atsuko Tanaka",
            resolvePersonName("田中敦子", "田中敦子", "Atsuko Tanaka", "de-DE"),
        )
    }

    @Test
    fun `resolvePersonName keeps Japanese names when user language is Japanese`() {
        assertEquals(
            "田中敦子",
            resolvePersonName("田中敦子", "Atsuko Tanaka", "Atsuko Tanaka", "ja-JP"),
        )
    }

    @Test
    fun `resolvePersonName falls back Hangul names to Latin for non-Korean locales`() {
        assertEquals(
            "Kim Soo-hyun",
            resolvePersonName("김수현", "Kim Soo-hyun", null, "de-DE"),
        )
        assertEquals(
            "Kim Soo-hyun",
            resolvePersonName("김수현", "김수현", "Kim Soo-hyun", "fr-FR"),
        )
    }

    @Test
    fun `resolvePersonName keeps Hangul when user language is Korean`() {
        assertEquals(
            "김수현",
            resolvePersonName("김수현", "Kim Soo-hyun", "Kim Soo-hyun", "ko-KR"),
        )
    }

    @Test
    fun `resolvePersonName falls back Chinese hanzi to stage name for non-Chinese locales`() {
        assertEquals(
            "Jackie Chan",
            resolvePersonName("成龙", "Jackie Chan", null, "es-ES"),
        )
        assertEquals(
            "Jackie Chan",
            resolvePersonName("成龙", "成龙", "Jackie Chan", "en-US"),
        )
    }

    @Test
    fun `resolvePersonName keeps hanzi when user language is Chinese`() {
        assertEquals(
            "成龙",
            resolvePersonName("成龙", "Jackie Chan", "Jackie Chan", "zh-CN"),
        )
    }

    @Test
    fun `resolvePersonName leaves already-Latin names unchanged`() {
        assertEquals(
            "Scarlett Johansson",
            resolvePersonName("Scarlett Johansson", "Scarlett Johansson", null, "tr-TR"),
        )
        assertEquals(
            "Tom Hanks",
            resolvePersonName("Tom Hanks", "Tom Hanks", null, "ja-JP"),
        )
    }

    @Test
    fun `resolvePersonName handles null and blank inputs`() {
        assertEquals("Takuya Kimura", resolvePersonName(null, "Takuya Kimura", null, "tr-TR"))
        assertEquals("Scarlett Johansson", resolvePersonName("Scarlett Johansson", null, null, "tr-TR"))
        assertNull(resolvePersonName(null, null, null, "tr-TR"))
        assertEquals(
            "Takuya Kimura",
            resolvePersonName("  木村拓哉  ", "Takuya Kimura", null, "fr-FR"),
        )
    }

    @Test
    fun `resolvePersonName falls back CJK filmography titles to English`() {
        assertEquals(
            "Ghost in the Shell: Stand Alone Complex",
            resolvePersonName(
                "攻殻機動隊 STAND ALONE COMPLEX",
                "攻殻機動隊 STAND ALONE COMPLEX",
                "Ghost in the Shell: Stand Alone Complex",
                "pl-PL",
            ),
        )
        assertEquals(
            "Make My Day",
            resolvePersonName("Make My Day", "Make My Day", null, "pl-PL"),
        )
    }

    @Test
    fun `resolvePersonName keeps CJK filmography titles for Japanese locale`() {
        assertEquals(
            "攻殻機動隊 STAND ALONE COMPLEX",
            resolvePersonName(
                "攻殻機動隊 STAND ALONE COMPLEX",
                "攻殻機動隊 STAND ALONE COMPLEX",
                "Ghost in the Shell: Stand Alone Complex",
                "ja-JP",
            ),
        )
    }

    @Test
    fun `network browse falls back CJK titles to English`() {
        val localizedResults = listOf(
            TmdbDiscoverResult(
                id = 57775,
                name = "ちびまる子ちゃん",
                originalName = "ちびまる子ちゃん",
                posterPath = "/maruko.jpg",
                firstAirDate = "1990-01-07",
            ),
            TmdbDiscoverResult(
                id = 37854,
                name = "One Piece",
                originalName = "ワンピース",
                posterPath = "/op.jpg",
                firstAirDate = "1999-10-20",
            ),
        )
        val englishResults = listOf(
            TmdbDiscoverResult(
                id = 57775,
                name = "Chibi Maruko-chan",
                originalName = "ちびまる子ちゃん",
                posterPath = "/maruko.jpg",
            ),
        )

        assertTrue(discoverResultsContainCjkTitles(localizedResults))
        val englishTitlesById = englishDiscoverTitlesById(englishResults)

        val titles = localizedResults.associate { result ->
            result.id to resolvePersonName(
                localizedName = result.title ?: result.name,
                originalName = result.originalTitle ?: result.originalName,
                fallbackEnglishName = englishTitlesById[result.id],
                preferredLanguage = "tr-TR",
            )
        }

        assertEquals("Chibi Maruko-chan", titles[57775])
        assertEquals("One Piece", titles[37854])
    }
}
