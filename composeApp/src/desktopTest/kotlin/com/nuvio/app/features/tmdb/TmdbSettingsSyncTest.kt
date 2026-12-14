package com.nuvio.app.features.tmdb

import com.nuvio.app.core.storage.ProfileScopedKey
import com.nuvio.app.core.sync.decodeSyncBoolean
import com.nuvio.app.core.sync.decodeSyncStringSet
import com.nuvio.app.core.sync.encodeSyncBoolean
import com.nuvio.app.core.sync.encodeSyncStringSet
import kotlinx.serialization.json.JsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TmdbSettingsSyncTest {
    @Test
    fun `original language settings and typed overrides round trip for one profile`() {
        val sourceProfile = Int.MAX_VALUE
        val targetProfile = Int.MAX_VALUE - 1
        val enabledKey = "tmdb_prefer_original_language"
        val languagesKey = "tmdb_original_language_only"
        val overridesKey = "tmdb_original_language_opt_out"
        val expectedOverrides = setOf("tv:118759", "movie:10997")
        val beforeSource = ProfileScopedKey.withProfile(sourceProfile, TmdbSettingsStorage::exportToSyncPayload)
        val beforeTarget = ProfileScopedKey.withProfile(targetProfile, TmdbSettingsStorage::exportToSyncPayload)
        try {
            val payload = ProfileScopedKey.withProfile(sourceProfile) {
                TmdbSettingsStorage.replaceFromSyncPayload(JsonObject(mapOf(
                    enabledKey to encodeSyncBoolean(true),
                    languagesKey to encodeSyncStringSet(setOf(" ZH ", "ja", "zh", "zh-TW")),
                    overridesKey to encodeSyncStringSet(expectedOverrides),
                )))
                TmdbSettingsStorage.exportToSyncPayload()
            }
            assertEquals(true, payload.decodeSyncBoolean(enabledKey))
            assertEquals(setOf("ja", "zh"), payload.decodeSyncStringSet(languagesKey))
            assertEquals(expectedOverrides, payload.decodeSyncStringSet(overridesKey))

            ProfileScopedKey.withProfile(targetProfile) {
                TmdbSettingsStorage.replaceFromSyncPayload(payload)
                assertEquals(true, TmdbSettingsStorage.loadPreferOriginalLanguage())
                assertEquals(setOf("ja", "zh"), TmdbSettingsStorage.loadOriginalLanguageOnly())
                assertEquals(expectedOverrides, TmdbSettingsStorage.loadOriginalLanguageOptOut())
                // A device without the setting syncs TMDB settings without its keys.
                TmdbSettingsStorage.replaceFromSyncPayload(JsonObject(mapOf("tmdb_enabled" to encodeSyncBoolean(true))))
                assertEquals(true, TmdbSettingsStorage.loadPreferOriginalLanguage())
                assertEquals(setOf("ja", "zh"), TmdbSettingsStorage.loadOriginalLanguageOnly())
                assertEquals(expectedOverrides, TmdbSettingsStorage.loadOriginalLanguageOptOut())
                // A device with the setting replaces all three, clearing the ones it doesn't send.
                TmdbSettingsStorage.replaceFromSyncPayload(JsonObject(mapOf(enabledKey to encodeSyncBoolean(false))))
                assertEquals(false, TmdbSettingsStorage.loadPreferOriginalLanguage())
                assertNull(TmdbSettingsStorage.loadOriginalLanguageOnly())
                assertNull(TmdbSettingsStorage.loadOriginalLanguageOptOut())
            }
            assertEquals(payload, ProfileScopedKey.withProfile(sourceProfile, TmdbSettingsStorage::exportToSyncPayload))
        } finally {
            ProfileScopedKey.withProfile(sourceProfile) { restore(beforeSource) }
            ProfileScopedKey.withProfile(targetProfile) { restore(beforeTarget) }
        }
    }

    // An undecodable value for one original-language key clears all three before restoring.
    private fun restore(before: JsonObject) {
        TmdbSettingsStorage.replaceFromSyncPayload(JsonObject(mapOf("tmdb_prefer_original_language" to JsonObject(emptyMap()))))
        TmdbSettingsStorage.replaceFromSyncPayload(before)
    }
}
