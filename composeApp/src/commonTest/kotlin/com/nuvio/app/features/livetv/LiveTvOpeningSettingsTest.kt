package com.nuvio.app.features.livetv

import com.nuvio.app.features.livetv.data.LiveTvPreferencesStore
import com.nuvio.app.features.livetv.data.PrefValue
import com.nuvio.app.features.livetv.model.LiveTvSettings
import com.nuvio.app.features.livetv.model.OpenGroup
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class LiveTvOpeningSettingsTest {
    private class TestStore(saved: Map<String, PrefValue> = emptyMap()) : LiveTvPreferencesStore() {
        init { installPersistence(load = { saved }, save = {}) }

        /** [settings] starts as the defaults and catches up on another thread, so wait for the saved values. */
        fun loadedSettings(): LiveTvSettings = runBlocking {
            withTimeout(5_000) { settings.first { it == currentSettings() } }
        }
    }

    @Test
    fun savesTheOpeningTabAndGroup() {
        val store = TestStore()
        store.updateSettings { it.copy(openLiveTvTab = "guide", openGroup = OpenGroup.FAVORITES) }
        val again = TestStore(store.rawData.value)
        val settings = again.loadedSettings()
        assertEquals("guide", settings.openLiveTvTab)
        assertEquals(OpenGroup.FAVORITES, settings.openGroup)
        assertFalse(store.rawData.value["remember_group"] == PrefValue.Bool(true), "Older versions must not go back to the last group")
    }

    @Test
    fun aTabNeverChosenIsNotSaved() {
        val store = TestStore()
        store.updateSettings { it.copy(groupIcons = !it.groupIcons) }
        assertFalse("open_live_tv_tab" in store.rawData.value)
    }

    @Test
    fun theOldSwitchDecidesTheGroupUntilOneIsChosen() {
        assertEquals(OpenGroup.LAST, TestStore(mapOf("remember_group" to PrefValue.Bool(true))).loadedSettings().openGroup)
        assertEquals(OpenGroup.DEFAULT, TestStore(mapOf("remember_group" to PrefValue.Bool(false))).loadedSettings().openGroup)
        assertEquals(OpenGroup.LAST, TestStore().loadedSettings().openGroup)
    }
}
