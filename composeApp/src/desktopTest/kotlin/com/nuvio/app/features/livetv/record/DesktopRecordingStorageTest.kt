package com.nuvio.app.features.livetv.record

import java.io.File
import java.nio.file.Files
import kotlin.test.*

class DesktopRecordingStorageTest {
    @Test fun ownsListsAndRemovesOnlyManagedDirectories() = withStorage { storage, base ->
        val root = storage.captureRoot("")
        val dir = File(root, "rec1")
        val info = File(dir, "info.json")
        val outside = File(base, "outside").apply { mkdir() }
        val marker = File(outside, "marker").apply { writeText("keep") }
        storage.writeText(info.path, "one")
        storage.replaceForTest(info, "one", "revised")
        assertFailsWith<IllegalStateException> { storage.replaceForTest(info, "one", "stale") }
        assertEquals("revised", storage.readText(info.path))
        assertEquals(7L, storage.fileSize(info.path))
        assertEquals(7L, storage.dirSize(dir.path))
        assertEquals(listOf(dir.path), storage.directories())
        assertTrue(storage.owns(dir.path, "rec1"))
        assertTrue(storage.sameRoot(dir.path, root.path))
        assertTrue(storage.free(dir.path) > 0)
        assertFalse(storage.owns(outside.path, outside.name))
        assertFailsWith<IllegalStateException> { storage.delete(outside.path) }
        runCatching { Files.createSymbolicLink(File(dir, "outside-link").toPath(), outside.toPath()) }
        storage.delete(dir.path)
        assertFalse(dir.exists())
        assertEquals("keep", marker.readText())
    }

    @Test fun movesVerifiedMediaAndKeepsSourceWhenCurrentChanges() = withStorage { storage, _ ->
        val root = storage.captureRoot("")
        val rec = LiveTvRecording(id = "rec1", channelKey = "one", channelName = "One", channelLogo = null, title = "Programme",
            startedAtMs = 1, stopAtMs = 2, dir = File(root, "rec1").path, status = RecordingStatus.DONE)
        storage.writeText("${rec.dir}/info.json", rec.toJson().toString())
        val recording = File(rec.dir, rec.fileName).apply { writeText("media") }
        var current = true
        assertFailsWith<IllegalStateException> {
            DesktopRecordingMove(storage).move(rec, "target", { current }, { _, _ -> current = false }, { error("Unexpected publish") })
        }
        assertTrue(recording.isFile)
        assertTrue(storage.target("target").listFiles().orEmpty().isEmpty())
        val progress = mutableListOf<Long>()
        val moved = DesktopRecordingMove(storage).move(rec, "target", { true }, { done, _ -> progress += done }, { true })
        assertTrue(moved.sourceRemoved)
        assertFalse(recording.exists())
        assertEquals("media", File(moved.destination, rec.fileName).readText())
        assertEquals(progress.last(), storage.dirSize(moved.destination))
    }

    private fun DesktopRecordingStorage.replaceForTest(file: File, expected: String, text: String) = writeText(file.path, text, expected)

    private fun withStorage(test: (DesktopRecordingStorage, File) -> Unit) {
        val base = Files.createTempDirectory("recording-files-").toFile()
        try {
            val storage = DesktopRecordingStorage { listOf(
                RecordingStorageChoice("", "", File(base, "default").path, base.usableSpace),
                RecordingStorageChoice("target", "Target", File(base, "target").path, base.usableSpace),
            ) }
            test(storage, base)
        } finally { base.deleteRecursively() }
    }
}
