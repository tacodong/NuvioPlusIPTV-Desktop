package com.nuvio.app.features.player.desktop

import com.nuvio.app.features.livetv.model.LiveChannel
import com.nuvio.app.features.livetv.player.matchLiveChannelNumber
import kotlin.test.Test
import kotlin.test.assertNull
import kotlin.test.assertSame

class LiveChannelNumberTest {
    private fun channel(key: String, number: Int) = LiveChannel(
        key = key, sourceId = "source", sourceName = "Playlist", name = key,
        tvgId = null, tvgName = null, logo = null, groupId = "group", group = "Group",
        number = number, url = "https://example.invalid/live",
    )

    @Test fun prefersDisplayedGroupNumberAndItsOrder() {
        val original = channel("base", 101)
        val placement = original.copy(key = "base\ncopy:custom", number = 42)
        val duplicate = channel("duplicate", 42)
        assertSame(placement, matchLiveChannelNumber(42, listOf(placement, duplicate), listOf(duplicate, original)))
    }

    @Test fun fallsBackToExactVisibleNumberAndRejectsUnknownNumbers() {
        val original = channel("base", 101)
        val renumbered = channel("other", 420)
        assertSame(renumbered, matchLiveChannelNumber(420, listOf(original), listOf(renumbered)))
        assertNull(matchLiveChannelNumber(42, listOf(original), listOf(renumbered)))
    }

    @Test fun doesNotReturnChannelsDeniedByThePlaybackGuard() {
        val denied = channel("locked", 42)
        val allowed = channel("open", 42)
        assertSame(allowed, matchLiveChannelNumber(42, listOf(denied), listOf(denied, allowed)) { it !== denied })
        assertNull(matchLiveChannelNumber(42, listOf(denied), listOf(denied)) { false })
    }
}
