package com.nuvio.app.core.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DesktopFileDialogsTest {
    private val vpn = listOf("conf", "ovpn")

    @Test fun windowsTakesThePatternsAsTheName() = assertEquals("*.conf;*.ovpn", DesktopFileDialogs.windowsPatterns(vpn))

    @Test fun aTypedNameIsCheckedToo() {
        assertTrue(DesktopFileDialogs.hasExtension("Home.CONF", vpn))
        assertFalse(DesktopFileDialogs.hasExtension("Home.conf.exe", vpn))
        assertFalse(DesktopFileDialogs.hasExtension("conf", vpn))
    }
}
