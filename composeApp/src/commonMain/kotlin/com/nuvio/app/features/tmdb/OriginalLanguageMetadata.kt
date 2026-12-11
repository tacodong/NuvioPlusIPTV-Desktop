package com.nuvio.app.features.tmdb

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

private fun String.isChinese() = this == "zh" || this == "cn"

internal fun wantsOriginalSearchText(
    preference: OriginalLanguagePreference?,
    originalLanguage: String?,
    locale: String
): Boolean {
    if (preference == null || originalLanguage.isNullOrBlank()) return false
    val original = originalLanguage.lowercase()
    val base = original.substringBefore('-')
    val allowedCode = if (base.isChinese()) "zh" else base
    return (preference.languages.isEmpty() || allowedCode in preference.languages) &&
        (original.isChinese() || original != locale.substringBefore('-').lowercase())
}

private fun chineseRegions(original: String, locale: String): List<String> {
    val mainlandFirst = listOf("CN", "SG", "TW", "HK")
    val hongKongFirst = listOf("HK", "TW", "CN")
    if (locale.substringBefore('-').lowercase().isChinese()) {
        when (locale.substringAfter('-', "").uppercase()) {
            "TW" -> return listOf("TW", "HK", "CN", "SG")
            "HK" -> return hongKongFirst
            "CN", "SG" -> return mainlandFirst
        }
    }
    return if (original == "cn") hongKongFirst else mainlandFirst
}

internal fun originalEpisodeLocale(
    preference: OriginalLanguagePreference?,
    originalLanguage: String?,
    originCountry: String?,
    displayLocale: String
): String? {
    val original = originalLanguage?.lowercase() ?: return null
    if (!wantsOriginalSearchText(preference, original, displayLocale)) return null
    if (original.isChinese()) return "zh-${chineseRegions(original, displayLocale).first()}"
    return originCountry?.takeIf { it.isNotBlank() }?.let { "$original-${it.uppercase()}" } ?: original
}

internal data class OriginalLanguageText(val title: String?, val overview: String?)

internal fun originalLanguageText(
    details: TmdbDetailsResponse,
    isMovie: Boolean,
    locale: String,
    preference: OriginalLanguagePreference?
): OriginalLanguageText? {
    val original = details.originalLanguage?.lowercase() ?: return null
    if (!wantsOriginalSearchText(preference, original, locale)) return null
    val translations = details.translations?.translations.orEmpty()
    val translation = if (original.isChinese()) {
        val alternate = if (original == "zh") "cn" else "zh"
        chineseRegions(original, locale).firstNotNullOfOrNull { region ->
            translations.firstOrNull { it.iso6391 == original && it.iso31661 == region }
                ?: translations.firstOrNull { it.iso6391 == alternate && it.iso31661 == region }
        }
    } else {
        val country = details.originCountry.firstOrNull()?.takeIf { it.isNotEmpty() }
            ?: details.productionCountries.firstOrNull()?.iso31661
        translations.firstOrNull { it.iso6391 == original && it.iso31661 == country }
            ?: translations.firstOrNull { it.iso6391 == original }
    }?.data
    val translatedTitle = if (isMovie) translation?.title else translation?.name
    val originalTitle = if (isMovie) details.originalTitle else details.originalName
    return OriginalLanguageText(
        title = translatedTitle?.takeIf { it.isNotBlank() } ?: originalTitle?.takeIf { it.isNotBlank() },
        overview = translation?.overview?.takeIf { it.isNotBlank() }
    )
}

internal fun originalLogoLanguages(originalLanguage: String): List<String> {
    val original = originalLanguage.lowercase()
    return if (original.isChinese()) listOf("zh", "cn") else listOf(original)
}

internal fun pickOriginalLogo(logos: List<TmdbImage>, originalLanguage: String, locale: String): String? {
    val original = originalLanguage.lowercase()
    val languages = originalLogoLanguages(original)
    val regions = if (original.isChinese()) chineseRegions(original, locale) else emptyList()
    return logos.asSequence()
        .filter { it.iso6391 in languages && !it.filePath.isNullOrBlank() }
        .minWithOrNull(compareBy<TmdbImage> { logo ->
            regions.indexOf(logo.iso31661).takeIf { it >= 0 } ?: regions.size
        }.thenByDescending { it.voteAverage ?: 0.0 })
        ?.filePath
}

internal fun OriginalLanguagePreference?.enrichmentCacheSuffix(): String =
    if (this == null) "" else ":original-language:${languages.joinToString(",")}"

@Serializable
internal data class TmdbTranslationsResponse(val translations: List<TmdbTranslation> = emptyList())

@Serializable
internal data class TmdbTranslation(
    @SerialName("iso_639_1") val iso6391: String? = null,
    @SerialName("iso_3166_1") val iso31661: String? = null,
    val data: TmdbTranslationData? = null,
)

@Serializable
internal data class TmdbTranslationData(
    val title: String? = null,
    val name: String? = null,
    val overview: String? = null,
)
