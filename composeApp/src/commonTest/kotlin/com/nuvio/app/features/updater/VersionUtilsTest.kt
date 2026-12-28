package com.nuvio.app.features.updater

import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.Test

class VersionUtilsTest {
    @Test
    fun `stable release is newer than its prerelease`() {
        assertTrue(VersionUtils.isRemoteNewer("1.1.0", "1.1.0-rc.2"))
    }

    @Test
    fun `beta identifiers use numeric ordering`() {
        assertTrue(VersionUtils.isRemoteNewer("1.1.0-beta.10", "1.1.0-beta.9"))
    }

    @Test
    fun `prerelease for a later minor is newer than current stable`() {
        assertTrue(VersionUtils.isRemoteNewer("1.1.0-beta.1", "1.0.3"))
    }

    @Test
    fun `stable channel patch is not newer than later minor beta`() {
        assertFalse(VersionUtils.isRemoteNewer("1.0.4", "1.1.0-beta.2"))
    }

    @Test
    fun `version prefix and build metadata do not affect precedence`() {
        assertFalse(VersionUtils.isRemoteNewer("v1.0.0+18", "1.0.0+17"))
    }

    @Test
    fun `invalid remote version is not offered`() {
        assertFalse(VersionUtils.isRemoteNewer("latest", "1.0.0"))
    }

    @Test
    fun `legacy comparison accepts changed release labels`() {
        assertTrue(VersionUtils.isRemoteNewerLegacy("desktop-preview", "desktop-alpha"))
        assertFalse(VersionUtils.isRemoteNewerLegacy("desktop-preview", "desktop-preview"))
        assertFalse(VersionUtils.isRemoteNewerLegacy("", "desktop-preview"))
    }

    @Test
    fun `current beta naming is recognized as prerelease`() {
        assertTrue(VersionUtils.isPrerelease("0.8.12-beta"))
    }

    @Test
    fun `iptv mac builds are ordered by mac build number`() {
        assertTrue(VersionUtils.isRemoteNewerLegacy("1.1.0-beta.3-iptv.3.mac.2", "1.1.0-beta.3-iptv.3.mac.1"))
        assertFalse(VersionUtils.isRemoteNewerLegacy("1.1.0-beta.3-iptv.3.mac.1", "1.1.0-beta.3-iptv.3.mac.2"))
        assertFalse(VersionUtils.isRemoteNewerLegacy("1.1.0-beta.3-iptv.3.mac.2", "1.1.0-beta.3-iptv.3.mac.2"))
    }

    @Test
    fun `next iptv release is newer than a mac build of the previous one`() {
        assertTrue(VersionUtils.isRemoteNewerLegacy("1.1.0-beta.3-iptv.4.mac.1", "1.1.0-beta.3-iptv.3.mac.9"))
        assertTrue(VersionUtils.isRemoteNewerLegacy("1.1.0-beta.10-iptv.1.mac.1", "1.1.0-beta.9-iptv.7.mac.2"))
    }

    @Test
    fun `desktop builds continue the mac build numbering`() {
        assertTrue(VersionUtils.isRemoteNewerLegacy("1.1.0-beta.3-iptv.3.desktop.9", "1.1.0-beta.3-iptv.3.mac.8"))
        assertFalse(VersionUtils.isRemoteNewerLegacy("1.1.0-beta.3-iptv.3.mac.8", "1.1.0-beta.3-iptv.3.desktop.9"))
        assertTrue(VersionUtils.isRemoteNewerLegacy("1.1.0-beta.3-iptv.3.desktop.10", "1.1.0-beta.3-iptv.3.desktop.9"))
        assertTrue(VersionUtils.isRemoteNewerLegacy("1.1.0-beta.3-iptv.4.desktop.1", "1.1.0-beta.3-iptv.3.mac.8"))
        assertTrue(VersionUtils.isRemoteNewerLegacy("1.1.0-iptv.1.desktop.1", "1.1.0-beta.3-iptv.3.desktop.9"))
    }

    @Test
    fun `final iptv release is newer than its betas`() {
        assertTrue(VersionUtils.isRemoteNewerLegacy("1.1.0-iptv.1.mac.1", "1.1.0-beta.3-iptv.3.mac.2"))
        assertFalse(VersionUtils.isRemoteNewerLegacy("1.1.0-beta.3-iptv.3.mac.2", "1.1.0-iptv.1.mac.1"))
        assertTrue(VersionUtils.isRemoteNewerLegacy("1.1.0-rc.1-iptv.1.mac.1", "1.1.0-beta.3-iptv.3.mac.2"))
        assertTrue(VersionUtils.isRemoteNewerLegacy("1.2.0-beta.1-iptv.1.mac.1", "1.1.0-iptv.5.mac.3"))
    }

    @Test
    fun `builds named after releases without an iptv number stay in order`() {
        val oldestFirst = listOf(
            "1.1.0-beta.3-iptv.3.mac.8", "1.1.0-beta.6-iptv.3.desktop.7", "1.1.0.desktop.1", "1.1.1-beta.3.desktop.1",
            "1.1.1-beta.3.desktop.2", "1.1.1-beta.10.desktop.1", "1.1.1.desktop.1", "1.1.1.desktop.2", "1.1.2-beta.1.desktop.1",
        )
        oldestFirst.forEachIndexed { i, older ->
            assertFalse(VersionUtils.isRemoteNewerLegacy(older, older))
            oldestFirst.drop(i + 1).forEach { newer ->
                assertTrue(VersionUtils.isRemoteNewerLegacy(newer, older), "$newer after $older")
                assertFalse(VersionUtils.isRemoteNewerLegacy(older, newer), "$older after $newer")
            }
        }
        assertEquals(null, VersionUtils.compareIptvTags("1.1.1", "1.1.1-beta.3.desktop.1"))
    }
}
