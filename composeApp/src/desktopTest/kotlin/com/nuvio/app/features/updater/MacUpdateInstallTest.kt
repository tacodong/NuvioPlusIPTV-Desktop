package com.nuvio.app.features.updater

import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MacUpdateInstallTest {
    @Test
    fun `app bundle is found from the jpackage launcher path`() {
        assertEquals(
            "/Applications/Nuvio+IPTV.app",
            macAppBundlePath("/Applications/Nuvio+IPTV.app/Contents/MacOS/Nuvio+IPTV"),
        )
    }

    @Test
    fun `no bundle outside a packaged app`() {
        assertNull(macAppBundlePath(null))
        assertNull(macAppBundlePath("/usr/bin/java"))
    }

    @Test
    fun `without a bundle or a dmg there is nothing to replace`() {
        assertNull(macUpdateCommands(File("/tmp/Nuvio.dmg"), null, 1L))
        assertNull(macUpdateCommands(File("/tmp/Nuvio.pkg"), "/Applications/Nuvio+IPTV.app", 1L))
    }

    @Test
    fun `only the swap waits for the app to quit`() {
        val commands = assertNotNull(macUpdateCommands(File("/tmp/Nuvio.dmg"), "/Applications/Nuvio+IPTV.app", 42L))
        val stage = commands.stage.last()
        val swap = commands.swap.last()

        // macOS ends the swap about a second after the app quits, so nothing slow may be in it.
        assertTrue("hdiutil attach" in stage && "ditto" in stage)
        assertFalse("hdiutil" in swap || "ditto" in swap)
        assertFalse("kill -0" in stage)
        assertTrue("kill -0 42" in swap)
        assertTrue("open -n '/Applications/Nuvio+IPTV.app'" in swap)
    }

    @Test
    fun `swap replaces the app and a failed swap keeps the old one`() {
        if (!File("/bin/sh").exists()) return
        val root = Files.createTempDirectory("nuvio-swap").toFile()
        try {
            val bin = root.resolve("bin").apply { mkdirs() }
            bin.resolve("open").apply { writeText("#!/bin/sh\nexit 0\n"); setExecutable(true) }
            val app = root.resolve("Nuvio+IPTV.app").apply { mkdirs() }
            val staged = root.resolve(".Nuvio+IPTV.app.updating").apply { mkdirs() }
            app.resolve("version").writeText("old")
            staged.resolve("version").writeText("new")
            val dmg = root.resolve("Nuvio.dmg").apply { writeText("dmg") }
            val swap = assertNotNull(macUpdateCommands(dmg, app.path, endedPid())).swap
            fun run() = ProcessBuilder(swap)
                .apply { environment()["PATH"] = "${bin.path}:/usr/bin:/bin" }
                .redirectErrorStream(true)
                .redirectOutput(root.resolve("log"))
                .start()
                .waitFor()

            run()
            assertEquals("new", app.resolve("version").readText())
            assertFalse(staged.exists() || root.resolve(".Nuvio+IPTV.app.previous").exists() || dmg.exists())

            run() // Nothing staged this time.
            assertEquals("new", app.resolve("version").readText())
        } finally {
            root.deleteRecursively()
        }
    }

    private fun endedPid(): Long = ProcessBuilder("/bin/sh", "-c", "exit 0").start().also { it.waitFor() }.pid()
}
