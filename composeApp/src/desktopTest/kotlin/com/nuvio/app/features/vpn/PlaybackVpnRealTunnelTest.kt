package com.nuvio.app.features.vpn

import com.nuvio.app.tv.LibMpv
import com.nuvio.vpn.core.ProtectionMode
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Assume.assumeTrue
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Plays real video with the app's own libmpv through the packaged tunnel helper, then drops the tunnel.
 * Needs a test peer: `vpn-android/ci/test-desktop-player.sh` starts one and sets these variables.
 */
class PlaybackVpnRealTunnelTest {
    @Test fun videoPlaysThroughTheTunnelAndStopsWithIt() {
        val helper = System.getenv("NUVIO_VPN_TEST_HELPER")
        val profile = System.getenv("NUVIO_VPN_TEST_PROFILE")
        val media = System.getenv("NUVIO_VPN_TEST_MEDIA")
        assumeTrue(helper != null && profile != null && media != null)
        val mpv = checkNotNull(LibMpv.instance) { "libmpv is missing" }
        WindowsVpnSession.start(Path.of(helper), Files.readString(Path.of(profile)), ProtectionMode.HTTP_HTTPS).use { session ->
            WindowsVpnMedia.open(media, emptyMap(), null, session, {}).use { relay ->
                val player = checkNotNull(mpv.mpv_create())
                try {
                    mapOf("config" to "no", "terminal" to "no", "vo" to "null", "ao" to "null", "ytdl" to "no",
                        // Little read-ahead, so that playback soon needs the tunnel again.
                        "demuxer-max-bytes" to "300KiB", "demuxer-readahead-secs" to "1", "cache-secs" to "1",
                        "stream-buffer-size" to "64KiB", "network-timeout" to "5",
                    ).forEach { (name, value) -> mpv.mpv_set_option_string(player, name, value) }
                    check(mpv.mpv_initialize(player) >= 0)
                    check(mpv.mpv_command(player, arrayOf("loadfile", relay.url, null)) >= 0)
                    fun seconds(name: String): Double = mpv.mpv_get_property_string(player, name)?.let {
                        try { it.getString(0).toDoubleOrNull() } finally { mpv.mpv_free(it) }
                    } ?: -1.0
                    fun position() = seconds("time-pos")
                    fun waitUntil(seconds: Int, done: () -> Boolean): Boolean {
                        val end = System.nanoTime() + seconds * 1_000_000_000L
                        while (System.nanoTime() < end) { if (done()) return true; Thread.sleep(100) }
                        return false
                    }
                    assertTrue(waitUntil(20) { position() > 3.0 }, "video did not play: ${relay.summary()}")
                    assertTrue(remoteConnections().isEmpty(), "direct connections: ${remoteConnections()}")

                    val drop = Request.Builder().url(media.substringBeforeLast('/') + "/drop").build()
                    session.protect(OkHttpClient()).newCall(drop).execute().close()
                    val dropped = position()
                    val length = seconds("duration")
                    // What had already arrived still plays. Then it has to stop, well before the end of the video.
                    val seen = mutableSetOf<String>()
                    var last = dropped
                    var moved = System.nanoTime()
                    val stopped = waitUntil(50) {
                        seen += remoteConnections()
                        val now = position()
                        if (now > last) { last = now; moved = System.nanoTime() }
                        now < 0 || System.nanoTime() - moved > 5_000_000_000L
                    }
                    println("VPN player check: played to $dropped s, tunnel dropped, stopped at $last s of $length s, direct connections $seen")
                    assertTrue(stopped && last < length - 5, "video went on without the tunnel, from $dropped to $last of $length")
                    assertTrue(seen.isEmpty(), "direct connections after the tunnel dropped: $seen")
                } finally { mpv.mpv_terminate_destroy(player) }
            }
        }
    }

    /** This process's connections to anything other than this computer. */
    private fun remoteConnections(): Set<String> {
        val process = ProcessBuilder("lsof", "-nP", "-a", "-p", ProcessHandle.current().pid().toString(), "-i", "-Fn").start()
        return process.inputStream.bufferedReader().readLines().filter { it.startsWith("n") && "->" in it }
            .map { it.substringAfter("->") }.filterNot { it.startsWith("127.0.0.1:") || it.startsWith("[::1]:") }.toSet()
    }
}
