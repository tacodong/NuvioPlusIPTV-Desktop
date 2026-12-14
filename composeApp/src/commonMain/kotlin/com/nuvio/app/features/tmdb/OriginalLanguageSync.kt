package com.nuvio.app.features.tmdb

import kotlinx.serialization.json.JsonObject

private val originalLanguageSyncKeys = setOf(
    "tmdb_prefer_original_language",
    "tmdb_original_language_only",
    "tmdb_original_language_opt_out",
)

/**
 * The TMDB keys replaceFromSyncPayload clears before applying [payload].
 *
 * Devices without the original-language setting (the phone and TV apps, older
 * desktop builds) sync TMDB settings without its keys. Clearing them then
 * would switch the setting off and drop the per-title choices here, so they
 * are only replaced when the payload carries at least one of them.
 */
internal fun tmdbSyncKeysToClear(syncKeys: List<String>, payload: JsonObject): List<String> =
    if (payload.keys.any { it in originalLanguageSyncKeys }) syncKeys
    else syncKeys.filterNot { it in originalLanguageSyncKeys }
