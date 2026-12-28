package com.nuvio.app.features.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import com.nuvio.app.features.vpn.WindowsPlaybackVpn
import com.nuvio.app.features.vpn.WindowsPreparedMedia
import com.nuvio.app.features.vpn.prepareWindowsMedia
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/** What the native player may open. With the VPN off this is exactly what the caller passed in. */
internal class GatedSource(
    val url: String,
    val audioUrl: String?,
    val headers: Map<String, String>,
    val available: Boolean,
    val vpn: Boolean,
    val ticket: Any?,
    val onError: (String?) -> Unit,
)

/**
 * Holds a player back until the playback VPN is ready, then hands it the tunnel's loopback address
 * in place of the real one. The player never learns the real address, so it cannot open it over the
 * normal connection if the tunnel drops. Changing the VPN setting retires the player's source.
 */
@Composable
internal fun playbackVpnGate(
    sourceUrl: String,
    sourceAudioUrl: String?,
    sourceHeaders: Map<String, String>,
    streamType: String?,
    clearKeys: String?,
    sourceAvailable: Boolean,
    onError: (String?) -> Unit,
): GatedSource {
    val ticket = WindowsPlaybackVpn.changes.collectAsState().value
    val latestOnError = rememberUpdatedState(onError)
    val separateAudio = sourceAudioUrl?.takeUnless { it.isBlank() || it == sourceUrl }
    val needsTunnel = ticket.enabled && (!WindowsPlaybackVpn.isLocalMedia(sourceUrl) || separateAudio != null)
    val refused = needsTunnel && clearKeys != null
    val video = remember(sourceUrl, separateAudio, sourceHeaders, streamType, sourceAvailable, ticket) {
        mutableStateOf<WindowsPreparedMedia?>(null)
    }
    val audio = remember(video) { mutableStateOf<WindowsPreparedMedia?>(null) }
    LaunchedEffect(video, refused) {
        if (!needsTunnel || !sourceAvailable) return@LaunchedEffect
        if (refused) {
            latestOnError.value("This protected source cannot be played through the playback VPN.")
            return@LaunchedEffect
        }
        var openVideo: WindowsPreparedMedia? = null
        var openAudio: WindowsPreparedMedia? = null
        try {
            withContext(Dispatchers.IO) {
                openVideo = prepareWindowsMedia(ticket, sourceUrl, sourceHeaders, streamType)
                if (separateAudio != null) openAudio = prepareWindowsMedia(ticket, separateAudio, emptyMap(), null)
            }
            WindowsPlaybackVpn.requireCurrent(ticket)
            audio.value = openAudio
            video.value = openVideo
            WindowsPlaybackVpn.awaitChange(ticket)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            if (WindowsPlaybackVpn.isCurrent(ticket)) {
                latestOnError.value(failure.message ?: "The VPN-protected stream could not be opened.")
            }
        } finally {
            video.value = null
            audio.value = null
            withContext(NonCancellable + Dispatchers.IO) {
                try { openAudio?.close() } finally { openVideo?.close() }
            }
        }
    }
    val current = WindowsPlaybackVpn.isCurrent(ticket)
    if (!needsTunnel) {
        return GatedSource(sourceUrl, sourceAudioUrl, sourceHeaders, sourceAvailable && current, ticket.enabled, ticket, onError)
    }
    val ready = video.value
    return GatedSource(
        url = ready?.url.orEmpty(),
        audioUrl = audio.value?.url,
        headers = ready?.headers.orEmpty(),
        available = sourceAvailable && ready != null && current,
        vpn = true,
        ticket = ticket,
        // The player's own message names the loopback address.
        onError = { message ->
            if (WindowsPlaybackVpn.isCurrent(ticket)) {
                onError(message?.let { "The VPN-protected stream could not be played." })
            }
        },
    )
}
