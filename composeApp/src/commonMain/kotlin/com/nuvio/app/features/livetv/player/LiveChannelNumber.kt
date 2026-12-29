package com.nuvio.app.features.livetv.player

import com.nuvio.app.features.livetv.model.LiveChannel

/** Numbers can repeat; use the group's displayed numbering before the full visible list. */
internal fun matchLiveChannelNumber(
    number: Int,
    group: List<LiveChannel>,
    visible: List<LiveChannel>,
    admitted: (LiveChannel) -> Boolean = { true },
): LiveChannel? = group.firstOrNull { it.number == number && admitted(it) }
    ?: visible.firstOrNull { it.number == number && admitted(it) }
