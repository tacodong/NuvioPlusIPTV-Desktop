package com.nuvio.app.features.livetv.mui

import com.nuvio.app.features.livetv.model.ChannelGroup
import kotlin.test.Test
import kotlin.test.assertEquals

class MuiGuideRulesTest {
    @Test
    fun numberedFeedsShowTheirEventFirst() {
        assertEquals("Rivertown vs Lakeside" to "12.23 4:25PM ET  ·  PPV 14", guideFeedLabel("PPV 14: Rivertown vs Lakeside (12.23 4:25PM ET)"))
        assertEquals("Rivertown vs Lakeside" to "PPV 14", guideFeedLabel("PPV 14: Rivertown vs Lakeside"))
        assertEquals("Harbor News HD" to null, guideFeedLabel("Harbor News HD"))
        assertEquals("Channel 7:30 Show" to null, guideFeedLabel("Channel 7:30 Show"), "A clock time is not a feed number")
    }

    @Test
    fun groupsSitUnderTheirPlaylistOnlyWhenThereAreSeveral() {
        val all = ChannelGroup(ChannelGroup.ALL, "All channels", 9, special = true)
        val a = ChannelGroup("a:news", "News", 4, sourceId = "a")
        val b = ChannelGroup("b:news", "News", 5, sourceId = "b")
        val names = mapOf("a" to "First", "b" to "Second")
        fun keys(groups: List<ChannelGroup>, headings: Boolean = true, collapsed: Set<String> = emptySet()) =
            muiGroupEntries(groups, headings, collapsed, names).map { it.key }

        assertEquals(listOf(all.id, "a:news"), keys(listOf(all, a)))
        assertEquals(listOf(all.id, "playlist:a", "a:news", "playlist:b", "b:news"), keys(listOf(all, a, b)))
        assertEquals(listOf(all.id, "playlist:a", "playlist:b", "b:news"), keys(listOf(all, a, b), collapsed = setOf("a")))
        assertEquals(listOf(all.id, "a:news", "b:news"), keys(listOf(all, a, b), headings = false))
    }
}
