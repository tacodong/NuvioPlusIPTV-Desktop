package com.nuvio.app.features.trakt

import com.nuvio.app.core.storage.DesktopStorage
import com.nuvio.app.core.storage.ProfileScopedKey

internal actual object TraktSyncStorage {
    private const val payloadKey = "trakt_sync_snapshot"
    private const val playbackKey = "trakt_sync_playback"
    private const val mappingsKey = "trakt_episode_mappings"
    private val store = DesktopStorage.store("nuvio_trakt_sync")
    private val legacyMappings = DesktopStorage.store("nuvio_trakt_episode_mappings")

    actual fun loadPayload(profileId: Int): String? =
        store.getString(ProfileScopedKey.of(payloadKey, profileId))

    actual fun savePayload(profileId: Int, payload: String) {
        store.updateRaw {
            mapOf(
                ProfileScopedKey.of(payloadKey, profileId) to payload,
                ProfileScopedKey.of(playbackKey, profileId) to null,
            )
        }
    }

    actual fun loadPlayback(profileId: Int): String? =
        store.getString(ProfileScopedKey.of(playbackKey, profileId))

    actual fun savePlayback(profileId: Int, payload: String) {
        store.putString(ProfileScopedKey.of(playbackKey, profileId), payload)
    }

    actual fun loadEpisodeMappings(profileId: Int): String? {
        val key = ProfileScopedKey.of(mappingsKey, profileId)
        return store.getString(key) ?: legacyMappings.getString(key)
    }

    actual fun saveEpisodeMappings(profileId: Int, payload: String) {
        store.putString(ProfileScopedKey.of(mappingsKey, profileId), payload)
    }

    actual fun removeProfile(profileId: Int) {
        legacyMappings.remove(ProfileScopedKey.of(mappingsKey, profileId))
        store.updateRaw {
            mapOf(
                ProfileScopedKey.of(payloadKey, profileId) to null,
                ProfileScopedKey.of(playbackKey, profileId) to null,
                ProfileScopedKey.of(mappingsKey, profileId) to null,
            )
        }
    }
}
