package com.nuvio.app.features.player

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DesktopTrackPreferenceMoveTest {
    private fun choice(audio: String) = PersistedPlayerTrackPreference(audioLanguage = audio, addonSubtitleItemId = "item")

    /** A channel renamed by its provider keeps the sound and captions picked on it. */
    @Test fun renamedChannelsKeepTheirChoicesAndNeverReplaceOnesAlreadyMade() {
        val storage = PlayerTrackPreferenceStorage
        storage.save("move_a|old", choice("fr"))
        storage.saveSubtitleDelayMs("move_a|old", 250)
        storage.save("move_b", choice("de"))
        storage.save("move_b_new", choice("es"))
        storage.save("move_other", choice("it"))

        storage.moveIds { mapOf("move_a|old" to "move_a|new", "move_b" to "move_b_new")[it] }

        assertNull(storage.load("move_a|old"))
        assertEquals("fr", storage.load("move_a|new")?.audioLanguage)
        assertEquals("item", storage.load("move_a|new")?.addonSubtitleItemId)
        assertEquals(250, storage.loadSubtitleDelayMs("move_a|new"))
        assertNull(storage.load("move_b"))
        assertEquals("es", storage.load("move_b_new")?.audioLanguage)
        assertEquals("it", storage.load("move_other")?.audioLanguage)
    }
}
