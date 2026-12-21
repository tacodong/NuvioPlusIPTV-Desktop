package com.nuvio.app.features.livetv

import com.nuvio.app.features.livetv.data.LiveTvKeys
import com.nuvio.app.features.livetv.data.LiveTvPreferencesStore
import com.nuvio.app.features.livetv.data.SportsHideScoresSync
import com.nuvio.app.features.livetv.data.exportForBackup
import com.nuvio.app.features.livetv.data.exportForSync
import com.nuvio.app.features.livetv.data.importFromBackup
import com.nuvio.app.features.livetv.data.importFromSync
import com.nuvio.app.features.livetv.data.parseObject
import com.nuvio.app.features.livetv.sports.SportsSettings
import com.nuvio.app.features.sharing.SharingCatalog
import com.nuvio.app.features.sharing.SharingRules
import com.nuvio.app.features.sharing.SharingScope
import com.nuvio.app.features.sharing.SharingTransfer
import com.nuvio.app.isDesktop
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SportsSettingsSyncTest {
    private val key = LiveTvKeys.sports
    private class TestStore : LiveTvPreferencesStore() {
        init { installPersistence(load = { null }, save = {}) }
    }

    private fun payload(hide: Boolean, delay: Int, key: String = this.key) = buildJsonObject {
        put(key, buildJsonObject {
            put("t", "str")
            put("v", """{"hideScores":$hide,"scoreDelaySeconds":$delay,"futureOption":true}""")
        })
    }

    private fun sports(data: JsonObject, key: String = this.key) =
        parseObject(((data.getValue(key) as JsonObject).getValue("v") as JsonPrimitive).content)

    @Test
    fun syncImportsOtherSportsSettingsButNotDesktopHideScoresInEitherDirection() {
        for (local in listOf(false, true)) {
            val store = TestStore()
            store.editSportsSettings { SportsSettings(hideScores = local, scoreDelaySeconds = 10).toJson() }
            store.importFromSync(payload(!local, 45))

            val settings = SportsSettings.fromJson(store.sportsSettingsNow())
            assertEquals(if (isDesktop) local else !local, settings.hideScores)
            assertEquals(45, settings.scoreDelaySeconds)
            val exported = sports(store.exportForSync())
            assertEquals(JsonPrimitive(true), exported["futureOption"])
            assertEquals(if (isDesktop) null else JsonPrimitive(!local), exported["hideScores"])
        }
    }

    @Test
    fun desktopFirstSyncKeepsDefaultAndMissingSportsDoesNotResetLocalToggle() {
        val store = TestStore()
        store.importFromSync(payload(true, 45))
        assertEquals(!isDesktop, SportsSettings.fromJson(store.sportsSettingsNow()).hideScores)
        store.editSportsSettings { SportsSettings(hideScores = true).toJson() }
        store.importFromSync(JsonObject(emptyMap()))
        assertEquals(isDesktop, SportsSettings.fromJson(store.sportsSettingsNow()).hideScores)
    }

    @Test
    fun wholeDocumentWritesPreservePeerLeafAndSharingEntryRatherThanDesktopValue() {
        val field = SharingCatalog.byId.getValue(SportsHideScoresSync.FIELD_ID)
        val bridge = SharingTransfer.wire(field, 1, SharingScope.ALL_PROFILES)
        fun entry(hide: Boolean) = SharingTransfer.entry(field, 1, buildJsonObject { put("t", "json"); put("v", hide) })
        val local = JsonObject(payload(true, 45) + payload(true, 25, "sports_p2") + (bridge to entry(true)))
        val saved = JsonObject(payload(false, 10) + payload(false, 10, "sports_p2") + (bridge to entry(false)))
        val omitted = SportsHideScoresSync.wire(local)
        val upload = SportsHideScoresSync.wire(local, saved)
        assertEquals(if (isDesktop) null else JsonPrimitive(true), sports(omitted)["hideScores"])
        assertEquals(if (isDesktop) null else entry(true), omitted[bridge])
        assertEquals(JsonPrimitive(!isDesktop), sports(upload)["hideScores"])
        assertEquals(JsonPrimitive(45), sports(upload)["scoreDelaySeconds"])
        assertEquals(JsonPrimitive(!isDesktop), sports(upload, "sports_p2")["hideScores"])
        assertEquals(entry(!isDesktop), upload[bridge])
        assertEquals(!isDesktop, field.canCopy)
        assertEquals(!isDesktop, SharingRules(sync = mapOf(field.id to true)).canSync(field, 1))
        if (isDesktop) assertNull(SharingTransfer.incoming(bridge, saved.getValue(bridge)))
    }

    @Test
    fun manualFileBackupStillRestoresTheToggle() {
        val first = TestStore()
        first.editSportsSettings { SportsSettings(hideScores = true).toJson() }
        val second = TestStore()
        second.importFromBackup(first.exportForBackup())
        assertTrue(SportsSettings.fromJson(second.sportsSettingsNow()).hideScores)
        second.importFromBackup(TestStore().exportForBackup())
        assertFalse(SportsSettings.fromJson(second.sportsSettingsNow()).hideScores)
    }
}
