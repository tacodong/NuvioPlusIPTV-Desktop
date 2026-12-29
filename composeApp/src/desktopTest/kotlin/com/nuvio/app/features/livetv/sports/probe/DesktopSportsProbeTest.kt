package com.nuvio.app.features.livetv.sports.probe

import com.nuvio.app.features.player.desktop.DesktopLibMpv
import com.nuvio.app.features.player.desktop.DesktopPlaybackUserAgent
import com.nuvio.app.features.vpn.WindowsVpnMedia
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Assume.assumeTrue

class DesktopProbeLogicTest {
    @Test fun verifiesOnlyDistinctFramesWithDimensionsAndMeasuresCadence() {
        val samples = DesktopVideoSamples()
        fun frame(seconds: Double) = samples.read("Parsed_showinfo_0: n: 1 pts: 50 pts_time:$seconds fmt:yuv420p s:160x96")
        frame(0.0)
        frame(0.0)
        frame(0.04)
        assertNull(samples.result())
        frame(0.08)
        assertEquals(0f, assertNotNull(samples.result()).frameRate)
        (3..8).forEach { frame(it * 0.04) }
        val result = assertNotNull(samples.result())
        assertEquals(SportsProbeStatus.WORKING, result.status)
        assertEquals(160, result.width)
        assertEquals(96, result.height)
        assertEquals(25f, result.frameRate)
    }

    @Test fun userAgentFallbackAndRedirectDoNotForwardOriginHeaders() {
        val targetAgent = java.util.concurrent.atomic.AtomicReference<String?>()
        val targetAuthorization = java.util.concurrent.atomic.AtomicReference<String?>()
        val originHeaders = java.util.concurrent.CopyOnWriteArrayList<Pair<String?, String?>>()
        withServer({
            targetAgent.set(requestHeaders.getFirst("User-Agent"))
            targetAuthorization.set(requestHeaders.getFirst("Authorization"))
            send(200)
        }) { target ->
            withServer({
                val agent = requestHeaders.getFirst("User-Agent")
                originHeaders += agent to requestHeaders.getFirst("Authorization")
                if (agent == DesktopPlaybackUserAgent.DEFAULT_USER_AGENT) send(403)
                else { responseHeaders.set("Location", target); send(302) }
            }) { origin ->
                val headers = DesktopPlaybackUserAgent.withDefaultUserAgent(mapOf("Authorization" to "example"))
                val calls = WindowsVpnMedia.calls(null, origin, headers, {}, probe = true)
                calls.newCall(Request.Builder().url(origin).build()).execute().use { assertEquals(200, it.code) }
            }
        }
        assertEquals(listOf(DesktopPlaybackUserAgent.DEFAULT_USER_AGENT to "example",
            DesktopPlaybackUserAgent.FALLBACK_USER_AGENT to "example"), originHeaders.toList())
        assertEquals(DesktopPlaybackUserAgent.FALLBACK_USER_AGENT, targetAgent.get())
        assertNull(targetAuthorization.get())
    }

    @Test fun otherOriginsGetPageHeadersButNoCredentials() {
        val sent = mapOf(
            "Referer" to "https://page.example.test/", "Origin" to "https://page.example.test",
            "Authorization" to "example", "Cookie" to "example", "X-Plex-Token" to "example",
        )
        val received = java.util.concurrent.ConcurrentHashMap<String, String>()
        withServer({
            sent.keys.forEach { name -> requestHeaders.getFirst(name)?.let { received[name] = it } }
            send(200)
        }) { target ->
            withServer({ responseHeaders.set("Location", target); send(302) }) { origin ->
                val calls = WindowsVpnMedia.calls(null, origin, sent, {}, probe = true)
                // A redirect and a segment on another host both leave the source's origin.
                listOf(origin, target).forEach { url ->
                    received.clear()
                    calls.newCall(Request.Builder().url(url).build()).execute().use { assertEquals(200, it.code) }
                    assertEquals(sent.filterKeys { it == "Referer" || it == "Origin" }, received.toMap())
                }
            }
        }
    }

    @Test fun capsTotalProviderReadsWithoutAnEngine() {
        val budget = DesktopProbeInspection(10_000)
        withServer({ send(200, ByteArray(35_000)) }) { url ->
            val call = OkHttpClient().newCall(Request.Builder().url(url).build())
            call.execute().use { response ->
                val input = budget.response(response).body!!.byteStream()
                assertEquals(100, input.readNBytes(100).size)
                val rest = ByteArray(9_900)
                var offset = 0
                while (offset < rest.size) {
                    val count = input.read(rest, offset, rest.size - offset)
                    assertTrue(count > 0)
                    offset += count
                }
                assertFailsWith<java.io.IOException> { input.read() }
            }
        }
        assertEquals(10_000L, budget.bytesRead)
        assertEquals("Check limit reached", budget.failure.get()?.detail)
    }
}

class DesktopSportsProbeTest {
    @Test fun workingTsWithOrWithoutContentType() = runBlocking {
        requireMpv()
        for (type in listOf(null, "video/mp2t")) {
            withServer({ send(200, fixture("video.ts"), type) }) { url -> assertVideo(check(url)) }
        }
    }

    @Test fun workingHlsWithoutContentTypeAndOnlyOneSegment() = runBlocking {
        requireMpv()
        val secondary = AtomicBoolean()
        val manifests = AtomicInteger()
        withServer({
            when (requestURI.path) {
                "/stream" -> {
                    manifests.incrementAndGet()
                    send(200, playlist("#EXTINF:1.1,\n/segment\n#EXTINF:1.1,\n/unused"))
                }
                "/segment" -> send(200, fixture("video.ts"))
                else -> { secondary.set(true); send(404) }
            }
        }) { url -> assertVideo(check(url)) }
        assertTrue(!secondary.get())
        assertEquals(1, manifests.get())
    }

    @Test fun classifiesHttpHtmlAudioAndDrm() = runBlocking {
        requireMpv()
        withServer({ send(404) }) { url ->
            val result = check(url)
            assertEquals(SportsProbeStatus.UNAVAILABLE, result.status)
            assertEquals("HTTP 404", result.detail)
        }
        withServer({ send(200, "<html>private provider reply</html>".encodeToByteArray()) }) { url ->
            assertEquals(SPORTS_PROBE_UNKNOWN_FORMAT, check(url).detail)
        }
        withServer({ send(200, fixture("audio.ts")) }) { url -> assertEquals("No video track", check(url).detail) }
        withServer({ send(200, playlist("#EXT-X-KEY:METHOD=SAMPLE-AES,URI=\"key\"\n#EXTINF:1,\n/segment")) }) { url ->
            assertEquals(SportsProbeStatus.PROTECTED, check(url).status)
        }
    }

    @Test fun appliesByteLimitToPlaylistReads() = runBlocking {
        requireMpv()
        val huge = playlist("#" + "x".repeat(DESKTOP_PROBE_MAX_BYTES.toInt() + 8192))
        withServer({ send(200, huge) }) { url -> assertEquals("Check limit reached", check(url).detail) }
    }

    @Test fun stalledServerTimesOutAndClosesConnection() = runBlocking {
        requireMpv()
        withStalledServer { url, started, closed ->
            val task = async { check(url, 2000) }
            withTimeout(1500) { started.await() }
            assertEquals(SPORTS_PROBE_TIMED_OUT, task.await().detail)
            withTimeout(1000) { closed.await() }
        }
    }

    @Test fun cancellingProbeClosesProviderConnectionPromptly() = runBlocking {
        requireMpv()
        withStalledServer { url, started, closed ->
            val task = async { check(url) }
            withTimeout(3000) { started.await() }
            withTimeout(1000) { task.cancelAndJoin(); closed.await() }
        }
    }

    @Test fun routeChangeDefersAndClosesProviderConnection() = runBlocking {
        requireMpv()
        withStalledServer { url, started, closed ->
            val current = AtomicBoolean(true)
            val task = async {
                withTimeout(5000) { inspectDesktopStream(SportsProbeSource(url, emptyMap(), null), current = current::get) }
            }
            withTimeout(3000) { started.await() }
            current.set(false)
            withTimeout(1000) {
                val result = task.await()
                assertEquals(SportsProbeStatus.DEFERRED, result.status)
                assertEquals("VPN or profile changed", result.detail)
                closed.await()
            }
        }
    }

    private fun requireMpv() = assumeTrue("libmpv is unavailable", DesktopLibMpv.library != null)

    private suspend fun check(url: String, timeout: Long = 8000) = boundedSportsProbeCheck(timeout) { prepared ->
        prepared()
        inspectDesktopStream(SportsProbeSource(url, emptyMap(), null))
    }

    private fun assertVideo(result: SportsProbeResult) {
        assertEquals(SportsProbeStatus.WORKING, result.status, result.detail)
        assertEquals(160, result.width)
        assertEquals(96, result.height)
        assertEquals(25f, result.frameRate, 0.1f)
    }

    private fun fixture(name: String) = checkNotNull(javaClass.getResourceAsStream("/sports-probe/$name")).use { it.readBytes() }
    private fun playlist(lines: String) = "#EXTM3U\n#EXT-X-VERSION:3\n#EXT-X-TARGETDURATION:2\n$lines\n".encodeToByteArray()

    private suspend fun withStalledServer(block: suspend (String, CompletableDeferred<Unit>, CompletableDeferred<Unit>) -> Unit) {
        kotlinx.coroutines.coroutineScope {
            val started = CompletableDeferred<Unit>()
            val closed = CompletableDeferred<Unit>()
            ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { server ->
                server.soTimeout = 4000
                val peer = async(Dispatchers.IO) {
                    server.accept().use { socket ->
                        socket.soTimeout = 5000
                        val reader = socket.getInputStream().bufferedReader()
                        while (!reader.readLine().isNullOrEmpty()) Unit
                        socket.getOutputStream().apply {
                            write("HTTP/1.1 200 OK\r\nContent-Length: 500000\r\n\r\n".encodeToByteArray())
                            flush()
                        }
                        started.complete(Unit)
                        assertEquals(-1, socket.getInputStream().read())
                        closed.complete(Unit)
                    }
                }
                block("http://127.0.0.1:${server.localPort}/stream", started, closed)
                peer.await()
            }
        }
    }
}

private inline fun <T> withServer(crossinline handler: HttpExchange.() -> Unit, block: (String) -> T): T {
    val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 4)
    val executor = Executors.newCachedThreadPool()
    server.executor = executor
    server.createContext("/") { exchange -> exchange.use { it.handler() } }
    server.start()
    return try { block("http://127.0.0.1:${server.address.port}/stream") }
    finally { server.stop(0); executor.shutdownNow() }
}

private fun HttpExchange.send(status: Int, bytes: ByteArray = byteArrayOf(), type: String? = null) {
    type?.let { responseHeaders.set("Content-Type", it) }
    sendResponseHeaders(status, if (bytes.isEmpty()) -1 else bytes.size.toLong())
    if (bytes.isNotEmpty()) responseBody.use { it.write(bytes) }
}
