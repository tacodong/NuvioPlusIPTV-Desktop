package com.nuvio.app.features.player.desktop

import com.nuvio.app.features.autosync.AutoSyncMpvEngineController
import com.nuvio.app.features.player.PlayerEngineController

/** The desktop player behind [this], also when subtitle sync is layered on top of it. */
internal tailrec fun PlayerEngineController?.nativePlayerController(): NativePlayerController? = when (this) {
    is NativePlayerController -> this
    is AutoSyncMpvEngineController -> base.nativePlayerController()
    else -> null
}
