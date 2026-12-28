package com.nuvio.app.features.search

import com.nuvio.app.core.storage.DesktopStorage
import com.nuvio.app.core.storage.ProfileScopedKey
import java.util.Locale

// Ported from TV VoiceSearchLanguageDataStore.kt; desktop uses its existing profile-scoped storage.
internal const val DEVICE_LANGUAGE = "device"

internal data class VoiceSearchLanguages private constructor(val chosen: List<String>, val active: String) {
    fun cycle() = copy(active = chosen[(chosen.indexOf(active) + 1) % chosen.size])

    companion object {
        fun normalize(chosen: List<String>, active: String? = null): VoiceSearchLanguages {
            val tags = chosen.map(String::trim).filter(String::isNotEmpty).distinct().ifEmpty { listOf(DEVICE_LANGUAGE) }
            return VoiceSearchLanguages(tags, active?.takeIf { it in tags } ?: tags.first())
        }
    }
}

internal object VoiceSearchLanguageDataStore {
    private val store by lazy { DesktopStorage.store("nuvio_voice_search_languages") }
    private fun key(profileId: Int) = ProfileScopedKey.of("languages", profileId)

    fun load(profileId: Int): VoiceSearchLanguages {
        val fields = store.getString(key(profileId)).orEmpty().split(',')
        return VoiceSearchLanguages.normalize(fields.drop(1), fields.firstOrNull())
    }

    fun save(profileId: Int, languages: VoiceSearchLanguages) {
        store.putString(key(profileId), (listOf(languages.active) + languages.chosen).joinToString(","))
    }
}

// Language choices from TV VoiceSearchLanguagePicker.kt, in TV order.
internal val tvLanguageOptions = listOf(
    "en-US", "en-GB", "zh-CN", "zh-TW", "yue-HK", "es-ES", "es-MX", "fr-FR", "de-DE", "it-IT",
    "pt-BR", "pt-PT", "ja-JP", "ko-KR", "hi-IN", "bn-IN", "ta-IN", "vi-VN", "th-TH", "id-ID",
    "ms-MY", "fil-PH", "ar-SA", "he-IL", "tr-TR", "ru-RU", "uk-UA", "pl-PL", "cs-CZ", "sk-SK",
    "hu-HU", "ro-RO", "bg-BG", "el-GR", "hr-HR", "sr-RS", "bs-BA", "sl-SI", "sq-AL", "lt-LT",
    "nl-NL", "sv-SE", "da-DK", "nb-NO", "fi-FI",
)

// Apple's identifiers can use underscores and explicit scripts (e.g. zh_Hant_TW).
// Keep the OS spelling for the recognizer. Never substitute a different region or language.
internal fun supportedVoiceSearchLanguages(osTags: List<String>): Map<String, String> {
    val locales = osTags.associateWith { Locale.forLanguageTag(it.replace('_', '-')) }
    return buildMap {
        put(DEVICE_LANGUAGE, "")
        for (tag in tvLanguageOptions) {
            val wanted = Locale.forLanguageTag(tag)
            val expectedScript = when (tag) {
                "zh-CN" -> "Hans"
                "zh-TW", "yue-HK" -> "Hant"
                else -> null
            }
            val match = locales.entries.firstOrNull { it.value == wanted }
                ?: locales.entries.firstOrNull { (_, actual) ->
                    actual.language == wanted.language && actual.country == wanted.country &&
                        (expectedScript == null || expectedScript == actual.script)
                }
            if (match != null) put(tag, match.key)
        }
    }
}
