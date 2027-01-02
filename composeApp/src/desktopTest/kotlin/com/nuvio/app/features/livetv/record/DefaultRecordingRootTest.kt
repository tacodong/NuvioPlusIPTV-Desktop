package com.nuvio.app.features.livetv.record

import com.nuvio.app.features.player.desktop.DesktopHostOs
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

class DefaultRecordingRootTest {
    private val home = Files.createTempDirectory("nuvio-recordings").toFile()

    @AfterTest fun remove() { home.deleteRecursively() }

    private fun root(os: DesktopHostOs) = defaultRecordingRoot(home, "Nuvio Recordings", os).relativeTo(home)

    @Test fun eachComputerUsesItsOwnVideosFolder() {
        assertEquals(File("Movies/Nuvio Recordings"), root(DesktopHostOs.MACOS))
        assertEquals(File("Videos/Nuvio Recordings"), root(DesktopHostOs.WINDOWS))
        assertEquals(File("Videos/Nuvio Recordings"), root(DesktopHostOs.LINUX))
    }

    @Test fun recordingsMadeByAnEarlierVersionStayInUse() {
        File(home, "Movies").mkdirs()
        assertEquals(File("Videos/Nuvio Recordings"), root(DesktopHostOs.WINDOWS))
        File(home, "Movies/Nuvio Recordings").mkdirs()
        assertEquals(File("Movies/Nuvio Recordings"), root(DesktopHostOs.WINDOWS))
    }
}
