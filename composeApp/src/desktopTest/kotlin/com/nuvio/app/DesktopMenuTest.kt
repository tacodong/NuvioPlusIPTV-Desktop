package com.nuvio.app

import com.nuvio.app.features.livetv.model.LiveTvSettings
import kotlin.test.Test
import kotlin.test.assertEquals

class DesktopMenuTest {
    private val all = MenuPage.entries.toSet()
    private val full = DesktopMenuContent(calendar = true, recordings = true, downloads = true)

    private fun ids(
        settings: LiveTvSettings = LiveTvSettings(),
        content: DesktopMenuContent = full,
        available: Set<MenuPage> = all,
    ) = DesktopMenu.pages(available, settings, content).joinToString(",") { it.id }

    @Test
    fun `usual order is Android TV's`() {
        assertEquals("home,search,library,calendar,livetv,sports,ondemand,recordings,downloads,nutube,music,settings", ids())
    }

    @Test
    fun `calendar, recordings and downloads wait for something to show`() {
        assertEquals("home,search,library,livetv,sports,nutube,music,settings",
            ids(content = DesktopMenuContent(), available = all - MenuPage.OnDemand))
        assertEquals("home,search,library,calendar,livetv,sports,ondemand,nutube,music,settings",
            ids(LiveTvSettings(calendarInMenu = true), DesktopMenuContent()))
    }

    @Test
    fun `follows the saved order and puts pages it doesn't mention in their usual place`() {
        assertEquals("home,livetv,sports,ondemand,recordings,downloads,search,library,calendar,videos,music,settings"
            .replace("videos", "nutube"),
            ids(LiveTvSettings(sideMenuOrder = "home,livetv,search,library,calendar,videos,music")))
    }

    @Test
    fun `pages taken off the menu stay off, but desktop keeps search and library`() {
        assertEquals("home,search,library,livetv,sports,nutube,music,settings",
            ids(LiveTvSettings(sideMenuHidden = "search,library,calendar,downloads", recordingsInSidebar = false, onDemandInSidebar = false)))
    }

    @Test
    fun `every menu page keeps its own tab except NuTube and Music`() {
        assertEquals(setOf(MenuPage.NuTube, MenuPage.Music), all.filter { it.desktopTab == null }.toSet())
    }
}
