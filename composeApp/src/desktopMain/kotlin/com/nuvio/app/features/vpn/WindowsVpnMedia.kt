package com.nuvio.app.features.vpn

import com.nuvio.app.features.livetv.stalker.StalkerMediaPolicy
import com.nuvio.app.features.player.desktop.DesktopMediaRelay
import com.nuvio.app.features.player.desktop.DesktopPlaybackUserAgent
import com.nuvio.app.features.player.sanitizePlaybackHeaders
import okhttp3.Call
import okhttp3.Headers
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import java.io.IOException
import java.net.InetAddress
import java.util.concurrent.TimeUnit

/** Mediates Windows IPTV requests through the session selected by the playback owner. */
internal object WindowsVpnMedia {
    private val redirectCodes = setOf(301, 302, 303, 307, 308)
    private val requestHeaders = listOf("Range", "If-Range", "Accept", "Accept-Encoding")
    private val reservedHeaders = setOf(
        "connection", "content-length", "expect", "host", "keep-alive", "proxy-authenticate",
        "proxy-authorization", "proxy-connection", "te", "trailer", "transfer-encoding", "upgrade",
        "range", "if-range", "accept-encoding",
    )
    /** Headers that name the page a stream belongs to, never who is watching. */
    private val pageHeaders = setOf("referer", "origin", "accept", "accept-language", "x-requested-with")
    private val transport = OkHttpClient.Builder()
        .readTimeout(45, TimeUnit.SECONDS)
        .build()

    fun open(
        origin: String,
        headers: Map<String, String>,
        streamType: String?,
        session: WindowsVpnSession,
        requireCurrent: () -> Unit,
        stalkerPolicy: StalkerMediaPolicy? = null,
    ): DesktopMediaRelay {
        val transport = calls(session, origin, headers, requireCurrent, stalkerPolicy)
        return DesktopMediaRelay.open(origin, transport, { target ->
            checkRoute(target, session, requireCurrent)
            stalkerPolicy?.headersFor(target.toString())
        }, streamType, allowHttpsDowngrade = stalkerPolicy == null)
    }

    /** Scoped GET/HEAD for one media source. A protected check never falls back to an
     * unprotected route. Unprotected checks also keep [pageHeaders] on other origins, because the
     * player sends them there and some providers refuse a request without them. */
    fun calls(
        session: WindowsVpnSession?,
        origin: String,
        headers: Map<String, String>,
        requireCurrent: () -> Unit,
        stalkerPolicy: StalkerMediaPolicy? = null,
        probe: Boolean = false,
    ): Call.Factory {
        val source = origin.toHttpUrlOrNull() ?: throw IOException("Invalid media source address.")
        checkRoute(source, session, requireCurrent)
        val sourceHeaders = sanitizePlaybackHeaders(headers).filterKeys { it.lowercase() !in reservedHeaders }
        val cachedUa = probe && DesktopPlaybackUserAgent.usesFallbackForHost(origin, sourceHeaders)
        val initialHeaders = if (cachedUa) DesktopPlaybackUserAgent.withFallbackUserAgent(sourceHeaders) else sourceHeaders
        val base = transport.newBuilder().followRedirects(false).followSslRedirects(false).apply {
            if (probe) retryOnConnectionFailure(false)
        }.addInterceptor { chain ->
            val original = chain.request()
            val keepPageHeaders = probe && session == null && stalkerPolicy == null
            if (original.method != "GET" && original.method != "HEAD") {
                throw IOException("Unsupported protected media request.")
            }
            var target = original.url
            var secure = target.isHttps
            var activeHeaders = initialHeaders
            var uaRetried = false
            repeat(6) { redirects ->
                if (chain.call().isCanceled()) throw IOException("The media request was cancelled.")
                checkRoute(target, session, requireCurrent)
                if (stalkerPolicy != null && secure && !target.isHttps) {
                    throw IOException("A portal media redirect cannot downgrade HTTPS.")
                }
                secure = secure || target.isHttps
                val outgoing = Headers.Builder()
                requestHeaders.forEach { name -> original.header(name)?.let { outgoing.set(name, it) } }
                if (probe) outgoing.set("Connection", "close")
                activeHeaders.forEach { (name, value) ->
                    if ((stalkerPolicy == null && sameOrigin(source, target)) || name.equals("User-Agent", true) ||
                        (keepPageHeaders && name.lowercase() in pageHeaders)) {
                        outgoing.set(name, value)
                    }
                }
                stalkerPolicy?.headersFor(target.toString())?.forEach { (name, value) ->
                    if (name.lowercase() !in reservedHeaders) outgoing.set(name, value)
                }
                val request = original.newBuilder().url(target).headers(outgoing.build()).build()
                var response = chain.proceed(request)
                if (probe) {
                    DesktopPlaybackUserAgent.retryHeaders(response.code, activeHeaders, sourceHeaders, cachedUa, uaRetried)?.let { retry ->
                        response.close()
                        checkRoute(target, session, requireCurrent)
                        uaRetried = true
                        activeHeaders = retry
                        response = chain.proceed(request.newBuilder().header("User-Agent", checkNotNull(DesktopPlaybackUserAgent.userAgent(retry))).build())
                    }
                }
                val next = try {
                    checkRoute(target, session, requireCurrent)
                    stalkerPolicy?.headersFor(target.toString())
                    if (response.code !in redirectCodes) return@addInterceptor response
                    response.header("Location")?.let(target::resolve)
                } catch (failure: Exception) {
                    response.close()
                    throw failure
                }
                response.close()
                if (redirects == 5 || next == null) throw IOException("Invalid media redirect.")
                target = next
            }
            throw IOException("Too many media redirects.")
        }.build()
        // The helper makes the scheme decision for each hop, including CONNECT. There is
        // no second client that can reopen the request if protected traffic fails.
        return session?.protect(base) ?: base
    }

    private fun sameOrigin(first: HttpUrl, second: HttpUrl): Boolean =
        first.scheme == second.scheme && first.host == second.host && first.port == second.port

    private fun checkRoute(target: HttpUrl, session: WindowsVpnSession?, requireCurrent: () -> Unit) {
        requireCurrent()
        if (session == null) return
        if (!session.alive()) throw IOException("The VPN tunnel is unavailable.")
        if (target.username.isNotEmpty() || target.password.isNotEmpty() || target.fragment != null ||
            localOrUnusableHost(target.host)) {
            throw IOException("Invalid protected media address.")
        }
    }

    private fun localOrUnusableHost(value: String): Boolean {
        val host = value.trimEnd('.')
        if (host == "localhost" || host.endsWith(".localhost")) return true
        if (':' !in host && host.any { it !in '0'..'9' && it != '.' }) return false
        // Only numeric addresses are parsed here, never a provider hostname.
        if (':' !in host) {
            val parts = host.split('.')
            if (parts.size != 4 || parts.any { part ->
                    val octet = part.toIntOrNull() ?: return@any true
                    octet !in 0..255 || part != octet.toString()
                }) return true
        }
        val address = runCatching { InetAddress.getByName(host) }.getOrNull() ?: return true
        return address.isAnyLocalAddress || address.isLoopbackAddress || address.isMulticastAddress
    }
}
