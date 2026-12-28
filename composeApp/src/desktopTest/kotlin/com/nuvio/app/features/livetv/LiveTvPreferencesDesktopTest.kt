package com.nuvio.app.features.livetv

import com.nuvio.app.features.livetv.data.LiveTvFiles
import com.nuvio.app.features.livetv.data.LiveTvPreferencesStore
import com.nuvio.app.features.livetv.data.PrefValue
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

class LiveTvPreferencesDesktopTest {
    private lateinit var root: Path

    @BeforeTest
    fun setUp() {
        root = Files.createTempDirectory("livetv-preferences-test")
        LiveTvFiles.directoryForTests = root
    }

    @AfterTest
    fun tearDown() {
        LiveTvFiles.directoryForTests = null
        root.toFile().deleteRecursively()
    }

    /** A new store reads the files again, as the app does after a restart. */
    private fun open() = LiveTvPreferencesStore().also(LiveTvPreferencesDesktop::install)

    @Test
    fun lastChangeIsStillThereAfterRestart() {
        val store = open()
        store.toggleFavorite("playlist:channel")

        assertEquals(store.rawData.value, open().rawData.value)
    }

    @Test
    fun lastDeviceChangeIsStillThereAfterRestart() {
        open().editDevice { it["test_device_value"] = PrefValue.Bool(true) }

        assertEquals(PrefValue.Bool(true), open().rawDevice.value["test_device_value"])
    }
}
