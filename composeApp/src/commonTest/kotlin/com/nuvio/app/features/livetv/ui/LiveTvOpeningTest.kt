package com.nuvio.app.features.livetv.ui

import com.nuvio.app.features.livetv.model.ChannelGroup
import com.nuvio.app.features.livetv.model.OpenGroup
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LiveTvOpeningTest {
    @Test
    fun opensOnTheChosenTab() {
        assertTrue(LiveTvOpening.startsOnGuide("guide", last = "channels"))
        assertFalse(LiveTvOpening.startsOnGuide("channels", last = "guide"))
        assertFalse(LiveTvOpening.startsOnGuide("", last = "guide"), "Never chosen: the channel list, as before")
    }

    @Test
    fun lastUsedFollowsTheRememberedTab() {
        assertTrue(LiveTvOpening.startsOnGuide("last", last = "guide"))
        assertFalse(LiveTvOpening.startsOnGuide("last", last = "channels"))
    }

    @Test
    fun opensOnTheChosenGroup() {
        assertEquals("news", LiveTvOpening.group(OpenGroup.LAST) { "news" })
        assertEquals(ChannelGroup.FAVORITES, LiveTvOpening.group(OpenGroup.FAVORITES) { "news" })
        assertNull(LiveTvOpening.group(OpenGroup.DEFAULT) { "news" })
    }
}
