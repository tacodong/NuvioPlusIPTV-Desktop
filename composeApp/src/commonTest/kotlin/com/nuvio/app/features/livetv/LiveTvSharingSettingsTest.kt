package com.nuvio.app.features.livetv

import com.nuvio.app.features.livetv.data.LiveTvBackup
import com.nuvio.app.features.livetv.data.LiveTvKeys
import com.nuvio.app.features.livetv.data.LiveTvPreferencesStore
import com.nuvio.app.features.livetv.data.PrefValue
import com.nuvio.app.features.livetv.data.exportForBackup
import com.nuvio.app.features.livetv.data.exportForSync
import com.nuvio.app.features.livetv.data.importFromSync
import com.nuvio.app.features.livetv.model.LiveTvSettings
import com.nuvio.app.features.livetv.sports.SportsSettings
import com.nuvio.app.features.livetv.sports.editSportsSettingsJson
import com.nuvio.app.features.sharing.SharingCatalog
import com.nuvio.app.features.sharing.SharingField
import com.nuvio.app.features.sharing.SharingPolicy
import com.nuvio.app.features.sharing.SharingScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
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

    private fun sportsField(leaf: String): SharingField = SharingCatalog.byId.getValue("live/${LiveTvKeys.sports}#$leaf")

    private fun editSports(change: (SportsSettings) -> SportsSettings) = store.editSportsSettings { editSportsSettingsJson(it, change) }

    /** Waits until [flow] gives [value]: a missed update would time out here. */
    private fun <T> assertFlow(value: T, flow: Flow<T>) = runBlocking { withTimeout(5_000) { flow.first { it == value } } }

    /** Both ways of reading the Sports settings must agree on [value] for [profile]. */
    private fun <T> assertSports(profile: Int, value: T, read: (SportsSettings) -> T) {
        store.onProfileChanged(profile)
        assertEquals(value, read(SportsSettings.fromJson(store.sportsSettingsNow())), "sportsSettingsNow() on profile $profile")
        assertEquals(value, read(SportsSettings.fromJson(runBlocking { store.sportsSettingsJson.first() })), "sportsSettingsJson on profile $profile")
    }

    @Test fun aSeparateProfileUsesItsOwnSportsOptions() {
        editSports { it.copy(cornerCard = true, region = "GB") }
        choose(sportsField("cornerCard"), 2, SharingScope.THIS_PROFILE)
        store.onProfileChanged(2)
        editSports { it.copy(cornerCard = false) }

        assertSports(2, false) { it.cornerCard }
        assertSports(1, true) { it.cornerCard }
        assertSports(3, true) { it.cornerCard }

        // An option profile 2 still shares changes for everyone, and leaves its own option alone.
        store.onProfileChanged(2)
        editSports { it.copy(region = "CA") }
        for (profile in 1..3) assertSports(profile, "CA") { it.region }
        assertSports(1, true) { it.cornerCard }
        assertSports(2, false) { it.cornerCard }

        // And a change on profile 1 never reaches the separate option.
        store.onProfileChanged(1)
        editSports { it.copy(cornerCard = false) }
        editSports { it.copy(cornerCard = true) }
        assertSports(2, false) { it.cornerCard }
    }

    @Test fun sportsOptionsSetForAllProfilesReachEveryProfile() {
        choose(sportsField("cornerCard"), 1, SharingScope.ALL_PROFILES)
        store.onProfileChanged(2)
        editSports { it.copy(cornerCard = false) }
        assertSports(1, false) { it.cornerCard }
        assertSports(2, false) { it.cornerCard }
    }

    @Test fun aProfilesOwnSportsOptionNeverReplacesTheSharedOneInSyncOrBackups() {
        editSports { it.copy(cornerCard = true) }
        choose(sportsField("cornerCard"), 2, SharingScope.THIS_PROFILE)
        store.onProfileChanged(2)
        editSports { it.copy(cornerCard = false) }

        val sync = store.exportForSync()
        val backup = store.exportForBackup()
        for (data in listOf(sync, backup)) {
            assertEquals(true, SportsSettings.fromJson(LiveTvBackup.valueOf(data, LiveTvKeys.sports)).cornerCard)
            assertEquals(false, SportsSettings.fromJson(LiveTvBackup.valueOf(data, LiveTvKeys.sports + "_p2")).cornerCard)
        }
        // Restoring while the separate profile is open keeps both values where they were.
        store.importFromSync(sync)
        assertSports(2, false) { it.cornerCard }
        assertSports(1, true) { it.cornerCard }
        assertEquals(sync, store.exportForSync())
        assertEquals(backup, store.exportForBackup())
    }

    @Test fun readersFollowASharingChoiceWithoutAnotherEdit() {
        // Slots already saved, so only the sharing choice changes below.
        store.edit {
            it[LiveTvKeys.sports + "_p1"] = PrefValue.Str("""{"cornerCard":false}""")
            it[LiveTvKeys.sportsInSidebar + "_all"] = PrefValue.Bool(false)
            it[LiveTvKeys.favorites + "_all"] = PrefValue.Str("""["shared"]""")
        }
        val before = store.rawData.value
        runBlocking {
            suspend fun <T> follows(flow: Flow<T>, field: SharingField, scope: SharingScope, wanted: (T) -> Boolean) = withTimeout(5_000) {
                val seen = Channel<T>(Channel.UNLIMITED)
                val job = launch(Dispatchers.Default) { flow.collect { seen.send(it) } }
                assertFalse(wanted(seen.receive()))
                SharingPolicy.saveNow(SharingPolicy.current.withScope(field, 1, scope))
                while (!wanted(seen.receive())) Unit
                job.cancelAndJoin()
            }
            follows(store.sportsSettingsJson, sportsField("cornerCard"), SharingScope.THIS_PROFILE) { SportsSettings.fromJson(it).cornerCard == false }
            follows(store.sportsShowInSidebar, field(LiveTvKeys.sportsInSidebar), SharingScope.ALL_PROFILES) { it == false }
            follows(store.userState, field(LiveTvKeys.favorites), SharingScope.ALL_PROFILES) { it.favorites == listOf("shared") }
        }
        assertEquals(before, store.rawData.value)
    }

    @Test fun otherSettingsReadByThemselvesAreSeparateToo() {
        store.setReminderLeadMinutes(5)
        store.setPictureShape("channel", "FILL")
        store.editCalendarChannelPicks { "shared picks" }
        store.editTitleMatchFixes { "shared fixes" }
        listOf(LiveTvKeys.reminderLead, LiveTvKeys.pictureShapes, LiveTvKeys.calendarChannelPicks, LiveTvKeys.titleMatchFixes)
            .forEach { choose(field(it), 2, SharingScope.THIS_PROFILE) }
        store.onProfileChanged(2)
        store.setReminderLeadMinutes(30)
        store.setPictureShape("channel", "ZOOM")
        store.editCalendarChannelPicks { "own picks" }
        store.editTitleMatchFixes { "own fixes" }

        fun assertReads(lead: Int, shape: String, picks: String, fixes: String) {
            assertFlow(lead, store.reminderLeadMinutes)
            assertEquals(mapOf("channel" to shape), runBlocking { store.pictureShapes.first() })
            assertEquals(picks, runBlocking { store.calendarChannelPicks.first() })
            assertEquals(fixes, runBlocking { store.titleMatchFixes.first() })
            assertEquals(fixes, store.titleMatchFixesNow())
        }
        assertReads(30, "ZOOM", "own picks", "own fixes")
        store.onProfileChanged(1)
        assertReads(5, "FILL", "shared picks", "shared fixes")
    }

    @Test fun nothingIsRewrittenWhenNoChoiceIsMade() {
        store.onProfileChanged(2)
        store.updateSettings { it.copy(showChannelNumbers = !it.showChannelNumbers) }
        assertTrue(store.rawData.value.keys.none { it.endsWith("_all") })
        assertTrue(LiveTvKeys.showNumbers + "_p2" !in store.rawData.value)
        assertTrue(store.rawData.value[LiveTvKeys.showNumbers] is PrefValue.Bool)
    }
}
