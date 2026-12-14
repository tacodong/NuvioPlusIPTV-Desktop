package com.nuvio.app.features.livetv.sync

import com.nuvio.app.features.livetv.data.*
import com.nuvio.app.features.livetv.model.PlaylistSource
import kotlinx.serialization.json.*
import kotlin.test.*

class TvRelayTest {
    @Test fun directSyncTakesOverOnlyWithTheOfficialServiceAndAnAppKey() {
        val service = com.nuvio.app.features.livetv.ForkService.URL
        assertNotEquals(desktopBaseOwner("same", service), desktopBaseOwner("same", "https://standin.invalid"))
        assertNotEquals(desktopBaseOwner("one", service), desktopBaseOwner("two", service))
        assertTrue(nativeSetupConfigured(service, true))
        assertTrue(nativeSetupConfigured("$service/", true))
        assertFalse(nativeSetupConfigured(service, false))
        assertFalse(nativeSetupConfigured("https://standin.invalid", true))
        assertFalse(nativeSetupConfigured("$service.other.invalid", true))
    }

    @Test fun cutoverClearsOnlyTheRelayOptInAndCannotResumeOnDowngrade() {
        var pairing: String? = "paired"
        assertEquals("paired", startupPairing(false, { pairing }, { pairing = null }))
        assertNull(startupPairing(true, { error("must not load relay") }, { pairing = null }))
        assertNull(pairing)
        assertNull(startupPairing(false, { pairing }, { error("no second retirement") }))
    }

    private val owner = "a".repeat(64)
    private fun playlist(id: String, url: String) = PlaylistSource(id, id, url)
    private fun snapshot(link: String = "https://example.invalid/live") = LiveTvBackup.exportForSync(mapOf(
        LiveTvKeys.playlists to PrefValue.Str(LiveTvCodec.encodePlaylists(listOf(playlist("tv", link)))),
        "favorites_p2" to PrefValue.Str("""["news"]"""),
        "playlist_refresh_hours" to PrefValue.Int(12),
        "network_folder" to PrefValue.Str("private"),
        "vpn_profiles_v1" to PrefValue.Str("private"),
        "parental_pin" to PrefValue.Str("private"),
        "unknown_tv_setting" to PrefValue.Bool(true),
    ))
    private fun response(data: JsonObject) = owner + "\n" + buildJsonObject {
        put("format", "nuvio-plus-iptv-backup")
        put("version", 1)
        put("data", data)
    }

    @Test fun acceptsOnlyThePairedAccountAndCompleteTvSources() {
        assertEquals(1, TvRelay.decode(response(snapshot()), owner).playlistCount)
        assertFails { TvRelay.decode(response(snapshot()), "b".repeat(64)) }
        assertFails { TvRelay.decode(response(snapshot()).replace("\"version\":1", "\"version\":2"), owner) }
        assertFails { TvRelay.decode(response(JsonObject(snapshot() - LiveTvKeys.playlists)), owner) }
        val broken = buildJsonObject { put("t", "str"); put("v", "[{}]") }
        assertFails { TvRelay.decode(response(JsonObject(snapshot() + (LiveTvKeys.epgs to broken))), owner) }
    }

    @Test fun preservesLocalDataUpdatesByIdAndSkipsUnchangedBackups() {
        var stored = mapOf<String, PrefValue>(
            LiveTvKeys.playlists to PrefValue.Str(LiveTvCodec.encodePlaylists(listOf(playlist("desk", "https://example.invalid/local")))),
            "favorites_p2" to PrefValue.Str("""["local"]"""),
            "favorites_p3" to PrefValue.Str("""["other"]"""),
            "parental_pin" to PrefValue.Str("local"),
        )
        val prefs = LiveTvPreferencesStore().apply { installPersistence({ stored }, { stored = it }) }
        var copies = 0
        var reloads = 0
        fun sync(data: JsonObject) = TvRelay.apply(prefs, TvRelay.portable(data), { true }, { copies++; true }, { reloads++ })
        assertTrue(sync(snapshot()))
        assertFalse(sync(snapshot()))
        assertTrue(sync(snapshot("https://example.invalid/new")))
        val saved = LiveTvPreferencesStore().apply { installPersistence({ stored }, {}) }
        assertEquals(setOf("desk", "tv"), saved.currentPlaylists().map { it.id }.toSet())
        assertEquals("https://example.invalid/new", saved.currentPlaylists().first { it.id == "tv" }.url)
        assertEquals(PrefValue.Int(12), stored["playlist_refresh_hours"])
        assertEquals(PrefValue.Str("local"), stored["parental_pin"])
        assertEquals(PrefValue.Str("""["other"]"""), stored["favorites_p3"])
        val favorites = (stored["favorites_p2"] as PrefValue.Str).value
        assertTrue("news" in favorites && "local" in favorites)
        assertTrue(stored.keys.none { it in setOf("vpn_profiles_v1", "network_folder", "unknown_tv_setting") })
        assertEquals(2, copies)
        assertEquals(2, reloads)
    }

    @Test fun failedRecoveryCopyOrAccountSwitchLeavesLocalPreferencesAlone() {
        val prefs = LiveTvPreferencesStore().apply { installPersistence({ null }, {}) }
        val before = prefs.rawData.value
        for (active in listOf(false, true)) {
            assertFails { TvRelay.apply(prefs, TvRelay.portable(snapshot()), { active }, { !active }, { fail() }) }
            assertEquals(before, prefs.rawData.value)
        }
    }
}
