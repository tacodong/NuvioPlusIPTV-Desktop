package com.nuvio.app.features.vpn

import com.nuvio.app.features.player.ExternalPlayerPlatform
import com.nuvio.app.features.player.ExternalPlayerPlaybackRequest
import com.nuvio.app.features.p2p.P2pStreamRequest
import com.nuvio.app.features.p2p.P2pStreamingEngine
import com.nuvio.vpn.core.ProtectionMode
import kotlinx.coroutines.runBlocking
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Assume.assumeFalse
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Uses a stand-in for the tunnel helper. vpn-android/ci/test-desktop-vpn.sh covers the real one. */
class PlaybackVpnRoutingTest {
    /** Two empty transport stream packets: the relay only passes on what looks like video. */
    private val video = ByteArray(376) { if (it % 188 == 0) 0x47 else 0 }
    private val requests = CopyOnWriteArrayList<String>()
    private val directLookups = CopyOnWriteArrayList<String>()
    private lateinit var folder: Path
    private lateinit var tunnel: ServerSocket
    private lateinit var helper: Path

    @BeforeTest fun start() {
        assumeFalse(System.getProperty("os.name").startsWith("Windows"))
        folder = Files.createTempDirectory("nuvio-vpn-test")
        tunnel = ServerSocket(0, 20, InetAddress.getLoopbackAddress())
        thread(isDaemon = true) {
            while (!tunnel.isClosed) {
                val socket = runCatching { tunnel.accept() }.getOrNull() ?: break
                thread(isDaemon = true) {
                    socket.use {
                        val lines = generateSequence(it.getInputStream().bufferedReader()::readLine).takeWhile(String::isNotEmpty).toList()
                        requests += lines.joinToString("\n")
                        it.getOutputStream().write(("HTTP/1.1 200 OK\r\nContent-Type: video/mp2t\r\n" +
                            "Content-Length: ${video.size}\r\nConnection: close\r\n\r\n").toByteArray() + video)
                    }
                }
            }
        }
        helper = folder.resolve("helper")
        Files.writeString(helper, "#!/bin/sh\nread request\necho '{\"status\":\"ready\",\"port\":${tunnel.localPort}}'\nread wait\n")
        Files.setPosixFilePermissions(helper, PosixFilePermissions.fromString("rwx------"))
    }

    @AfterTest fun stop() {
        if (::tunnel.isInitialized) tunnel.close()
        if (::folder.isInitialized) folder.toFile().deleteRecursively()
    }

    private fun session() = WindowsVpnSession.start(helper, "profile", ProtectionMode.HTTP_HTTPS)

    @Test fun aProtectedClientNeverLooksUpOrReachesTheHostItself() {
        val direct = OkHttpClient.Builder().dns(object : Dns {
            override fun lookup(hostname: String): List<InetAddress> {
                if (hostname != "127.0.0.1") directLookups += hostname
                return Dns.SYSTEM.lookup(hostname)
            }
        }).build()
        session().use { session ->
            val client = session.protect(direct)
            val request = Request.Builder().url("http://media.example.test/clip.ts").build()
            client.newCall(request).execute().use { assertContentEquals(video, it.body.bytes()) }
            assertTrue(requests.single().startsWith("GET http://media.example.test/clip.ts "))
            assertTrue(requests.single().contains("Proxy-Authorization: Basic "))
            session.close()
            assertFalse(session.alive())
            assertFailsWith<IOException> { client.newCall(request).execute() }
        }
        assertEquals(1, requests.size)
        assertEquals(emptyList<String>(), directLookups.toList())
    }

    @Test fun thePlayersAddressStopsWorkingWhenTheTunnelDrops() {
        var allowed = true
        session().use { session ->
            WindowsVpnMedia.open("http://media.example.test/clip.ts", emptyMap(), null, session, {
                if (!allowed) throw IOException("changed")
            }).use { relay ->
                val address = URI(relay.url)
                assertEquals("127.0.0.1", address.host)
                assertFalse(relay.url.contains("example"))
                assertEquals(200, status(relay.url))
                allowed = false
                assertTrue(status(relay.url) >= 400)
                allowed = true
                val before = requests.size
                session.close()
                assertTrue(status(relay.url) >= 400)
                assertEquals(before, requests.size)
            }
        }
    }

    @Test fun addressesOnThisComputerAreRefused() {
        session().use { session ->
            for (url in listOf("http://127.0.0.1/a", "http://localhost/a", "http://[::1]/a", "http://0.0.0.0/a", "http://user:pass@example.test/a")) {
                assertFailsWith<IOException>(url) { WindowsVpnMedia.open(url, emptyMap(), null, session, {}) }
            }
        }
        assertEquals(0, requests.size)
    }

    @Test fun turningTheVpnOnRetiresDirectPlaybackAndRefusesWhatItCannotCover() {
        val before = WindowsPlaybackVpn.current()
        try {
            WindowsPlaybackVpn.setMode(ProtectionMode.OFF)
            val direct = WindowsPlaybackVpn.current()
            assertFalse(WindowsPlaybackVpn.requiresRelay(direct, "https://example.invalid/a"))
            WindowsPlaybackVpn.setMode(ProtectionMode.HTTP_HTTPS)
            val ticket = WindowsPlaybackVpn.current()
            assertFailsWith<IOException> { WindowsPlaybackVpn.requireCurrent(direct) }
            assertTrue(WindowsPlaybackVpn.requiresRelay(ticket, "https://example.invalid/a"))
            // No profile is saved for this test, so nothing may play at all.
            assertFailsWith<IOException> { runBlocking { prepareWindowsMedia(ticket, "https://example.invalid/a", emptyMap(), null) } }
            assertFailsWith<Exception> { runBlocking { P2pStreamingEngine.startStream(P2pStreamRequest("a".repeat(40), null)) } }
            assertFalse(ExternalPlayerPlatform.canHandOff(ExternalPlayerPlaybackRequest("https://example.invalid/a", "Example")))
        } finally {
            WindowsPlaybackVpn.setMode(before.mode, before.includeProviderData, before.includeAppWeb)
        }
    }

    private fun status(url: String): Int = HttpClient.newHttpClient()
        .send(HttpRequest.newBuilder(URI(url)).build(), HttpResponse.BodyHandlers.ofString()).statusCode()
}
