package com.nuvio.app.features.livetv.multiview

import androidx.lifecycle.Lifecycle
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * True where pane video is a native view drawn above the app's own controls (macOS desktop):
 * the screen keeps its corner buttons clear of the panes, and panes hide while a menu is open.
 */
expect val multiviewVideoCoversUi: Boolean

/** Something is open over the panes (the channel picker): native pane video hides meanwhile. */
internal object MultiviewVideoCover {
    val covered = MutableStateFlow(false)
}

/**
 * Phones play only in front. A desktop window drops to STARTED when another window or its own channel
 * picker is active, and keeps playing; minimizing it drops it to CREATED, which stops playback.
 */
internal fun multiviewMayPlay(host: Lifecycle.State, desktopWindow: Boolean): Boolean =
    host.isAtLeast(if (desktopWindow) Lifecycle.State.STARTED else Lifecycle.State.RESUMED)
