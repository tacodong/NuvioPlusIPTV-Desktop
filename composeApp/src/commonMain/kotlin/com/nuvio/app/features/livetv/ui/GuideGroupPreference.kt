package com.nuvio.app.features.livetv.ui

import com.nuvio.app.features.livetv.model.ChannelGroup
import com.nuvio.app.features.livetv.sync.LiveTvDriveHttp

/** A local guide choice, independent of the group's name and the synced profile settings. */
private const val RailCollapsedKey = "guide_group_rail_collapsed"

internal class GuideGroupPreference(
    private val read: (String) -> String? = LiveTvDriveHttp::getString,
    private val write: (String, String?) -> Unit = LiveTvDriveHttp::putString,
) {
    fun load(profileId: Int, playlistId: String?): String? =
        runCatching { read(key(profileId, playlistId)) }.getOrNull()?.takeIf { it.isNotBlank() }

    fun select(profileId: Int, playlistId: String?, groupId: String) {
        runCatching { write(key(profileId, playlistId), groupId) }
    }

    fun railCollapsed(): Boolean = runCatching { read(RailCollapsedKey) }.getOrNull() == "1"

    fun setRailCollapsed(collapsed: Boolean) {
        runCatching { write(RailCollapsedKey, if (collapsed) "1" else null) }
    }

    private fun key(profileId: Int, playlistId: String?): String =
        "guide_group:$profileId:" + if (playlistId == null) "all" else "playlist:$playlistId"
}

/** Resolve without overwriting a preference when playlists are still loading or filters hide rows. */
internal fun resolveGuideGroup(saved: String?, groups: List<ChannelGroup>, showAll: Boolean): String? = when {
    saved == ChannelGroup.ALL && showAll -> ChannelGroup.ALL
    saved != ChannelGroup.ALL && groups.any { it.id == saved } -> saved
    showAll -> ChannelGroup.ALL
    else -> groups.firstOrNull { !it.special }?.id ?: groups.firstOrNull()?.id
}
