package com.nuvio.app.features.livetv.sports.probe

import com.nuvio.app.features.livetv.stalker.StalkerMediaPolicy
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Clock

internal enum class SportsProbeStatus { QUEUED, CHECKING, WORKING, UNAVAILABLE, UNVERIFIED, PROTECTED, DEFERRED }

internal data class SportsProbeResult(
    val status: SportsProbeStatus,
    val width: Int = 0,
    val height: Int = 0,
    val checkedAtMs: Long = 0,
    /** A fixed description with no source address, credentials or exception text. */
    val detail: String? = null,
    val playbackVerified: Boolean = false,
    /** Frames per second measured from video presentation timestamps. Zero means unknown. */
    val frameRate: Float = 0f,
)

internal data class SportsProbeSource(
    val url: String,
    val headers: Map<String, String>,
    val streamType: String?,
    val stalkerMediaPolicy: StalkerMediaPolicy? = null,
    val checkTimeoutMs: Long = SPORTS_PROBE_TIMEOUT_MS,
    /** Which channel and try this is in the problem report (" 2, retry as HLS"); never a name. */
    val report: String = "",
) {
    override fun toString(): String = "SportsProbeSource(<redacted>)"
}

internal const val SPORTS_PROBE_TIMEOUT_MS = 10_000L
/** Recheck of a source whose last check timed out: slow providers get longer. */
internal const val SPORTS_PROBE_TIMEOUT_RECHECK_MS = 15_000L
/** The result detail for a check that ran out of time (a Recheck then gives it longer). */
internal const val SPORTS_PROBE_TIMED_OUT = "Timed out"
/** Add-on links: their server may take a few seconds to hand over the stream. */
internal const val SPORTS_ADDON_PROBE_TIMEOUT_MS = 15_000L
/** The stream didn't say what kind it is (read as a plain file); another format may work. */
internal const val SPORTS_PROBE_UNKNOWN_FORMAT = "Unknown stream format"

internal expect val sportsProbeSupported: Boolean

/** Must close the request and media resources before returning or completing cancellation. */
internal expect suspend fun probeSportsSource(source: SportsProbeSource): SportsProbeResult

/** Observe changes that revoke an in-flight check while the game is visible. */
internal expect suspend fun sportsProbeTransportChanges(onChange: () -> Unit)

/** One budget covers queue admission, provider/VPN preparation and media; it never resets per phase. */
internal suspend fun boundedSportsProbeCheck(
    timeoutMs: Long = SPORTS_PROBE_TIMEOUT_MS,
    verified: () -> SportsProbeResult? = { null },
    check: suspend (preparationComplete: () -> Unit) -> SportsProbeResult,
): SportsProbeResult {
    var prepared = false
    return withTimeoutOrNull(timeoutMs) { check { prepared = true } }
        ?: if (prepared) verified() ?: sportsProbeResult(SportsProbeStatus.UNVERIFIED, SPORTS_PROBE_TIMED_OUT)
        else sportsProbeResult(SportsProbeStatus.DEFERRED, "VPN or provider")
}

internal fun sportsProbeResult(status: SportsProbeStatus, detail: String? = null) =
    SportsProbeResult(status, checkedAtMs = Clock.System.now().toEpochMilliseconds(), detail = detail)
