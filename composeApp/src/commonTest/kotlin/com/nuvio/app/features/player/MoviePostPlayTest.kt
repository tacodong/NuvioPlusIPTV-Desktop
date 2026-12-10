package com.nuvio.app.features.player

import com.nuvio.app.features.player.skip.NextEpisodeThresholdMode
import com.nuvio.app.features.player.skip.SkipInterval
import kotlin.test.Test
import kotlin.test.assertEquals

class MoviePostPlayTest {
    private fun trigger(vararg intervals: SkipInterval) =
        moviePostPlayPosition(100_000, intervals.toList(), NextEpisodeThresholdMode.PERCENTAGE, 99f, 2f)

    @Test fun defaultsToNinetySixPercentWhenNoEndCreditsAreKnown() {
        assertEquals(96_000L, trigger(SkipInterval(0.0, 10.0, "outro", "test")))
    }

    @Test fun triggersAtCreditsButDoesNotInterruptAKnownPostCreditsScene() {
        val credits = SkipInterval(75.0, 100.0, "movie-credits", "test")
        assertEquals(75_000L, trigger(credits))
        assertEquals(99_000L, trigger(credits, SkipInterval(95.0, 99.0, "post-credits", "test")))
    }
}
