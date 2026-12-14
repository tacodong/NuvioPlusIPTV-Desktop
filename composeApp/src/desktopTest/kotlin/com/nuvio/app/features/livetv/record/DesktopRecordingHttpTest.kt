package com.nuvio.app.features.livetv.record

import com.sun.net.httpserver.HttpServer
import com.nuvio.app.features.livetv.stalker.StalkerMediaPolicy
import com.nuvio.stalker.StalkerMediaAuthorization
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.net.InetSocketAddress
import java.nio.file.Files
import kotlin.test.*

class DesktopRecordingHttpTest {
    @Test fun streamsAppendsAndStopsWithProgress() = runBlocking {
        val bytes = ByteArray(192 * 1024) { (it % 251).toByte() }
        val target = Files.createTempFile("recording-http-", ".ts").toFile()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/media") { exchange ->
            exchange.use {
                if (it.requestHeaders.getFirst("X-Recording-Test") != "expected") it.sendResponseHeaders(403, -1)
                else {
                    it.responseHeaders.add("Content-Type", "video/mp2t")
                    it.sendResponseHeaders(200, bytes.size.toLong())
                    runCatching { it.responseBody.write(bytes) }
                }
            }
        }
        server.createContext("/redirect") { it.use { e -> e.responseHeaders.add("Location", "/playlist.m3u8"); e.sendResponseHeaders(302, -1) } }
        val playlist = "#EXTM3U\n#EXTINF:4,\nsegment.ts\n"
        server.createContext("/playlist.m3u8") { it.use { e ->
            e.sendResponseHeaders(200, playlist.length.toLong()); e.responseBody.write(playlist.encodeToByteArray())
        } }
        server.start()
        val origin = "http://127.0.0.1:${server.address.port}"
        val headers = mapOf("X-Recording-Test" to "expected")
        var progress = 0L
        try {
            DesktopRecordingHttp.download("$origin/media", headers, { target }, false, { false }, null) { progress = it }
            assertContentEquals(bytes, target.readBytes())
            assertEquals(bytes.size.toLong(), progress)
            val before = progress
            DesktopRecordingHttp.download("$origin/media", headers, { target }, true, { progress > before }, null) { progress = it }
            assertTrue(progress > before && progress < 2 * before)
            assertContentEquals(bytes + bytes.copyOf((progress - before).toInt()), target.readBytes())
            assertEquals(playlist to "$origin/playlist.m3u8", DesktopRecordingHttp.fetch("$origin/redirect", emptyMap(), null))
            val response = assertFailsWith<RecordingHlsResponse> {
                DesktopRecordingHttp.download("$origin/redirect", emptyMap(), { error("Do not write a playlist as media") }, false, { false }, null) {}
            }
            assertEquals(playlist, response.text)
            assertEquals("$origin/playlist.m3u8", response.finalUrl)
        } finally { server.stop(0); target.delete() }
    }

    @Test fun stopsAStalledRead() = runBlocking {
        val target = Files.createTempFile("recording-stalled-", ".ts").toFile()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val release = CountDownLatch(1)
        val streamed = CompletableDeferred<Unit>()
        val stop = AtomicBoolean(false)
        server.createContext("/media") { exchange ->
            exchange.use {
                it.sendResponseHeaders(200, 0)
                it.responseBody.write(ByteArray(4096))
                it.responseBody.flush()
                release.await(5, TimeUnit.SECONDS)
            }
        }
        server.start()
        try {
            withTimeout(3_000) {
                val capture = async {
                    DesktopRecordingHttp.download("http://127.0.0.1:${server.address.port}/media", emptyMap(), { target },
                        false, stop::get, null) { streamed.complete(Unit) }
                }
                streamed.await()
                stop.set(true)
                capture.await()
                assertEquals(4096L, target.length())
            }
        } finally { release.countDown(); server.stop(0); target.delete() }
    }

    @Test fun selectsStalkerCredentialsForEachRedirectHop() = runBlocking {
        val portal = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val cdn = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val portalUrl = "http://127.0.0.1:${portal.address.port}/stream"
        val cdnUrl = "http://127.0.0.1:${cdn.address.port}/playlist"
        portal.createContext("/stream") { exchange ->
            exchange.use {
                val valid = it.requestHeaders.getFirst("Authorization") == "Bearer local-test"
                it.responseHeaders.add("Location", cdnUrl)
                it.sendResponseHeaders(if (valid) 302 else 403, -1)
            }
        }
        cdn.createContext("/playlist") { exchange ->
            exchange.use {
                val noCredentials = listOf("Authorization", "Cookie", "SN", "Origin", "Referer").none { name -> it.requestHeaders.containsKey(name) }
                if (!noCredentials) it.sendResponseHeaders(403, -1)
                else { it.sendResponseHeaders(200, 4); it.responseBody.write("text".encodeToByteArray()) }
            }
        }
        portal.start(); cdn.start()
        try {
            val policy = StalkerMediaPolicy(StalkerMediaAuthorization(portalUrl, mapOf("Authorization" to "Bearer local-test")),
                route = "desktop-system") { true }
            assertEquals("text" to cdnUrl, DesktopRecordingHttp.fetch(portalUrl, mapOf("Cookie" to "not-for-cdn"), policy))
        } finally { portal.stop(0); cdn.stop(0) }
    }

}
