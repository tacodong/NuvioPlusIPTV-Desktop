package com.nuvio.app.features.livetv.data

import com.nuvio.app.features.sharing.SharingTransfer
import com.nuvio.app.isDesktop
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Desktop owns only this leaf; the rest of the Sports blob still travels normally. */
internal object SportsHideScoresSync {
    const val FIELD_ID = "live/sports#hideScores"
    const val DEVICE_ONLY = "This device only"
    private const val LEAF = "hideScores"

    private fun sportsKey(key: String): Boolean =
        key.removePrefix(MobileSetupSettings.LAYOUT).removeSuffix("_all")
            .replace(LiveTvKeys.PROFILE_SUFFIX, "") == LiveTvKeys.sports

    private fun bridgeKey(key: String): Boolean =
        key.startsWith(SharingTransfer.PREFIX + "mobile_") && key.substringAfter('/') == FIELD_ID

    private fun objectOrNull(raw: String?): JsonObject? = raw?.let { runCatching { parseObject(it) }.getOrNull() }

    private fun withLeaf(sports: JsonObject?, leaf: JsonElement?): JsonObject? {
        val fields = sports.orEmpty().toMutableMap()
        if (leaf == null) fields.remove(LEAF) else fields[LEAF] = leaf
        return fields.takeIf { it.isNotEmpty() }?.let(::JsonObject)
    }

    /** Omit the local value, or copy only the saved peer value back onto a whole-document write. */
    fun wire(data: JsonObject, saved: JsonObject? = null, keepSavedBridges: Boolean = true): JsonObject {
        if (!isDesktop) return data
        val out = data.toMutableMap()
        for (key in data.keys + saved.orEmpty().keys) {
            if (bridgeKey(key)) {
                saved?.get(key)?.takeIf { keepSavedBridges }?.let { out[key] = it } ?: out.remove(key)
            } else if (sportsKey(key)) {
                val sports = objectOrNull(LiveTvBackup.valueOf(data, key))
                val savedLeaf = saved?.let { objectOrNull(LiveTvBackup.valueOf(it, key))?.get(LEAF) }
                if (sports?.get(LEAF) == savedLeaf && (sports != null || key !in data)) continue
                val next = withLeaf(sports, savedLeaf)
                if (next == null) out.remove(key) else out[key] = buildJsonObject {
                    put("t", "str"); put("v", next.toString())
                }
            }
        }
        return JsonObject(out)
    }

    /** Called inside the import edit so a concurrent local toggle cannot be lost. */
    fun keepLocal(local: Map<String, PrefValue>, imported: MutableMap<String, PrefValue>) {
        if (!isDesktop) return
        val key = LiveTvKeys.sports
        val localLeaf = objectOrNull(local.str(key))?.get(LEAF)
        val sports = objectOrNull(imported.str(key))
        val next = withLeaf(sports, localLeaf)
        if (next == null) imported.remove(key) else imported[key] = next.toString()
    }

    /** A deliberate file backup can restore the local toggle, including the untouched default. */
    fun forFileBackup(data: JsonObject, local: Map<String, PrefValue>): JsonObject {
        if (!isDesktop) return data
        val key = LiveTvKeys.sports
        val leaf = objectOrNull(local.str(key))?.get(LEAF) ?: JsonPrimitive(false)
        val sports = withLeaf(objectOrNull(LiveTvBackup.valueOf(data, key)), leaf)!!
        return JsonObject(data + (key to buildJsonObject { put("t", "str"); put("v", sports.toString()) }))
    }
}
