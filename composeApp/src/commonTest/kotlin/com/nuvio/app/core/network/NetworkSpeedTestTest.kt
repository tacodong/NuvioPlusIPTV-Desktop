package com.nuvio.app.core.network

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

class NetworkSpeedTestTest {
    @Test fun decimalMegabitsPerSecond() {
        assertEquals(80.0, speedTestMbps(10_000_000, 1.seconds))
        assertEquals(12.0, speedTestMbps(750_000, 500.milliseconds))
    }

    @Test fun noBytesOrElapsedTimeYieldsZero() {
        assertEquals(0.0, speedTestMbps(0, 1.seconds))
        assertEquals(0.0, speedTestMbps(750_000, Duration.ZERO))
    }
}
