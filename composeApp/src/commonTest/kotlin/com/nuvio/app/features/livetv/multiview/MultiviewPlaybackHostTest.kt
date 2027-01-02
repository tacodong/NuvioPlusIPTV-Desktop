package com.nuvio.app.features.livetv.multiview

import androidx.lifecycle.Lifecycle
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MultiviewPlaybackHostTest {
    @Test
    fun aDesktopWindowKeepsPlayingBehindAnotherWindow() {
        assertTrue(multiviewMayPlay(Lifecycle.State.RESUMED, desktopWindow = true, minimized = false))
        assertTrue(multiviewMayPlay(Lifecycle.State.STARTED, desktopWindow = true, minimized = false))
    }

    @Test
    fun aDesktopWindowStopsWhenMinimizedOrClosed() {
        // Compose reports a minimized window as STARTED, the same as an unfocused one.
        assertFalse(multiviewMayPlay(Lifecycle.State.STARTED, desktopWindow = true, minimized = true))
        assertFalse(multiviewMayPlay(Lifecycle.State.CREATED, desktopWindow = true, minimized = false))
    }

    @Test
    fun aPhonePlaysOnlyInFront() {
        assertTrue(multiviewMayPlay(Lifecycle.State.RESUMED, desktopWindow = false, minimized = false))
        assertFalse(multiviewMayPlay(Lifecycle.State.STARTED, desktopWindow = false, minimized = false))
    }
}
