package com.nuvio.app.features.livetv.multiview

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.nuvio.app.features.livetv.model.LiveChannel
import com.nuvio.app.features.livetv.player.LivePlayRequest
import com.nuvio.app.features.livetv.player.LiveTvPlayback
import com.nuvio.app.features.livetv.ui.LiveTvViewState
import com.nuvio.app.features.player.DesktopGuidePreviewSurface
import com.nuvio.app.features.player.desktop.DesktopHostOs
import com.nuvio.app.features.player.desktop.NativePlayerController
import com.nuvio.app.features.profiles.ProfileRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Each pane on macOS and Windows is an independent native player whose video is placed over
 * the pane's rectangle. The Linux bridge doesn't support these viewports.
 */
// Windows panes are wired up (PR #14) but never show a first frame on real hardware, so Windows
// stays off until that is fixed.
actual val isMultiviewSupported: Boolean = DesktopHostOs.current == DesktopHostOs.MACOS

actual val multiviewVideoCoversUi: Boolean = isMultiviewSupported

@Composable
actual fun rememberMultiviewPlayer(
    mayPlayChannel: ((LiveChannel) -> Boolean)?,
    beforePrepare: (suspend (LiveChannel) -> Boolean)?,
): MultiviewPlayer {
    val guard = rememberUpdatedState(mayPlayChannel)
    val prepare = rememberUpdatedState(beforePrepare)
    val player = remember {
        val fallback = desktopMultiviewPermissionGuard()
        DesktopMultiviewPlayer(
            mayPlay = { channel -> guard.value?.invoke(channel) ?: fallback(channel) },
            beforePrepare = { channel -> prepare.value?.invoke(channel) ?: true },
        )
    }
    DisposableEffect(player) { onDispose { player.release() } }
    return player
}

@Composable
actual fun PlatformMultiviewSurface(player: MultiviewPlayer, modifier: Modifier) {
    val pane = player as? DesktopMultiviewPlayer ?: return
    val channel by pane.channel.collectAsState()
    val released by pane.released.collectAsState()
    val covered by MultiviewVideoCover.covered.collectAsState()
    val state by pane.state.collectAsState()
    // The pane's name sits along its bottom edge; native video would draw over it, so the
    // picture stops short of that strip.
    Box(modifier.background(Color.Black)) {
        val current = channel ?: return@Box
        if (released) return@Box
        key(current.key, pane.attempt) {
            var request by remember { mutableStateOf<LivePlayRequest?>(null) }
            LaunchedEffect(Unit) {
                if (!pane.mayPlay(current)) return@LaunchedEffect pane.stopQuietly()
                // Portal (Stalker) and DRM channels need the full player's handling.
                val resolved = runCatching { LiveTvPlayback.requestFor(current) }.getOrNull()
                if (resolved == null || resolved.mediaPolicy != null || current.drm != null) {
                    return@LaunchedEffect pane.fail()
                }
                if (!pane.beforePrepare(current) || !pane.mayPlay(current)) return@LaunchedEffect pane.stopQuietly()
                request = resolved
            }
            LaunchedEffect(Unit) {
                delay(NO_PICTURE_TIMEOUT_MS)
                if (!pane.state.value.hasRenderedVideoFrame) pane.fail()
            }
            request?.let { req ->
                // Measure the native viewport on a separate node inside the padded pane.
                // Measuring a Box that owns the padding can report the full pane bounds.
                Box(Modifier.fillMaxSize().padding(bottom = LABEL_STRIP)) {
                    DesktopGuidePreviewSurface(
                        sourceUrl = req.url,
                        sourceHeaders = req.headers,
                        modifier = Modifier.matchParentSize(),
                        onControllerReady = {},
                        onNativeControllerReady = pane::bind,
                        onSnapshot = pane::onSnapshot,
                        onError = { if (it != null) pane.fail() },
                        // Until there's a picture the pane shows its spinner; after an error, its message.
                        hidden = covered || !state.hasRenderedVideoFrame || state.error != null,
                    )
                }
            }
        }
    }
}

private val LABEL_STRIP = 44.dp
private const val NO_PICTURE_TIMEOUT_MS = 25_000L
private const val CANT_PLAY = "Couldn't play this channel"

/** Like Android's: native callbacks may outlive a profile switch, so check against the current list. */
private fun desktopMultiviewPermissionGuard(): (LiveChannel) -> Boolean {
    fun profileId() = ProfileRepository.state.value.activeProfile?.profileIndex ?: ProfileRepository.activeProfileId
    val creatingProfile = profileId()
    return { selected -> creatingProfile == profileId() && LiveTvViewState.list.value.visible.any { it == selected } }
}

internal class DesktopMultiviewPlayer(
    val mayPlay: (LiveChannel) -> Boolean,
    val beforePrepare: suspend (LiveChannel) -> Boolean,
) : MultiviewPlayer {
    private val mutableState = MutableStateFlow(MultiviewTileState())
    override val state: StateFlow<MultiviewTileState> = mutableState.asStateFlow()

    private val mutableChannel = MutableStateFlow<LiveChannel?>(null)
    val channel: StateFlow<LiveChannel?> = mutableChannel.asStateFlow()

    private val mutableReleased = MutableStateFlow(false)
    val released: StateFlow<Boolean> = mutableReleased.asStateFlow()

    /** Bumped to restart the same channel. */
    var attempt = 0
        private set

    private var controller: NativePlayerController? = null
    private var muted = true
    private var paused = false
    private val closed = CompletableDeferred<Unit>()

    override fun play(channel: LiveChannel) {
        if (mutableReleased.value) return
        if (mutableChannel.value?.key == channel.key) attempt++
        controller = null
        mutableChannel.value = channel
        mutableState.value = MultiviewTileState(isLoading = true)
    }

    override fun setMuted(muted: Boolean) {
        this.muted = muted
        controller?.setPaneMuted(muted)
    }

    override fun setPaused(paused: Boolean) {
        this.paused = paused
        controller?.let { if (paused) it.pause() else it.play() }
    }

    fun bind(native: NativePlayerController) {
        if (controller === native) return
        controller = native
        native.setPaneMuted(muted)
        if (paused) native.pause()
    }

    fun onSnapshot(snapshot: com.nuvio.app.features.player.PlayerPlaybackSnapshot) {
        if (mutableReleased.value) return
        val picture = snapshot.videoWidth > 0 && snapshot.videoHeight > 0
        mutableState.update { current ->
            if (current.error != null) current else current.copy(
                isLoading = !picture,
                isPlaying = picture && if (DesktopHostOs.current == DesktopHostOs.WINDOWS) {
                    snapshot.isPlaying
                } else {
                    !snapshot.isLoading
                },
                hasRenderedVideoFrame = current.hasRenderedVideoFrame || picture,
                videoWidth = snapshot.videoWidth,
                videoHeight = snapshot.videoHeight,
            )
        }
    }

    fun fail() {
        if (mutableReleased.value) return
        mutableState.value = MultiviewTileState(error = CANT_PLAY, failed = true)
        closeStream()
    }

    fun stopQuietly() {
        mutableState.value = MultiviewTileState()
        closeStream()
    }

    private fun closeStream() {
        val active = controller ?: return
        controller = null
        active.releaseBeforeNavigation(onReleased = {})
    }

    override fun release() {
        if (mutableReleased.value) return
        mutableReleased.value = true
        mutableState.value = MultiviewTileState()
        val active = controller
        controller = null
        if (active == null) closed.complete(Unit)
        else active.releaseBeforeNavigation(onReleased = { closed.complete(Unit) }, onReleaseFailed = { closed.complete(Unit) })
    }

    override suspend fun releaseAndJoin() {
        release()
        closed.await()
    }
}
