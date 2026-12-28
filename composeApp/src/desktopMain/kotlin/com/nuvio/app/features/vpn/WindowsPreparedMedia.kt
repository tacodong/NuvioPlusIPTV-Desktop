package com.nuvio.app.features.vpn

import java.io.Closeable

internal class WindowsPreparedMedia(
    val url: String,
    val headers: Map<String, String>,
    private val relay: Closeable? = null,
    private val lease: WindowsPlaybackVpn.Lease? = null,
) : Closeable {
    override fun close() {
        try { relay?.close() } finally { lease?.close() }
    }
}

/** Called from the owning player's IO scope. Close the result even when player creation fails. */
internal suspend fun prepareWindowsMedia(
    ticket: WindowsPlaybackVpn.Ticket,
    url: String,
    headers: Map<String, String>,
    streamType: String?,
): WindowsPreparedMedia {
    if (!WindowsPlaybackVpn.requiresRelay(ticket, url)) return WindowsPreparedMedia(url, headers)
    val lease = WindowsPlaybackVpn.acquire(ticket)
    try {
        val relay = WindowsVpnMedia.open(url, headers, streamType, lease.session, {
            WindowsPlaybackVpn.requireCurrent(ticket)
        }, null)
        return WindowsPreparedMedia(relay.url, emptyMap(), relay, lease)
    } catch (failure: Throwable) {
        lease.close()
        throw failure
    }
}
