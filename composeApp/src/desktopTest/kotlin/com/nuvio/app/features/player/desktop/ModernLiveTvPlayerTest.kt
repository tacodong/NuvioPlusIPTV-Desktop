package com.nuvio.app.features.player.desktop

import com.nuvio.app.features.livetv.model.EpgProgram
import com.nuvio.app.features.livetv.model.LiveChannel
import com.nuvio.app.features.livetv.model.LiveTvSettings
import com.nuvio.app.features.livetv.model.LiveUserState
import com.nuvio.app.features.player.modernLiveProgress
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ModernLiveTvPlayerTest {
    @Test fun commandParsingAcceptsOnlyKnownBoundedIntegers() {
        assertEquals(ModernLiveTvCommand(ModernLiveTvVerb.Tune, 452), parseModernLiveTvCommand("liveTv:tune", 452.0))
        assertEquals(ModernLiveTvCommand(ModernLiveTvVerb.Record, 0), parseModernLiveTvCommand("liveTv:record", 0.0))
        for (value in listOf(-1.0, 4.5, Double.NaN, Double.POSITIVE_INFINITY, Int.MAX_VALUE.toDouble() + 1)) {
            assertNull(parseModernLiveTvCommand("liveTv:tune", value))
        }
        assertNull(parseModernLiveTvCommand("liveTv:record", 1.0))
        assertNull(parseModernLiveTvCommand("liveTv:invalid", 0.0))
    }

    @Test fun pagesAreBoundedAndComplete() {
        val items = (1..1025).toList()
        assertEquals(items, (0..items.lastIndex / LIVE_TV_PAGE_SIZE).flatMap(items::modernLiveTvPage))
        assertEquals(LIVE_TV_PAGE_SIZE, items.modernLiveTvPage(0).size)
        assertTrue(items.modernLiveTvPage(Int.MAX_VALUE).isEmpty())
        assertTrue(items.modernLiveTvPage(-1).isEmpty())
        assertEquals((45..68).toList(), items.modernLiveTvWindow(44))
        assertTrue(items.modernLiveTvWindow(Int.MAX_VALUE).isEmpty())
    }

    @Test fun lockedChannelsAreNotAdmittedToTheWireOrTune() {
        val c = LiveChannel("demo", "fixture", "Fixture", "Harbour Broadcast", null, null, null,
            "fixture:harbour", "Harbour", 42, "https://example.invalid/video")
        val user = LiveUserState(lockedGroups = setOf(c.groupId))
        val settings = LiveTvSettings(parentalPin = "1234", lockAdultContent = true)
        assertNull(safeModernLiveTvChannel(c, user, settings, emptySet()))
        assertEquals(c, safeModernLiveTvChannel(c, user, settings, setOf(c.groupId)))
        assertNull(safeModernLiveTvChannel(c.copy(name = "Adult"), LiveUserState(), settings, emptySet()))
    }

    @Test fun programmeProgressIsClampedAndMissingListingHasNoProgress() {
        val program = EpgProgram(1000, 3000, "Harbour Report")
        assertEquals(0.5f, modernLiveProgress(program, 2000))
        assertEquals(0f, modernLiveProgress(program, 0))
        assertEquals(1f, modernLiveProgress(program, 4000))
        assertEquals(0f, modernLiveProgress(null, 2000))
    }
    @Test fun textCommandsAreBoundedAndValidated() {
        assertEquals("Étoile", parseModernLiveTvCommand("liveTv:rename:c389746f696c65", 52.0)?.text)
        assertEquals("", parseModernLiveTvCommand("liveTv:number:", 52.0)?.text)
        assertNull(parseModernLiveTvCommand("liveTv:number:30", 52.0))
        assertNull(parseModernLiveTvCommand("liveTv:rename:c3", 52.0))
        assertNull(parseModernLiveTvCommand("liveTv:rename:610a62", 52.0))
        assertNull(parseModernLiveTvCommand("liveTv:rename:" + "61".repeat(129), 52.0))
        assertNull(parseModernLiveTvCommand("liveTv:favorite:61", 0.0))
    }

    @Test fun channelOptionsRequireCurrentProfileVisibleChannelAndUnlock() {
        val c = LiveChannel("demo", "fixture", "Fixture", "Harbour", null, null, null,
            "fixture:harbour", "Harbour", 42, "https://example.invalid/video")
        val user = LiveUserState(lockedGroups = setOf(c.groupId))
        val settings = LiveTvSettings(parentalPin = "1234")
        fun edit(owner: Long = 7, present: Boolean = true, unlocked: Set<String> = setOf(c.groupId)) =
            mayEditModernLiveTvChannel(c, 7, owner, present, user, settings, unlocked)
        assertTrue(edit())
        assertFalse(edit(owner = 8))
        assertFalse(edit(present = false))
        assertFalse(edit(unlocked = emptySet()))
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test fun timerCanBeCancelledAfterAChannelChangeAndCannotPauseAnotherProfile() = runTest {
        var owner = 7L
        var channel = "Harbour"
        val paused = mutableListOf<String>()
        val timer = ModernLiveTvSleepTimer(this, owner, { owner }) { paused += channel }
        timer.set(100)
        channel = "Regional"
        assertTrue(timer.isOn)
        timer.set(0)
        assertFalse(timer.isOn)
        advanceUntilIdle()
        assertTrue(paused.isEmpty())
        timer.set(100)
        owner++
        advanceUntilIdle()
        assertTrue(paused.isEmpty())
        assertFalse(timer.isOn)
        val next = ModernLiveTvSleepTimer(this, owner, { owner }) { paused += channel }
        next.set(100)
        channel = "Coastal"
        advanceUntilIdle()
        assertEquals(listOf("Coastal"), paused)
    }
}
