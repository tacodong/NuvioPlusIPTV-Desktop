package com.nuvio.app.features.player.desktop

import androidx.compose.runtime.mutableStateOf
import com.nuvio.app.features.player.LiveTimeshiftState
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull

private const val MIB = 1024L * 1024
internal const val LIVE_PLAYBACK_FORWARD_BYTES = 16 * MIB
internal const val LIVE_BACK_BUFFER_GUARD_BYTES = 8 * MIB // Keep enough packets around the decoder/keyframe.
private const val LIVE_EDGE_TOLERANCE_MS = 3_000L
private const val MIN_SEEK_WINDOW_MS = 2_000L
private const val MAX_LIVE_LEAD_MS = 60_000L
private const val LIVE_LEAD_SAMPLES = 8
private const val SEEK_END_MARGIN_MS = 250L

internal fun desktopTimeshiftBytes(minutes: Int): Long =
    (minutes.coerceIn(1, 30) * 32 * MIB).coerceAtMost(512 * MIB)

internal data class DesktopLiveTimeshiftOptions(val minutes: Int, val rewindAlways: Boolean) {
    val backBytes: Long get() = desktopTimeshiftBytes(minutes)
}

internal data class DesktopLiveWindow(
    val startMs: Long,
    val endMs: Long,
    val positionMs: Long,
    val behindLiveMs: Long,
    val hasNewerRange: Boolean,
) {
    val canSeek: Boolean get() = endMs - startMs >= MIN_SEEK_WINDOW_MS
    val liveSeekMs: Long get() = (endMs - SEEK_END_MARGIN_MS).coerceAtLeast(startMs)

    fun seekTarget(absoluteMs: Long): Long = absoluteMs.coerceIn(startMs, liveSeekMs)

    fun delayFromLiveMs(liveLeadMs: Long): Long = (behindLiveMs - liveLeadMs).coerceAtLeast(0)

    fun goLiveTarget(liveLeadMs: Long): Long = seekTarget(endMs - liveLeadMs)

    fun state(paused: Boolean, liveLeadMs: Long = 0, hasShifted: Boolean = true) = LiveTimeshiftState(
        starting = false,
        canSeek = canSeek,
        canGoLive = paused || hasNewerRange || (hasShifted && canSeek && delayFromLiveMs(liveLeadMs) > LIVE_EDGE_TOLERANCE_MS),
    )
}

internal fun mapDesktopLiveWindow(
    cacheStateJson: String,
    positionSeconds: Double,
    minutes: Int,
    floorMs: Long = 0,
): DesktopLiveWindow? {
    val cache = decodeCacheState(cacheStateJson) ?: return null
    return mapDesktopLiveWindow(cache, positionSeconds, minutes, floorMs)
}

private fun decodeCacheState(json: String): JsonObject? =
    runCatching { Json.parseToJsonElement(json) as? JsonObject }.getOrNull()

private fun mapDesktopLiveWindow(cache: JsonObject, positionSeconds: Double, minutes: Int, floorMs: Long): DesktopLiveWindow? {
    val position = positionSeconds.toTimestampMs() ?: return null
    fun JsonObject.time(key: String) = (get(key) as? JsonPrimitive)?.doubleOrNull?.toTimestampMs()
    // mpv provides unordered ranges that can overlap. Use a single contiguous range with
    // the latest usable edge around the playhead; never turn a timestamp gap into a seek.
    val ranges = (cache["seekable-ranges"] as? JsonArray).orEmpty()
        .mapNotNull { it as? JsonObject }
        .mapNotNull {
            val start = it.time("start") ?: return@mapNotNull null
            val end = it.time("end") ?: return@mapNotNull null
            if (end > start) start to end else null
        }
    val range = ranges.filter { (start, end) -> position >= start && position <= end + MIN_SEEK_WINDOW_MS }
        .maxWithOrNull(compareBy<Pair<Long, Long>> { it.second }.thenByDescending { it.first }) ?: return null
    val (first, end) = range
    val start = maxOf(first, floorMs, end - minutes.coerceIn(1, 30) * 60_000L)
    if (start >= end) return null
    val cacheEnd = maxOf(end, cache.time("cache-end") ?: end)
    return DesktopLiveWindow(start, end, position, (cacheEnd - position).coerceAtLeast(0), ranges.any { it.second > end })
}

private fun Double.toTimestampMs(): Long? =
    takeIf { it.isFinite() && it >= 0 && it < Long.MAX_VALUE / 2_000.0 }?.let { (it * 1_000).toLong() }

internal data class DesktopLiveTimeline(val startMs: Long, val endMs: Long)

/** Learn normal mpv read-ahead only before the viewer starts timeshifting. */
internal class DesktopLiveLead {
    private val samples = ArrayDeque<Long>()
    var frozen = false
        private set
    val baselineMs: Long?
        get() = if (samples.isEmpty()) null else samples.sorted()[(samples.size - 1) / 2]

    fun observe(cacheAheadMs: Long) {
        if (frozen) return
        if (samples.size == LIVE_LEAD_SAMPLES) samples.removeFirst()
        samples.addLast(cacheAheadMs.coerceIn(0, MAX_LIVE_LEAD_MS))
    }

    fun freeze() { frozen = true }
}

/** State owned by one source/handle; transitions run under the controller's state read lock. */
internal class DesktopLiveTimeshift(val options: DesktopLiveTimeshiftOptions) {
    val liveLead = DesktopLiveLead()
    var floorMs: Long? = if (options.rewindAlways) 0 else null
    var discarded = false
    var holding = false
    var forwardFull = false
    @Volatile var timeline = DesktopLiveTimeline(0, 0)
    val state = mutableStateOf<LiveTimeshiftState?>(null)
}

internal val DesktopLiveTimeshift.initialBackBytes: Long
    get() = if (options.rewindAlways) options.backBytes else LIVE_BACK_BUFFER_GUARD_BYTES
internal val DesktopLiveTimeshift.initialForwardBytes: Long get() = LIVE_PLAYBACK_FORWARD_BYTES
internal fun DesktopLiveTimeshift.fresh() = DesktopLiveTimeshift(options)

internal fun DesktopLiveTimeshift.beginPause(handle: Long) {
    if (discarded || holding) return
    liveLead.freeze()
    if (floorMs == null) floorMs = livePosition(handle)?.toTimestampMs() ?: return
    allowReadaheadWhileBehind(handle)
}

internal fun DesktopLiveTimeshift.allowReadaheadWhileBehind(handle: Long) {
    liveLead.freeze()
    if (holding) return
    setBudget(handle, options.backBytes, options.backBytes)
    holding = true
}

internal fun DesktopLiveTimeshift.discard(handle: Long) {
    discarded = true
    timeline = DesktopLiveTimeline(0, 0)
    state.value = null
    setBudget(handle, LIVE_BACK_BUFFER_GUARD_BYTES, LIVE_PLAYBACK_FORWARD_BYTES)
}

internal fun DesktopLiveTimeshift.sample(handle: Long, paused: Boolean, ready: Boolean): DesktopLiveWindow? {
    if (discarded || !ready) {
        timeline = DesktopLiveTimeline(0, 0)
        state.value = null
        return null
    }
    if (paused) beginPause(handle)
    if (floorMs == null && liveLead.frozen) return null
    val cache = decodeCacheState(NativePlayerBridge.stringProperty(handle, "demuxer-cache-state"))
    val position = livePosition(handle)
    val cacheAheadMs = (cache?.get("cache-end") as? JsonPrimitive)?.doubleOrNull?.toTimestampMs()
        ?.let { end -> position?.toTimestampMs()?.let { (end - it).coerceAtLeast(0) } }
    if (!paused && cacheAheadMs != null) liveLead.observe(cacheAheadMs)
    val floor = floorMs ?: return null
    val liveLeadMs = liveLead.baselineMs ?: 0L
    val current = if (cache != null && position != null) mapDesktopLiveWindow(cache, position, options.minutes, floor) else null
    if (holding && cache != null) {
        val forwardBytes = (cache["fw-bytes"] as? JsonPrimitive)?.doubleOrNull ?: 0.0
        // Remember saturation: after resuming from a long pause the queue may drain, but
        // the furthest packet can still be stale relative to the broadcaster.
        if (forwardBytes >= options.backBytes * 0.95) forwardFull = true
    }
    if (holding && !forwardFull && !paused && position != null &&
        current?.hasNewerRange != true &&
        (current?.delayFromLiveMs(liveLeadMs) ?: ((cacheAheadMs ?: forwardDurationMs(cache)) - liveLeadMs)) <= LIVE_EDGE_TOLERANCE_MS) {
        setBudget(handle, initialBackBytes, initialForwardBytes)
        holding = false
        if (!options.rewindAlways) {
            floorMs = null
            timeline = DesktopLiveTimeline(0, 0)
            state.value = null
            return null
        }
    }
    timeline = if (current?.canSeek == true) {
        DesktopLiveTimeline(current.startMs / 1000 * 1000, current.endMs / 1000 * 1000)
    } else DesktopLiveTimeline(0, 0)
    state.value = current?.state(paused, liveLeadMs, hasShifted = liveLead.frozen)?.let { if (forwardFull) it.copy(canGoLive = true) else it }
        ?: LiveTimeshiftState(false, false, paused || forwardFull)
    return current
}

private fun forwardDurationMs(cache: JsonObject?): Long =
    (cache?.get("cache-duration") as? JsonPrimitive)?.doubleOrNull?.toTimestampMs() ?: Long.MAX_VALUE

private fun livePosition(handle: Long): Double? = NativePlayerBridge.stringProperty(handle, "time-pos").toDoubleOrNull()

private fun setBudget(handle: Long, backBytes: Long, forwardBytes: Long) {
    NativePlayerBridge.setStringProperty(handle, "demuxer-max-back-bytes", backBytes.toString())
    NativePlayerBridge.setStringProperty(handle, "demuxer-max-bytes", forwardBytes.toString())
}
