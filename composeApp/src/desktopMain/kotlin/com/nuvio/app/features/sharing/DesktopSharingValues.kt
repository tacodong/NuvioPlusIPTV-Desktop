package com.nuvio.app.features.sharing

import kotlinx.serialization.json.*

/** Keep the existing desktop scalar/JSON-array format; only the wire representation is tagged. */
internal object DesktopSharingValues {
    fun decode(text: String, type: String): JsonElement? {
        val value: Any = when (type) {
            "b" -> text.toBooleanStrictOrNull()
            "i" -> text.toIntOrNull()
            "l" -> text.toLongOrNull()
            "f" -> text.toFloatOrNull()?.takeIf(Float::isFinite)
            "s" -> runCatching { Json.decodeFromString<List<String>>(text).toSet() }.getOrNull()
            "str" -> text
            else -> error("Unsupported setting type")
        } ?: return null
        return SharingValue.encode(value)
    }

    fun encode(value: JsonElement, type: String): String {
        require(SharingSnapshot.valid(value) && value.jsonObject.getValue("t").jsonPrimitive.content == type) {
            "Invalid settings value type."
        }
        val payload = value.jsonObject.getValue("v")
        return when (type) {
            "b" -> payload.jsonPrimitive.boolean.toString()
            "i" -> payload.jsonPrimitive.int.toString()
            "l" -> payload.jsonPrimitive.long.toString()
            "f" -> payload.jsonPrimitive.float.also { require(it.isFinite()) }.toString()
            "s" -> Json.encodeToString(payload.jsonArray.map { it.jsonPrimitive.content }.distinct().sorted())
            "str" -> payload.jsonPrimitive.content
            else -> error("Unsupported setting type")
        }
    }

    // Some catalog rows have no declared wire type. Use their native accessor type, not
    // inference from the text (a string like "false" or "[\"en\"]" must stay a string).
    fun type(field: SharingField): String {
        if (field.path.isNotEmpty()) return "str"
        field.valueType?.let { return it }
        if (field.owner == "native:nuvio_mdblist_settings" || field.owner == "native:nuvio_theme_settings" ||
            field.owner == "native:nuvio_trakt_comments") return "b"
        if (field.owner == "native:nuvio_tmdb_settings") return if (field.key in tmdbSets) "s" else "b"
        return inferred[field.key] ?: "str"
    }

    private val tmdbSets = setOf("tmdb_original_language_only", "tmdb_original_language_opt_out")
    private val inferred = buildMap {
        fun register(type: String, keys: String) = keys.trim().split(Regex("\\s+")).forEach { put(it, type) }
        register("b", """
            animeskip_enabled auto_skip_movie_credits auto_skip_post_credits auto_switch_playback_engine_on_error
            buffer_engine_enabled chapter_title_enabled downmix_enabled external_player_enabled external_player_forward_subtitles
            external_player_send_skip_segments hold_to_speed_enabled intro_submit_enabled maintain_original_audio_on_downmix
            map_dv7_to_hevc pause_overlay_enabled persist_audio_amplification preload_next_episode_sources remember_audio_delay_per_device
            show_loading_overlay show_parental_guide show_player_loading_status skip_intro_enabled still_watching_enabled
            stream_auto_play_fallback_on_failure stream_auto_play_next_episode_enabled stream_auto_play_next_episode_fallback_enabled
            stream_auto_play_prefer_binge_group stream_auto_play_reuse_binge_group stream_reuse_last_link_enabled subtitle_bold
            subtitle_outline_enabled subtitle_show_only_preferred_languages subtitle_strip_sdh subtitle_use_forced_subtitles
            touch_gestures_enabled use_legacy_player_layout use_libass vod_cache_enabled show_addon_logo show_badges_in_player
            show_file_size_badges enable_upload hide_torrent_stats p2p_enabled debrid_cloud_library_enabled debrid_enabled
        """)
        register("i", """
            audio_amplification_db back_buffer_duration_ms buffer_for_playback_after_rebuffer_ms buffer_for_playback_ms
            center_mix_level_db decoder_priority max_buffer_ms min_buffer_ms still_watching_episode_threshold
            stream_auto_play_fallback_max_sources stream_auto_play_fallback_startup_timeout_seconds stream_auto_play_timeout_seconds
            stream_reuse_last_link_cache_hours subtitle_bottom_offset subtitle_font_size_sp subtitle_outline_width target_buffer_size_mb
            vod_cache_size_mb debrid_instant_playback_preparation_limit debrid_stream_max_results
        """)
        register("f", "hold_to_speed_value next_episode_threshold_minutes_before_end_v2 next_episode_threshold_percent_v2")
        register("s", "auto_skip_segment_types stream_auto_play_selected_addons stream_auto_play_selected_plugins")
    }
}
