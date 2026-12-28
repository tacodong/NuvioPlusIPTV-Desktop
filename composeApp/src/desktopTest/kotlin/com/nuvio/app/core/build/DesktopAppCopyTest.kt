package com.nuvio.app.core.build

import com.nuvio.app.core.storage.MacKeychainKey
import com.nuvio.app.features.livetv.record.desktopRecordingChoices
import com.nuvio.app.features.menubar.DesktopLoginItem
import com.nuvio.app.features.player.desktop.DesktopHostOs
import com.nuvio.app.features.updater.AppUpdaterPlatform
import java.io.File
import java.util.Base64
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DesktopAppCopyTest {
    private val before = System.getProperty(DesktopAppCopy.PROPERTY)

    @AfterTest fun restore() {
        if (before == null) System.clearProperty(DesktopAppCopy.PROPERTY)
        else System.setProperty(DesktopAppCopy.PROPERTY, before)
    }

    @Test fun theInstalledAppKeepsItsNames() {
        System.clearProperty(DesktopAppCopy.PROPERTY)
        assertEquals("Nuvio+IPTV", DesktopAppCopy.name("Nuvio+IPTV"))
        assertEquals("Nuvio+IPTV saved sign-ins", keychainItem())
        assertEquals("Nuvio Recordings", recordingFolder())
    }

    @Test fun aTestCopyUsesItsOwnNamesAndLeavesTheInstalledAppsAlone() {
        System.setProperty(DesktopAppCopy.PROPERTY, "true")
        assertEquals("Nuvio+IPTV saved sign-ins Preview", keychainItem())
        assertEquals("Nuvio Recordings Preview", recordingFolder())
        assertFalse(DesktopLoginItem(DesktopHostOs.MACOS, launcher = { "/x" }).isAvailable)
        assertFalse(AppUpdaterPlatform.isSupported)
    }

    private fun recordingFolder() = File(desktopRecordingChoices().first().root).name

    private fun keychainItem(): String {
        val asked = mutableListOf<List<String>>()
        MacKeychainKey(run = { arguments, _ ->
            asked += arguments
            MacKeychainKey.ToolResult(0, Base64.getEncoder().encodeToString(ByteArray(32)))
        }).key(create = false)
        assertTrue(asked.size == 1)
        return asked.single().let { it[it.indexOf("-s") + 1] }
    }
}
