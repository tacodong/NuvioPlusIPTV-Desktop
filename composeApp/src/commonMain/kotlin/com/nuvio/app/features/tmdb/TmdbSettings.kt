package com.nuvio.app.features.tmdb

data class TmdbSettings(
    val enabled: Boolean = false,
    val apiKey: String = "",
    val language: String = "en",
    val useTrailers: Boolean = true,
    val useArtwork: Boolean = true,
    val useBasicInfo: Boolean = true,
    val useDetails: Boolean = true,
    val useCredits: Boolean = true,
    val useProductions: Boolean = true,
    val useNetworks: Boolean = true,
    val useEpisodes: Boolean = true,
    val useSeasonPosters: Boolean = true,
    val useMoreLikeThis: Boolean = true,
    val useCollections: Boolean = true,
    val preferOriginalLanguage: Boolean = false,
    val originalLanguageOnly: List<String> = emptyList(),
    val originalLanguageOptOut: Set<String> = emptySet(),
) {
    val originalLanguagePreference: OriginalLanguagePreference?
        get() = if (enabled && preferOriginalLanguage) OriginalLanguagePreference(originalLanguageOnly) else null

    fun originalLanguagePreferenceFor(tmdbId: String, type: String): OriginalLanguagePreference? =
        originalLanguagePreference?.takeUnless { tmdbOriginalLanguageKey(tmdbId, type) in originalLanguageOptOut }

    internal fun originalLanguageDetailsFingerprint(): String {
        val preference = originalLanguagePreference ?: return ""
        return "${normalizeTmdbLanguage(language)}${preference.enrichmentCacheSuffix()}:${originalLanguageOptOut.sorted().joinToString(",")}"
    }
}

fun tmdbOriginalLanguageKey(tmdbId: String, type: String): String = "${normalizeMetaType(type)}:$tmdbId"

class OriginalLanguagePreference(languages: List<String> = emptyList()) {
    val languages = normalizeOriginalLanguageOnly(languages)

    override fun equals(other: Any?): Boolean =
        other is OriginalLanguagePreference && languages == other.languages

    override fun hashCode(): Int = languages.hashCode()
}

fun normalizeOriginalLanguageOnly(languages: Iterable<String>): List<String> = languages
    .map { it.trim().lowercase() }
    .filter { it.length == 2 && it.all { char -> char in 'a'..'z' } }
    .distinct()
    .sorted()
