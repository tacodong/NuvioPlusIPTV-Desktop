package com.nuvio.app.features.livetv.player

import com.nuvio.app.features.livetv.data.VideoPlaying
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

/** Owns the channel or archive lookup that is waiting to open a player in the UI scope. */
internal class PendingLiveTvLaunch(private val scope: CoroutineScope) {
    private var job: Job? = null

    fun cancel() {
        job?.cancel()
        job = null
    }

    fun start(prepare: suspend () -> Long?, onPrepared: (Result<Long?>) -> Unit) {
        cancel()
        VideoPlaying.protectLiveTune()
        // Store ownership before preparation can complete synchronously for an ordinary channel.
        val next = scope.launch(start = CoroutineStart.LAZY) {
            try {
                val result = try {
                    Result.success(prepare())
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    Result.failure(failure)
                }
                ensureActive()
                // Opening this player now is the handoff, so another cancellation at navigation
                // must not cancel the job that is delivering its own result.
                job = null
                onPrepared(result)
            } finally {
                if (job === coroutineContext[Job]) job = null
            }
        }
        job = next
        next.start()
    }
}

/**
 * A double-click on a channel is two clicks: the first opens the player, and the second one lands
 * while it is opening and would open the same channel again on top of it.
 */
internal class RepeatedLiveOpen(private val nowMs: () -> Long) {
    private var lastKey: String? = null
    private var openedAtMs = 0L

    fun opened(key: String) {
        lastKey = key
        openedAtMs = nowMs()
    }

    fun isRepeat(key: String, playerOnTop: Boolean): Boolean =
        playerOnTop && key == lastKey && nowMs() - openedAtMs in 0 until REPEAT_MS

    private companion object { const val REPEAT_MS = 1_000L }
}
