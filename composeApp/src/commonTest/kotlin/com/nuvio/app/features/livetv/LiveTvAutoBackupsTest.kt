package com.nuvio.app.features.livetv

import com.nuvio.app.features.livetv.data.LiveTvAutoBackups
import kotlin.test.Test
import kotlin.test.assertEquals

class LiveTvAutoBackupsTest {
    @Test
    fun backupFilesAreSortedByNumericTimestampAndUnrelatedFilesAreIgnored() {
        val files = listOf("auto_11.json", "auto_8.json", "99.json", "auto_200.json", "auto_300", "auto_bad.json")
        val backups = LiveTvAutoBackups.newestFirst(files)
        assertEquals(listOf("auto_200.json", "auto_11.json", "auto_8.json"), backups.map { it.name })
        assertEquals(listOf(200L, 11L, 8L), backups.map { it.savedAtMs })
    }
}
