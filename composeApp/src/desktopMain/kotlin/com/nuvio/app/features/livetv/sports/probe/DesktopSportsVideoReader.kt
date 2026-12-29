package com.nuvio.app.features.livetv.sports.probe

import com.nuvio.app.features.player.desktop.DesktopMediaRelay
import com.nuvio.app.features.player.desktop.LibMpv
import com.sun.jna.Native
import com.sun.jna.Pointer
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlin.math.roundToLong

private const val MAX_FRAMES = 24
private const val EVENT_NONE = 0
private const val EVENT_SHUTDOWN = 1
private const val EVENT_LOG_MESSAGE = 2
private const val EVENT_END_FILE = 7

internal suspend fun readDesktopVideo(
    library: LibMpv,
    relay: DesktopMediaRelay,
    inspection: DesktopProbeInspection,
    current: () -> Boolean,
    onVerified: (SportsProbeResult) -> Unit,
): SportsProbeResult {
    var handle: Pointer? = null
    val samples = DesktopVideoSamples()
    try {
        val ctx = library.mpv_create() ?: return sportsProbeResult(SportsProbeStatus.DEFERRED, "Playback not ready")
        handle = ctx
        val options = mapOf(
            "config" to "no", "terminal" to "no", "idle" to "once", "load-scripts" to "no", "ytdl" to "no",
            "ao" to "null", "aid" to "no", "sid" to "no", "vo" to "null", "force-window" to "no",
            "hwdec" to "no", "untimed" to "yes", "audio-display" to "no", "autoload-files" to "no",
            "cache" to "no", "cache-on-disk" to "no", "demuxer-readahead-secs" to "0",
            "demuxer-max-bytes" to "1536KiB", "demuxer-max-back-bytes" to "0",
            "stream-lavf-o" to "http_proxy=", "demuxer" to "lavf",
            // mpv's %length% quoting preserves the commas inside the FFmpeg option.
            "demuxer-lavf-o" to "protocol_whitelist=%15%http,tcp,crypto,http_proxy=",
            "demuxer-lavf-probesize" to "65536", "frames" to "$MAX_FRAMES",
            // Inspect the PTS of actual decoded pictures, not mpv's playback clock, FPS metadata,
            // or track headers. No audio, rendering, disk output or second demux is needed.
            "vf" to "lavfi=[showinfo=checksum=0]",
        )
        if (options.any { (name, value) -> library.mpv_set_option_string(ctx, name, value) < 0 } ||
            library.mpv_initialize(ctx) < 0 || library.mpv_request_log_messages(ctx, "v") < 0 ||
            library.mpv_command(ctx, arrayOf("loadfile", relay.url, null)) < 0
        ) return sportsProbeResult(SportsProbeStatus.DEFERRED, "Playback not ready")
        var rateDeadline = Long.MAX_VALUE
        var ended = false
        while (true) {
            currentCoroutineContext().ensureActive()
            if (!current()) return sportsProbeResult(SportsProbeStatus.DEFERRED, "VPN or profile changed")
            val event = library.mpv_wait_event(ctx, 0.0)
            when (event.getInt(0)) {
                EVENT_NONE -> {
                    if (ended) return samples.result() ?: inspection.failure.get()
                        ?: sportsProbeResult(SportsProbeStatus.UNVERIFIED,
                            if (samples.hasSamples) "Too little video" else "No video track")
                    delay(10)
                }
                // mpv can deliver END_FILE ahead of queued log messages. Untimed short
                // clips can finish before the first poll, so drain both queues first.
                EVENT_END_FILE, EVENT_SHUTDOWN -> ended = true
                EVENT_LOG_MESSAGE -> {
                    val message = event.getPointer(16) ?: continue
                    val prefix = message.getPointer(0)?.getString(0) ?: continue
                    // The relay never passes unchecked text/html to the demuxer. Never forward
                    // native log lines to application logging or return them in a result.
                    if (prefix != "ffmpeg" && prefix != "lavfi") continue
                    val text = message.getPointer(2L * Native.POINTER_SIZE)?.getString(0) ?: continue
                    samples.read(text)
                    val observed = samples.result() ?: continue
                    onVerified(observed)
                    if (rateDeadline == Long.MAX_VALUE) rateDeadline = System.nanoTime() + 400_000_000L
                    if (observed.frameRate > 0f || samples.full) return observed
                }
            }
            if (System.nanoTime() >= rateDeadline) samples.result()?.let { return it }
        }
    } finally {
        try { relay.close() } finally { handle?.let(library::mpv_terminate_destroy) }
    }
}

internal class DesktopVideoSamples {
    private val pts = LongArray(MAX_FRAMES)
    private var count = 0
    private var width = 0
    private var height = 0
    private var microsPerTick: Double? = null
    val hasSamples get() = count > 0
    val full get() = count == pts.size

    fun read(text: String) {
        TIME_BASE.find(text)?.let {
            val numerator = it.groupValues[1].toDoubleOrNull() ?: return
            val denominator = it.groupValues[2].toDoubleOrNull()?.takeIf { value -> value > 0 } ?: return
            microsPerTick = 1_000_000.0 * numerator / denominator
            return
        }
        val match = FRAME.find(text) ?: return
        val ticks = match.groupValues[1].toLongOrNull() ?: return
        val timestamp = microsPerTick?.let { it * ticks }
            ?: match.groupValues[2].toDoubleOrNull()?.times(1_000_000.0) ?: return
        if (!timestamp.isFinite()) return
        val newWidth = match.groupValues[3].toIntOrNull()?.takeIf { it > 0 } ?: return
        val newHeight = match.groupValues[4].toIntOrNull()?.takeIf { it > 0 } ?: return
        if (newWidth != width || newHeight != height) count = 0
        width = newWidth
        height = newHeight
        val us = timestamp.roundToLong()
        if (!full && (0 until count).none { pts[it] == us }) pts[count++] = us
    }

    fun result(): SportsProbeResult? {
        if (count < 3) return null
        val observed = pts.take(count)
        if (observed.max() - observed.min() < 40_000L) return null
        return sportsProbeResult(SportsProbeStatus.WORKING).copy(width = width, height = height,
            frameRate = probeFrameRate(pts, count))
    }

    private companion object {
        val TIME_BASE = Regex("""^Parsed_showinfo_\d+: config in time_base: (\d+)/(\d+)""")
        val FRAME = Regex("""^Parsed_showinfo_\d+:\s+n:\s*\d+\s+pts:\s*(-?\d+)\s+pts_time:\s*(\S+)[^\n]*?\bs:(\d+)x(\d+)\b""")
    }
}
