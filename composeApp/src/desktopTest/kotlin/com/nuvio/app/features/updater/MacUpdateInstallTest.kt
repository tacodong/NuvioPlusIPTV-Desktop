package com.nuvio.app.features.updater

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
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
    fun `without a bundle the dmg is opened for the user`() {
        val dmg = File("/tmp/Nuvio.dmg")
        assertEquals(listOf("open", dmg.absolutePath), macInstallerCommand(dmg, null, 1L))
    }

    @Test
    fun `packaged app is replaced in place from the dmg`() {
        val command = macInstallerCommand(File("/tmp/Nuvio.dmg"), "/Applications/Nuvio+IPTV.app", 42L)
        assertEquals("sh", command.first())
        val script = command.last()
        assertTrue("kill -0 42" in script)
        assertTrue("hdiutil attach" in script)
        assertTrue("ditto" in script)
        assertTrue("open '/Applications/Nuvio+IPTV.app'" in script)
    }
}
