package com.nuvio.app.features.livetv.sports.probe

import com.nuvio.app.features.livetv.model.LiveTvLoadReport
import com.nuvio.app.features.player.desktop.DesktopLibMpv
import com.nuvio.app.features.player.desktop.DesktopMediaRelay
import com.nuvio.app.features.player.desktop.DesktopPlaybackUserAgent
import com.nuvio.app.features.profiles.ProfileRepository
import com.nuvio.app.features.vpn.WindowsPlaybackVpn
import com.nuvio.app.features.vpn.WindowsVpnMedia
import com.nuvio.app.features.vpn.WindowsVpnSession
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

internal actual val sportsProbeSupported = true
private val serialProbes = Mutex()

internal actual suspend fun probeSportsSource(source: SportsProbeSource): SportsProbeResult {
    var result: SportsProbeResult? = null
    try {
        val ticket = WindowsPlaybackVpn.current()
        val profile = ProfileRepository.activeProfileId
        fun current() = WindowsPlaybackVpn.isCurrent(ticket) && ProfileRepository.activeProfileId == profile
        var verified: SportsProbeResult? = null
        result = boundedSportsProbeCheck(
            source.checkTimeoutMs.coerceIn(1L, SPORTS_PROBE_TIMEOUT_RECHECK_MS),
            verified = { verified.takeIf { current() } },
        ) { prepared ->
            serialProbes.withLock {
                withContext(Dispatchers.IO) {
                    if (!current()) return@withContext routeChanged()
                    if (source.url.toHttpUrlOrNull() == null) {
                        return@withContext sportsProbeResult(SportsProbeStatus.UNVERIFIED, "Unsupported format")
                    }
                    // The desktop player refuses authenticated Stalker media. Do not downgrade
                    // its origin policy to ordinary headers or mark an unplayable source working.
                    if (source.stalkerMediaPolicy != null) {
                        return@withContext sportsProbeResult(SportsProbeStatus.DEFERRED, "Playback not ready")
                    }
                    val lease = try {
                        if (WindowsPlaybackVpn.requiresRelay(ticket, source.url)) WindowsPlaybackVpn.acquire(ticket) else null
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        return@withContext if (current()) sportsProbeResult(SportsProbeStatus.DEFERRED, "VPN not ready") else routeChanged()
                    }
                    try {
                        prepared()
                        inspectDesktopStream(source, lease?.session, ::current) { verified = it }
                    } finally {
                        lease?.close()
                    }
                }
            }
        }
        if (!current()) result = routeChanged()
        return result
    } finally {
        LiveTvLoadReport.add("Sports channel check${source.report}: " +
            (result?.let { "${it.status}; ${it.detail ?: "${it.width}x${it.height}"}" } ?: "stopped before an answer"))
    }
}

internal actual suspend fun sportsProbeTransportChanges(onChange: () -> Unit): Unit = coroutineScope {
    launch { WindowsPlaybackVpn.changes.drop(1).collect { onChange() } }
    launch { WindowsPlaybackVpn.routeLosses.drop(1).collect { onChange() } }
    ProfileRepository.state.map { it.activeProfile?.profileIndex }.distinctUntilChanged().drop(1).collect { onChange() }
}

private fun routeChanged() = sportsProbeResult(SportsProbeStatus.DEFERRED, "VPN or profile changed")

/** Runs inside the caller's single deadline; tests use the same relay and engine without app state. */
internal suspend fun inspectDesktopStream(
    source: SportsProbeSource,
    session: WindowsVpnSession? = null,
    current: () -> Boolean = { true },
    onVerified: (SportsProbeResult) -> Unit = {},
): SportsProbeResult {
    fun routeCurrent() = current() && session?.alive() != false
    fun requireRoute() { if (!routeCurrent()) throw java.io.IOException("Playback route changed") }
    val library = DesktopLibMpv.library ?: return sportsProbeResult(SportsProbeStatus.DEFERRED, "Playback not ready")
    val inspection = DesktopProbeInspection()
    return try {
        val calls = WindowsVpnMedia.calls(
            session, source.url, DesktopPlaybackUserAgent.withDefaultUserAgent(source.headers),
            ::requireRoute, source.stalkerMediaPolicy, probe = true,
        )
        val relay = DesktopMediaRelay.open(source.url, calls, { requireRoute() }, source.streamType,
            allowHttpsDowngrade = source.stalkerMediaPolicy == null, inspection = inspection)
        // The native reader only sees the relay. Close it *before* destroying the mpv handle,
        // including on coroutine cancellation, to unblock native reads and release the provider.
        readDesktopVideo(library, relay, inspection, ::routeCurrent, onVerified)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        if (!routeCurrent()) routeChanged() else inspection.failure.get() ?: sportsProbeResult(SportsProbeStatus.UNVERIFIED)
    }
}
