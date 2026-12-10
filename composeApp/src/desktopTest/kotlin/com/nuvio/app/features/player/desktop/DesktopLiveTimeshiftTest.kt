package com.nuvio.app.features.player.desktop

import com.nuvio.app.features.player.LiveTimeshiftState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DesktopLiveTimeshiftTest {
    @Test fun byteBudgetClampsRestoredSettingsAndCapsLongBuffers() {
        assertEquals(32L * 1024 * 1024, desktopTimeshiftBytes(Int.MIN_VALUE))
        assertEquals(160L * 1024 * 1024, desktopTimeshiftBytes(5))
        assertEquals(512L * 1024 * 1024, desktopTimeshiftBytes(Int.MAX_VALUE))
    }

    @Test fun rangeProvidesActualSeekBoundsAndLiveOffset() {
        val window = mapDesktopLiveWindow(
            """{"cache-end":123,"seekable-ranges":[{"start":60,"end":121}]}""", 110.0, 30,
        )!!
        assertEquals(60_000L, window.startMs)
        assertEquals(121_000L, window.endMs)
        assertEquals(13_000L, window.behindLiveMs)
        assertEquals(60_000L, window.seekTarget(0))
        assertEquals(120_750L, window.seekTarget(Long.MAX_VALUE))
        assertEquals(LiveTimeshiftState(false, true, true), window.state(paused = false))
    }

    @Test fun noRangesMalformedStateAndTimestampGapsAreNotSeekable() {
        assertNull(mapDesktopLiveWindow("""{"cache-end":150,"seekable-ranges":[]}""", 100.0, 10))
        assertNull(mapDesktopLiveWindow("not JSON", 100.0, 10))
        assertNull(mapDesktopLiveWindow(
            """{"seekable-ranges":[{"start":60,"end":90},{"start":110,"end":130}]}""", 100.0, 10,
        ))
    }

    @Test fun atLiveEdgeGoLiveOnlyWhilePaused() {
        val window = mapDesktopLiveWindow(
            """{"cache-end":101,"seekable-ranges":[{"start":60,"end":100}]}""", 100.0, 10,
        )!!
        assertEquals(LiveTimeshiftState(false, true, false), window.state(paused = false))
        assertEquals(LiveTimeshiftState(false, true, true), window.state(paused = true))
    }

    @Test fun normalHlsLeadIsNotBehindLiveWhilePlaying() {
        val window = hlsWindow(positionSeconds = 282.0)
        assertEquals(18_000L, window.behindLiveMs)
        assertFalse(window.state(paused = false, liveLeadMs = 18_000).canGoLive)
        assertTrue(window.state(paused = true, liveLeadMs = 18_000).canGoLive)
    }

    @Test fun rewoundHlsPlaybackOffersGoLiveAndPreservesLead() {
        val window = hlsWindow(positionSeconds = 222.0)
        assertEquals(60_000L, window.delayFromLiveMs(liveLeadMs = 18_000))
        assertTrue(window.state(paused = false, liveLeadMs = 18_000).canGoLive)
        assertEquals(281_000L, window.goLiveTarget(liveLeadMs = 18_000))
    }

    @Test fun liveLeadOnlyLearnsBeforeTheFirstPauseOrSeek() {
        val lead = DesktopLiveLead()
        lead.observe(24_000)
        lead.observe(18_000)
        lead.freeze()
        lead.observe(0)
        lead.observe(78_000)
        assertEquals(18_000L, lead.baselineMs)
    }

    private fun hlsWindow(positionSeconds: Double) = mapDesktopLiveWindow(
        """{"cache-end":300,"seekable-ranges":[{"start":180,"end":299}]}""", positionSeconds, 10,
    )!!

    @Test fun pauseOnlyDoesNotExposePrePauseHistory() {
        val window = mapDesktopLiveWindow(
            """{"seekable-ranges":[{"start":60,"end":120}]}""", 90.0, 10, floorMs = 90_000L,
        )!!
        assertEquals(90_000L, window.startMs)
        assertEquals(30_000L, window.behindLiveMs)
        assertEquals(LiveTimeshiftState(false, true, true), window.state(paused = true))
    }

    @Test fun timeLimitAndDisjointRangesNeverAdvertiseAnUncachedSeek() {
        val state = """{"cache-end":255,"seekable-ranges":[{"start":200,"end":250},{"start":0,"end":180}]}"""
        val oldRange = mapDesktopLiveWindow(state, 160.0, 1)!!
        assertEquals(180_000L, oldRange.endMs)
        assertTrue(oldRange.hasNewerRange)
        val window = mapDesktopLiveWindow(state, 220.0, 1)!!
        assertEquals(200_000L, window.startMs)
        val largeRange = mapDesktopLiveWindow("""{"seekable-ranges":[{"start":0,"end":250}]}""", 220.0, 1)!!
        assertEquals(190_000L, largeRange.startMs)
    }
}
