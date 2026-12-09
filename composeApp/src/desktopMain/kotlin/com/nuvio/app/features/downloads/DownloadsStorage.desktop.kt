package com.nuvio.app.features.downloads

import com.nuvio.app.core.storage.DesktopStorage

internal actual object DownloadsStorage {
    private const val legacyPrefix = "downloads_"
    private const val sharedKey = "downloads_shared"
    private val store = DesktopStorage.store("nuvio_downloads")

    actual fun loadPayload(): String? =
        store.getString(sharedKey)

    actual fun savePayload(payload: String) {
        store.putString(sharedKey, payload)
    }

    actual fun legacyProfilePayloads(): Map<String, String> =
        store.keys().mapNotNull { key ->
            if (!key.startsWith(legacyPrefix) || key.removePrefix(legacyPrefix).toIntOrNull() == null) {
                return@mapNotNull null
            }
            store.getString(key)?.let { key to it }
        }.toMap()

    actual fun removeLegacyPayloads(keys: Collection<String>) {
        store.removeAll(keys)
    }
}
