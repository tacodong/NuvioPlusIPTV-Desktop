package com.nuvio.app.features.autosync

import com.nuvio.app.core.storage.DesktopStorage
import com.nuvio.app.core.storage.ProfileScopedKey

internal object AutoSyncPreferencesDesktop {
    private const val preferredSubtitleAutoSyncOnStartKey = "preferred_subtitle_auto_sync_on_start"
    private const val syncToleranceMsKey = "auto_sync_tolerance_ms"

    fun initialize() {
        val store = DesktopStorage.store("nuvio_autosync_settings")
        AutoSyncPreferencesRepository.installPersistence(
            load = { store.getBoolean(ProfileScopedKey.of(preferredSubtitleAutoSyncOnStartKey)) },
            save = { store.putBoolean(ProfileScopedKey.of(preferredSubtitleAutoSyncOnStartKey), it) },
            loadSyncToleranceMs = { store.getInt(ProfileScopedKey.of(syncToleranceMsKey)) },
            saveSyncToleranceMs = { store.putInt(ProfileScopedKey.of(syncToleranceMsKey), it) },
        )
    }
}
