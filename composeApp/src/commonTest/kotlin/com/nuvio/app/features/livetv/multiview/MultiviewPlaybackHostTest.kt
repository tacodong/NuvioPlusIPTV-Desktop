package com.nuvio.app.features.livetv.multiview

import androidx.lifecycle.Lifecycle
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MultiviewPlaybackHostTest {
    @Test
    fun aDesktopWindowKeepsPlayingBehindAnotherWindowUntilItIsMinimized() {
        assertTrue(multiviewMayPlay(Lifecycle.State.RESUMED, desktopWindow = true))
        assertTrue(multiviewMayPlay(Lifecycle.State.STARTED, desktopWindow = true))
        assertFalse(multiviewMayPlay(Lifecycle.State.CREATED, desktopWindow = true))
    }

    @Test
    fun aPhonePlaysOnlyInFront() {
        assertTrue(multiviewMayPlay(Lifecycle.State.RESUMED, desktopWindow = false))
        assertFalse(multiviewMayPlay(Lifecycle.State.STARTED, desktopWindow = false))
    }
}
