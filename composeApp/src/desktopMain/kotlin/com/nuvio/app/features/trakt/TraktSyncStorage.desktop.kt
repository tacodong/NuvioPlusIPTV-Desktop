package com.nuvio.app.features.trakt

import com.nuvio.app.core.storage.DesktopStorage
import com.nuvio.app.core.storage.ProfileScopedKey

internal actual object TraktSyncStorage {
    private const val payloadKey = "trakt_sync_snapshot"
    private const val playbackKey = "trakt_sync_playback"
    private const val mappingsKey = "trakt_episode_mappings"
    private val store = DesktopStorage.store("nuvio_trakt_sync")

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

    actual fun loadEpisodeMappings(profileId: Int): String? =
        store.getString(ProfileScopedKey.of(mappingsKey, profileId))

    actual fun saveEpisodeMappings(profileId: Int, payload: String) {
        store.putString(ProfileScopedKey.of(mappingsKey, profileId), payload)
    }

    actual fun removeProfile(profileId: Int) {
        store.updateRaw {
            mapOf(
                ProfileScopedKey.of(payloadKey, profileId) to null,
                ProfileScopedKey.of(playbackKey, profileId) to null,
                ProfileScopedKey.of(mappingsKey, profileId) to null,
            )
        }
    }
}
