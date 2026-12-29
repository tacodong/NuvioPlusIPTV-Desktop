package com.nuvio.app.features.sharing

import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Map the portable catalog onto existing physical .properties keys, without renaming any. */
internal object DesktopSharingKeys {
    fun file(field: SharingField): String = when (field.owner) {
        "native:app_icon_settings" -> "nuvio_app_icon"
        "native:nuvio_stream_badge_settings" -> if (field.key == "debrid_stream_badge_rules")
            "nuvio_debrid_settings" else "nuvio_stream_badge_settings"
        else -> field.owner.removePrefix("native:")
    }

    private fun base(field: SharingField): String = when (field.owner) {
        "native:app_icon_settings" -> "selected_icon_key"
        "native:nuvio_trakt_comments" -> "trakt_comments_enabled"
        "native:nuvio_home_catalog_settings" -> "home_catalog_settings"
        "native:nuvio_collection_mobile_settings", "native:nuvio_continue_watching_preferences",
        "native:nuvio_episode_release_notifications", "native:nuvio_meta_screen_settings",
        "native:nuvio_poster_card_style", "native:nuvio_trakt_settings" -> field.key.removeSuffix("_payload")
        else -> field.key
    }

    fun key(field: SharingField, profile: Int, shared: Boolean = false): String =
        if (!field.profiled) base(field) else "${base(field)}_${if (shared) "all" else profile.toString()}"

    fun supports(field: SharingField): Boolean = when (field.owner) {
        "seek_thumbnails", "native:seek_thumbnails" -> false
        // Desktop keeps its own NuTube and Music settings; it does not read the phone and TV ones yet.
        "media:nutube", "media:music" -> false
        "native:nuvio_player_settings" -> !field.key.startsWith("android_") && field.key !in androidPlayerKeys
        else -> true
    }

    private val androidPlayerKeys = setOf("adaptive_vod_buffer_enabled", "exo_native_memory_enabled", "tunneling_enabled")

    val nativeFields by lazy {
        SharingCatalog.fields.filter { it.owner.startsWith("native:") && !it.ownerManaged && supports(it) }
    }
    private val byFile by lazy { nativeFields.groupBy(::file).mapValues { (_, fields) -> fields.groupBy(::base) } }

    fun relevant(file: String, key: String): Boolean {
        val fields = byFile[file] ?: return false
        val base = if (key.endsWith("_all") || key.substringAfterLast('_').toIntOrNull() != null)
            key.substringBeforeLast('_') else key
        return (fields[key] ?: fields[base]).orEmpty().any { it.deviceOnly == null }
    }

    fun route(file: String, key: String): Route {
        val fields = byFile[file]?.get(key.substringBeforeLast('_')) ?: return Route(key)
        val profile = key.substringAfterLast('_').toIntOrNull() ?: return Route(key)
        val rules = SharingPolicy.current
        val shared = fields.filter { it.canCopy && rules.isExplicit(it, profile) && rules.scope(it, profile) == SharingScope.ALL_PROFILES }
        return when {
            shared.isEmpty() -> Route(key)
            shared.first().path.isEmpty() -> Route(key(shared.first(), profile, true))
            else -> Route(key, key(shared.first(), profile, true), shared)
        }
    }

    /** A JSON-backed setting can share selected leaves while the other leaves stay per-profile. */
    class Route(private val local: String, private val shared: String? = null, private val leaves: List<SharingField> = emptyList()) {
        fun read(raw: (String) -> String?): String? {
            val own = raw(local)
            val sharedKey = shared ?: return own
            return patch(own, snapshot(raw(sharedKey)))
        }

        fun write(value: String?, raw: (String) -> String?): Map<String, String?> {
            val sharedKey = shared ?: return mapOf(local to value)
            val own = raw(local)
            val common = raw(sharedKey)
            val old = snapshot(patch(own, snapshot(common)))
            val incoming = snapshot(value)
            val changed = leaves.filter { old[it.id] != incoming[it.id] }
            return buildMap {
                put(local, patch(value, snapshot(own)))
                if (changed.isNotEmpty()) put(sharedKey, patch(common, incoming, changed))
            }
        }

        private fun snapshot(text: String?) = SharingSnapshot.readMany(text?.let(SharingValue::encode), leaves)
        private fun patch(text: String?, values: Map<String, kotlinx.serialization.json.JsonElement>, fields: List<SharingField> = leaves) =
            SharingSnapshot.patch(text?.let(SharingValue::encode), fields, values)?.jsonObject?.getValue("v")?.jsonPrimitive?.content
    }
}
