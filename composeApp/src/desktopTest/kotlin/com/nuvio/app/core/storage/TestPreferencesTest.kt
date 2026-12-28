package com.nuvio.app.core.storage

import java.util.prefs.Preferences
import kotlin.test.Test
import kotlin.test.assertEquals

class TestPreferencesTest {
    @Test fun testsNeverReachThisComputersSavedSignIn() {
        assertEquals("Node", Preferences.userRoot().javaClass.simpleName)
        assertEquals("Node", Preferences.systemRoot().javaClass.simpleName)
    }
}
