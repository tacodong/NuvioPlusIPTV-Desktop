package com.nuvio.app.features.livetv.ui

import com.nuvio.app.features.livetv.model.ChannelGroup
import com.nuvio.app.features.livetv.model.ChannelPlacement
import com.nuvio.app.features.livetv.model.LiveChannel

/**
 * The channels that up and down go through while [currentKey] plays, in the guide's order: the group
 * picked in the player, else the one the channel was opened from ([browsedGroupId], [all] for All
 * channels), else the channel's own group. Never Recently watched: it reorders itself on every change,
 * so stepping through it only goes back and forth between the last two channels.
 */
internal fun steppingChannels(
    currentKey: String?,
    pickedGroupId: String?,
    browsedGroupId: String?,
    sections: List<LiveGroupSection>,
    all: () -> List<LiveChannel>,
): List<LiveChannel> {
    fun List<LiveChannel>.playing() = any { it.key == currentKey }
    val usable = sections.filter { it.group.id != ChannelGroup.RECENT }
    fun group(id: String?) = usable.firstOrNull { it.group.id == id }?.channels?.takeIf { it.playing() }
    // Picked on purpose, so it counts even without this channel: the first step then goes into it.
    usable.firstOrNull { it.group.id == pickedGroupId }?.let { return it.channels }
    if (browsedGroupId == ChannelGroup.ALL) all().takeIf { it.playing() }?.let { return it }
    group(browsedGroupId)?.let { return it }
    group(currentKey?.let(ChannelPlacement::groupOf))?.let { return it }
    return (usable.firstOrNull { !it.group.special && it.channels.playing() }
        ?: usable.firstOrNull { it.channels.playing() }
        ?: usable.firstOrNull { it.group.id == browsedGroupId }
        ?: usable.firstOrNull { !it.group.special }
        ?: usable.firstOrNull())?.channels.orEmpty()
}
