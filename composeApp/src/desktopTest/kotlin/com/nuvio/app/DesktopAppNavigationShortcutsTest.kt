package com.nuvio.app

import java.awt.event.InputEvent
import java.awt.event.KeyEvent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DesktopAppNavigationShortcutsTest {
    @Test
    fun usesCommandOnMacAndControlElsewhere() {
        for (mac in listOf(true, false)) {
            val expected = if (mac) InputEvent.META_DOWN_MASK else InputEvent.CTRL_DOWN_MASK
            val other = if (mac) InputEvent.CTRL_DOWN_MASK else InputEvent.META_DOWN_MASK
            assertEquals(AppScreenTab.Settings, desktopNavigationShortcut(KeyEvent.VK_COMMA, expected, mac))
            assertEquals(AppScreenTab.Search, desktopNavigationShortcut(KeyEvent.VK_F, expected, mac))
            assertNull(desktopNavigationShortcut(KeyEvent.VK_COMMA, other, mac))
            assertNull(desktopNavigationShortcut(KeyEvent.VK_F, other, mac))
        }
    }

    @Test
    fun leavesTypingAndOtherShortcutsAlone() {
        val ctrl = InputEvent.CTRL_DOWN_MASK
        assertNull(desktopNavigationShortcut(KeyEvent.VK_COMMA, 0, isMac = false))
        assertNull(desktopNavigationShortcut(KeyEvent.VK_F, 0, isMac = false))
        assertNull(desktopNavigationShortcut(KeyEvent.VK_F, ctrl or InputEvent.SHIFT_DOWN_MASK, isMac = false))
        assertNull(desktopNavigationShortcut(KeyEvent.VK_A, ctrl, isMac = false))
    }
}
