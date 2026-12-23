package com.nuvio.app.features.livetv

import com.nuvio.app.features.livetv.data.LiveTvPreferencesStore
import com.nuvio.app.features.livetv.data.PrefValue
import com.nuvio.app.features.livetv.model.OpenGroup
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LiveTvOpeningSettingsTest {
    private class TestStore(saved: Map<String, PrefValue> = emptyMap()) : LiveTvPreferencesStore() {
        init { installPersistence(load = { saved }, save = {}) }
    }

    @Test
    fun savesTheOpeningTabAndGroup() {
        val store = TestStore()
        store.updateSettings { it.copy(openLiveTvTab = "guide", openGroup = OpenGroup.FAVORITES) }
        val again = TestStore(store.rawData.value)
        assertEquals("guide", again.settings.value.openLiveTvTab)
        assertEquals(OpenGroup.FAVORITES, again.settings.value.openGroup)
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
        assertEquals(OpenGroup.LAST, TestStore(mapOf("remember_group" to PrefValue.Bool(true))).settings.value.openGroup)
        assertEquals(OpenGroup.DEFAULT, TestStore(mapOf("remember_group" to PrefValue.Bool(false))).settings.value.openGroup)
        assertTrue(TestStore().settings.value.openGroup == OpenGroup.LAST)
    }
}
