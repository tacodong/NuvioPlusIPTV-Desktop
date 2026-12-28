package com.nuvio.app.features.player.desktop

import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.util.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class YouTubeHlsSourceTest {
    private val master = "https://manifest.googlevideo.com/api/manifest/hls_variant/id/abc/file/index.m3u8"
    private fun tags(kind: String) = Base64.getUrlEncoder().withoutPadding().encodeToString("\n\u0005acont\u0012$kind".toByteArray())
    private fun sound(group: String, language: String, kind: String = "dubbed-auto") =
        "#EXT-X-MEDIA:URI=\"https://a.test/$group/$language.m3u8\",TYPE=AUDIO,GROUP-ID=\"$group\",LANGUAGE=\"$language\"," +
            "NAME=\"$language\",YT-EXT-XTAGS=\"${tags(kind)}\",DEFAULT=NO,AUTOSELECT=YES"
    private fun picture(size: String, codec: String, bandwidth: Int, group: String = "234", fps: Int = 30) =
        "#EXT-X-STREAM-INF:BANDWIDTH=$bandwidth,CODECS=\"$codec,mp4a.40.2\",RESOLUTION=$size,FRAME-RATE=$fps,AUDIO=\"$group\"\n" +
            "https://v.test/$size-$codec-$fps.m3u8"
    private val dubbed = (listOf("#EXTM3U") + listOf("233", "234").flatMap { group ->
        listOf(sound(group, "ar"), sound(group, "de-DE"), sound(group, "fr-FR"), sound(group, "en-US", "original"))
    } + listOf(
        picture("426x240", "avc1.4D4015", 300, "233"), picture("1280x720", "avc1.4D401F", 1500),
        picture("1920x1080", "avc1.640028", 4600), picture("1920x1080", "vp09.00.40.08", 9000),
        picture("3840x2160", "vp09.00.50.08", 18000),
    )).joinToString("\n")

    private fun choose(vararg languages: String, quality: YouTubeQuality = YouTubeQuality(), text: String = dubbed) =
        assertNotNull(chooseYouTubeHls(text, master, quality) { languages.toList() })

    @Test fun thePreferredLanguagePlaysFirstAndTheOthersStayAvailable() {
        val choice = choose("fr", "en")
        assertEquals(listOf("fr-FR", "ar", "de-DE", "en-US"), choice.sound.map { it.language })
        assertTrue(choice.sound.all { "/234/" in it.url }, "each language once, in the picture's own sound quality")
    }

    @Test fun withoutAPreferredDubTheVideosOwnLanguagePlays() {
        assertEquals("en-US", choose("ja").sound.first().language)
        assertEquals("en-US", choose().sound.first().language)
        var asked: String? = null
        chooseYouTubeHls(dubbed, master, YouTubeQuality()) { asked = it; emptyList() }
        assertEquals("en-US", asked)
    }

    @Test fun theChosenQualityAndFormatAreUsed() {
        assertEquals("https://v.test/3840x2160-vp09.00.50.08-30.m3u8", choose().video.url)
        assertEquals(720, choose(quality = YouTubeQuality(720)).video.quality)
        assertEquals("avc", choose(quality = YouTubeQuality(1080)).video.family, "the safer format when both are there")
        assertEquals("vp9", choose(quality = YouTubeQuality(1080, "vp9")).video.family)
        assertEquals(1080, choose(quality = YouTubeQuality(0, "avc")).video.quality)
        assertEquals(240, choose(quality = YouTubeQuality(144)).video.quality)
        val upright = "#EXTM3U\n" + sound("234", "en") + "\n" + picture("1080x1920", "avc1", 5) + "\n" + picture("720x1280", "avc1", 3)
        assertEquals(720, choose(quality = YouTubeQuality(720), text = upright).video.quality)
        val smooth = "#EXTM3U\n" + sound("234", "en") + "\n" + picture("1920x1080", "avc1", 5) + "\n" + picture("1920x1080", "vp09", 3, fps = 60)
        assertEquals(60.0, choose(text = smooth).video.fps)
    }

    @Test fun onlyTheFirstLanguageOpensAtOnce() {
        val choice = choose("en", quality = YouTubeQuality(1080))
        val edl = assertNotNull(youTubeHlsEdl(choice, "#EXTM3U\n#EXTINF:5,\nhttps://v.test/1.ts\n#EXT-X-ENDLIST"))
        val streams = edl.split(";!new_stream;")
        assertEquals(5, streams.size)
        assertEquals("edl://!no_chapters;!no_clip;%${choice.video.url.length}%${choice.video.url}", streams[0])
        assertFalse("!delay_open" in streams[1])
        assertTrue("lang=%5%en-US,flags=default" in streams[1])
        assertTrue(streams.drop(2).all { "!delay_open,media_type=audio" in it && "flags=default" !in it })
    }

    @Test fun piecesOfMp4GoToThePlayersOwnReader() {
        val playlist = "#EXTM3U\n#EXT-X-PLAYLIST-TYPE:VOD\n#EXT-X-MAP:URI=\"https://v.test/init.mp4\"\n" +
            "#EXTINF:3.567,\nhttps://v.test/a;1.mp4\n#EXTINF:5.166,\n/b.mp4\n"
        val edl = assertNotNull(youTubeHlsEdl(choose("en"), "$playlist#EXT-X-ENDLIST"))
        assertTrue(edl.startsWith("edl://!no_chapters;!mp4_dash,init=%23%https://v.test/init.mp4;" +
            "%22%https://v.test/a;1.mp4,length=3.567;%20%https://v.test/b.mp4,length=5.166;!new_stream;"), edl.take(260))
        assertNull(youTubeHlsEdl(choose("en"), playlist), "a live video keeps its own playlist")
    }

    @Test fun onlyYouTubesMasterPlaylistsAreTaken() {
        assertTrue(isYouTubeHlsMaster(master))
        assertFalse(isYouTubeHlsMaster("https://googlevideo.com.example/api/manifest/hls_variant/x.m3u8"))
        assertFalse(isYouTubeHlsMaster("https://manifest.googlevideo.com/api/manifest/hls_playlist/x.m3u8"))
        assertFalse(isYouTubeHlsMaster("https://rr1.googlevideo.com/videoplayback?itag=22"))
        assertNull(chooseYouTubeHls("#EXTM3U\n#EXTINF:4,\na.ts", master, YouTubeQuality()) { emptyList() })
    }

    /** Behind the VPN the master is a loopback address: nothing else may be asked for. */
    @Test fun everythingIsReadFromTheAddressGiven() {
        val asked = java.util.concurrent.CopyOnWriteArrayList<String>()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange ->
            asked += exchange.requestURI.path
            val body = when (exchange.requestURI.path) {
                "/t/master.m3u8" -> "#EXTM3U\n#EXT-X-MEDIA:URI=\"en.m3u8\",TYPE=AUDIO,GROUP-ID=\"1\",LANGUAGE=\"en\"\n" +
                    "#EXT-X-STREAM-INF:BANDWIDTH=1,CODECS=\"avc1\",RESOLUTION=640x360,AUDIO=\"1\"\nvideo.m3u8"
                else -> "#EXTM3U\n#EXTINF:5,\n1.ts\n#EXT-X-ENDLIST"
            }.toByteArray()
            exchange.sendResponseHeaders(200, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        server.start()
        try {
            val base = "http://127.0.0.1:${server.address.port}/t"
            val edl = assertNotNull(openYouTubeHls("$base/master.m3u8", emptyMap(), YouTubeQuality()) { listOf("en") })
            assertEquals(listOf("/t/master.m3u8", "/t/video.m3u8"), asked.toList())
            assertEquals(listOf(base, base), Regex("https?://127[^;]*/t").findAll(edl).map { it.value }.toList())
        } finally {
            server.stop(0)
        }
    }
}
