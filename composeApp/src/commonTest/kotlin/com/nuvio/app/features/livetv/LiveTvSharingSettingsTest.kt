package com.nuvio.app.features.livetv

import com.nuvio.app.features.livetv.data.LiveTvKeys
import com.nuvio.app.features.livetv.data.LiveTvPreferencesStore
import com.nuvio.app.features.livetv.data.PrefValue
import com.nuvio.app.features.livetv.data.exportForBackup
import com.nuvio.app.features.livetv.data.exportForSync
import com.nuvio.app.features.livetv.model.LiveTvSettings
import com.nuvio.app.features.sharing.SharingCatalog
import com.nuvio.app.features.sharing.SharingField
import com.nuvio.app.features.sharing.SharingPolicy
import com.nuvio.app.features.sharing.SharingScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** A Live TV setting shared by all profiles, or kept by one, reads the same everywhere. */
class LiveTvSharingSettingsTest {
    private val store = LiveTvPreferencesStore().apply { installPersistence({ null }, {}) }

    @BeforeTest fun setUp() = SharingPolicy.install(null) { true }
    @AfterTest fun tearDown() = SharingPolicy.install(null) { true }

    private fun field(key: String): SharingField = SharingCatalog.byId.getValue("live/$key")

    /** The same steps as the settings page: copy what the profile sees into the new place, then switch. */
    private fun choose(field: SharingField, profile: Int, scope: SharingScope) {
        store.sharingWrite(profile, listOf(field), store.sharingRead(profile, listOf(field)), shared = scope == SharingScope.ALL_PROFILES)
        SharingPolicy.saveNow(SharingPolicy.current.withScope(field, profile, scope))
    }

    /** Both ways of reading settings must agree on [value] for [profile]. */
    private fun <T> assertSeen(profile: Int, value: T, read: (LiveTvSettings) -> T) {
        store.onProfileChanged(profile)
        assertEquals(value, read(store.currentSettings()), "currentSettings() on profile $profile")
        runBlocking { withTimeout(5_000) { store.settings.first { it == store.currentSettings() } } }
    }

    @Test fun aSeparateProfileReadsItsOwnValue() {
        val numbers = field(LiveTvKeys.showNumbers)
        val shared = store.currentSettings().showChannelNumbers
        choose(numbers, 1, SharingScope.ALL_PROFILES)
        store.onProfileChanged(2)
        choose(numbers, 2, SharingScope.THIS_PROFILE)
        store.updateSettings { it.copy(showChannelNumbers = !shared) }

        assertSeen(2, !shared) { it.showChannelNumbers }
        assertSeen(1, shared) { it.showChannelNumbers }

        // A shared change reaches the profiles that share it, never the separate one.
        store.updateSettings { it.copy(showChannelNumbers = !shared) }
        store.onProfileChanged(2)
        store.updateSettings { it.copy(showChannelNumbers = shared) }
        assertSeen(1, !shared) { it.showChannelNumbers }
        assertSeen(3, !shared) { it.showChannelNumbers }
        assertSeen(2, shared) { it.showChannelNumbers }
    }

    @Test fun savingOneSettingLeavesTheOtherProfilesValueAlone() {
        val numbers = field(LiveTvKeys.showNumbers)
        val shared = store.currentSettings().showChannelNumbers
        store.onProfileChanged(2)
        choose(numbers, 2, SharingScope.THIS_PROFILE)
        store.updateSettings { it.copy(showChannelNumbers = !shared) }
        store.updateSettings { it.copy(compactRows = !it.compactRows) }
        assertSeen(2, !shared) { it.showChannelNumbers }
        assertSeen(1, shared) { it.showChannelNumbers }
    }

    @Test fun backupsKeepTheSharedValueWhileASeparateProfileIsOpen() {
        choose(field(LiveTvKeys.onDemandArtworkSource), 2, SharingScope.THIS_PROFILE)
        choose(field(LiveTvKeys.recordingOptimization), 2, SharingScope.THIS_PROFILE)
        store.updateSettings { it.copy(onDemandArtworkSource = "PROVIDER") }
        store.onProfileChanged(2)
        store.updateSettings { it.copy(onDemandArtworkSource = "ADDONS", recordingOptimization = "HEVC") }
        assertSeen(2, "ADDONS") { it.onDemandArtworkSource }
        assertSeen(2, "HEVC") { it.recordingOptimization }

        val fromSecond = store.exportForBackup()
        val syncFromSecond = store.exportForSync()
        assertEquals(JsonPrimitive("PROVIDER"), fromSecond.getValue(LiveTvKeys.onDemandArtworkSource).jsonObject["v"])
        store.onProfileChanged(1)
        assertEquals(store.exportForBackup(), fromSecond)
        assertEquals(store.exportForSync(), syncFromSecond)
    }

    @Test fun menuChoicesFollowTheirSharing() {
        val menu = field(LiveTvKeys.showInSidebar)
        choose(menu, 1, SharingScope.ALL_PROFILES)
        store.updateSettings { it.copy(showInSidebar = false) }
        assertSeen(1, false) { it.showInSidebar }
        assertSeen(2, false) { it.showInSidebar }
        store.updateSettings { it.copy(showInSidebar = true) }
        assertSeen(2, true) { it.showInSidebar }
        assertSeen(1, true) { it.showInSidebar }

        choose(menu, 1, SharingScope.THIS_PROFILE)
        store.updateSettings { it.copy(showInSidebar = false) }
        assertSeen(1, false) { it.showInSidebar }
        assertSeen(2, true) { it.showInSidebar }
    }

    @Test fun sportsInTheMenuFollowsItsSharing() {
        choose(field(LiveTvKeys.sportsInSidebar), 1, SharingScope.ALL_PROFILES)
        store.setSportsShowInSidebar(false)
        assertFalse(store.sportsShowInSidebarNow())
        store.onProfileChanged(2)
        assertFalse(store.sportsShowInSidebarNow())
        store.setSportsShowInSidebar(true)
        assertTrue(store.sportsShowInSidebarNow())
        store.onProfileChanged(1)
        assertTrue(store.sportsShowInSidebarNow())
    }

    @Test fun nothingIsRewrittenWhenNoChoiceIsMade() {
        store.onProfileChanged(2)
        store.updateSettings { it.copy(showChannelNumbers = !it.showChannelNumbers) }
        assertTrue(store.rawData.value.keys.none { it.endsWith("_all") })
        assertTrue(LiveTvKeys.showNumbers + "_p2" !in store.rawData.value)
        assertTrue(store.rawData.value[LiveTvKeys.showNumbers] is PrefValue.Bool)
    }
}
