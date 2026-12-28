package com.nuvio.app.core.i18n

import com.nuvio.app.features.player.desktop.DesktopHostOs
import kotlin.test.Test
import kotlin.test.assertEquals

class ComputerNamesTest {
    @Test fun textsNameTheComputerTheyAreShownOn() {
        assertEquals("From your Mac", forThisComputer("From your PC", DesktopHostOs.MACOS))
        assertEquals("macOS could not read it. Look in the menu bar.",
            forThisComputer("Windows could not read it. Look in the system tray.", DesktopHostOs.MACOS))
        assertEquals("PCM audio", forThisComputer("PCM audio", DesktopHostOs.MACOS))
        assertEquals("From your PC on Linux", forThisComputer("From your PC on Windows", DesktopHostOs.LINUX))
        assertEquals("From your PC on Windows", forThisComputer("From your PC on Windows", DesktopHostOs.WINDOWS))
    }
}
