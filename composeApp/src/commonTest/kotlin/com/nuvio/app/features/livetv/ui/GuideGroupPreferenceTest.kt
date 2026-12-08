package com.nuvio.app.features.livetv.ui

import com.nuvio.app.features.livetv.model.ChannelGroup
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GuideGroupPreferenceTest {
    private val recent = ChannelGroup(ChannelGroup.RECENT, "Recently watched", 1, special = true)
    private val favorites = ChannelGroup(ChannelGroup.FAVORITES, "Favorites", 1, special = true)
    private val news = ChannelGroup("news", "News", 3)
    private val sports = ChannelGroup("sports", "Sports", 2)
    private val groups = listOf(recent, favorites, news, sports)

    @Test
    fun freshInstancesRestoreIndependentProfileAndPlaylistChoices() {
        val disk = mutableMapOf<String, String?>()
        fun reopen() = GuideGroupPreference(disk::get) { key, value -> disk[key] = value }
        reopen().apply {
            select(1, null, news.id)
            select(1, "all", sports.id)
            select(1, "other", ChannelGroup.ALL)
            select(2, "all", recent.id)
        }
        reopen().apply {
            assertEquals(news.id, load(1, null))
            assertEquals(sports.id, load(1, "all"))
            assertEquals(ChannelGroup.ALL, load(1, "other"))
            assertEquals(recent.id, load(2, "all"))
            assertNull(load(2, null))
            assertNull(load(2, "other"))
        }
    }

    @Test
    fun rememberedVisibleGroupWinsIncludingSpecialGroups() {
        assertEquals(sports.id, resolveGuideGroup(sports.id, groups, showAll = true))
        assertEquals(recent.id, resolveGuideGroup(recent.id, groups, showAll = true))
        assertEquals(ChannelGroup.ALL, resolveGuideGroup(ChannelGroup.ALL, groups, showAll = true))
    }

    @Test
    fun allIsDefaultWhenShownOtherwiseFirstOrdinaryGroupWins() {
        assertEquals(ChannelGroup.ALL, resolveGuideGroup(null, groups, showAll = true))
        assertEquals(ChannelGroup.ALL, resolveGuideGroup("removed", groups, showAll = true))
        assertEquals(news.id, resolveGuideGroup("removed", groups, showAll = false))
        assertEquals(news.id, resolveGuideGroup(ChannelGroup.ALL, groups, showAll = false))
        assertEquals(recent.id, resolveGuideGroup("removed", listOf(recent, favorites), showAll = false))
        assertNull(resolveGuideGroup(null, emptyList(), showAll = false))
    }

    @Test
    fun groupRailCollapseSurvivesReopening() {
        val disk = mutableMapOf<String, String?>()
        fun reopen() = GuideGroupPreference(disk::get) { key, value -> disk[key] = value }
        assertFalse(reopen().railCollapsed())
        reopen().setRailCollapsed(true)
        assertTrue(reopen().railCollapsed())
        reopen().setRailCollapsed(false)
        assertFalse(reopen().railCollapsed())
    }
}
