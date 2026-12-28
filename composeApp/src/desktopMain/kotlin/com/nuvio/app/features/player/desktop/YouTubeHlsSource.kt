package com.nuvio.app.features.player.desktop

import androidx.compose.runtime.staticCompositionLocalOf
import com.nuvio.app.features.player.languageMatchesPreference
import java.io.IOException
import java.net.URI
import java.util.Base64
import java.util.concurrent.TimeUnit
import okhttp3.Headers.Companion.toHeaders
import okhttp3.OkHttpClient
import okhttp3.Request

/** The picture quality the viewer asked for: 0 is the best there is, [codec] "auto" or avc, vp9, av1. */
internal data class YouTubeQuality(val height: Int = 0, val codec: String = "auto")

internal val LocalYouTubeQuality = staticCompositionLocalOf { YouTubeQuality() }

internal fun isYouTubeHlsMaster(url: String): Boolean = runCatching { URI(url) }.getOrNull()?.let {
    it.host.orEmpty().endsWith(".googlevideo.com") && it.path.orEmpty().startsWith("/api/manifest/hls_variant/")
} == true

/**
 * What the player opens for a YouTube HLS master playlist: one picture and its sound, with the other
 * languages listed but not loaded until chosen.
 *
 * Handing FFmpeg the master itself opens every quality of every dub (10-25 s), starts on whichever
 * dub is listed first, and stalls the picture when the sound track changes.
 */
internal data class YouTubeHlsChoice(val video: Variant, val sound: List<Sound>) {
    data class Variant(
        val url: String, val quality: Int, val fps: Double, val bandwidth: Long, val codecs: String, val soundGroup: String,
    ) {
        val family = when {
            codecs.contains("avc", true) -> "avc"
            codecs.contains("vp9", true) || codecs.contains("vp09", true) -> "vp9"
            codecs.contains("av01", true) -> "av1"
            else -> ""
        }
    }

    data class Sound(val url: String, val language: String, val original: Boolean)
}

/** [languages] is most wanted first; without a match the video's own language plays. Null: nothing to choose from. */
internal fun chooseYouTubeHls(
    master: String,
    masterUrl: String,
    quality: YouTubeQuality,
    languages: (original: String?) -> List<String>,
): YouTubeHlsChoice? {
    val lines = master.lines().map(String::trim).filter(String::isNotEmpty)
    val variants = lines.mapIndexedNotNull { index, line ->
        if (!line.startsWith("#EXT-X-STREAM-INF:")) return@mapIndexedNotNull null
        val url = lines.getOrNull(index + 1)?.takeUnless { it.startsWith("#") } ?: return@mapIndexedNotNull null
        val values = hlsAttributes(line)
        val size = values["RESOLUTION"].orEmpty().split('x').mapNotNull(String::toIntOrNull)
        if (size.size != 2) return@mapIndexedNotNull null
        YouTubeHlsChoice.Variant(
            // An upright video's quality is its width.
            url = resolve(masterUrl, url), quality = size.min(),
            fps = values["FRAME-RATE"]?.toDoubleOrNull() ?: 0.0, bandwidth = values["BANDWIDTH"]?.toLongOrNull() ?: 0L,
            codecs = values["CODECS"].orEmpty(), soundGroup = values["AUDIO"].orEmpty(),
        )
    }
    val allowed = variants.filter { it.family == quality.codec }.ifEmpty { variants }
    val shown = if (quality.height <= 0) allowed.maxOfOrNull { it.quality }
        else allowed.filter { it.quality <= quality.height }.maxOfOrNull { it.quality } ?: allowed.minOfOrNull { it.quality }
    val video = allowed.filter { it.quality == shown }.maxWithOrNull(
        compareBy<YouTubeHlsChoice.Variant> { it.fps }.thenBy { it.family == "avc" }.thenBy { it.bandwidth },
    ) ?: return null
    val sound = lines.filter { it.startsWith("#EXT-X-MEDIA:") }.map(::hlsAttributes)
        .filter { it["TYPE"] == "AUDIO" && it["GROUP-ID"] == video.soundGroup && !it["URI"].isNullOrBlank() }
        .map {
            YouTubeHlsChoice.Sound(
                url = resolve(masterUrl, it.getValue("URI")), language = it["LANGUAGE"].orEmpty(),
                original = it["YT-EXT-XTAGS"].isOriginalSound() || it["NAME"].orEmpty().endsWith("original", true),
            )
        }
    // The sound is separate but not listed: leave it to the player.
    if (video.soundGroup.isNotEmpty() && sound.isEmpty()) return null
    val original = sound.firstOrNull { it.original }
    val first = languages(original?.language?.takeIf(String::isNotBlank)).firstNotNullOfOrNull { wanted ->
        // Of two that both fit (en-US, en-GB), the video's own.
        sound.filter { languageMatchesPreference(it.language, wanted) }.maxByOrNull { it.original }
    } ?: original ?: sound.firstOrNull()
    return YouTubeHlsChoice(video, listOfNotNull(first) + sound.filter { it !== first })
}

/** The mpv source for [choice], whose picture playlist is [videoPlaylist]; null for a live one. */
internal fun youTubeHlsEdl(choice: YouTubeHlsChoice, videoPlaylist: String): String? {
    if ("#EXT-X-ENDLIST" !in videoPlaylist) return null
    val source = StringBuilder("edl://!no_chapters;")
    source.append(segmentedMp4(choice.video.url, videoPlaylist) ?: "!no_clip;${choice.video.url.edlValue()}")
    choice.sound.forEachIndexed { index, sound ->
        source.append(";!new_stream;!no_clip;!no_chapters;")
        if (index > 0) source.append("!delay_open,media_type=audio,codec=aac;")
        val language = sound.language.takeIf(String::isNotBlank)?.let { ",lang=${it.edlValue()}" }.orEmpty()
        source.append("!track_meta$language${if (index == 0) ",flags=default" else ""};")
        source.append(sound.url.edlValue())
    }
    return source.toString()
}

/**
 * Above 1080p the picture comes in MP4 pieces. FFmpeg's HLS reader returns damaged video after any
 * jump in those, so mpv's own reader for such pieces takes them.
 */
private fun segmentedMp4(playlistUrl: String, playlist: String): String? {
    val lines = playlist.lines().map(String::trim).filter(String::isNotEmpty)
    val map = lines.filter { it.startsWith("#EXT-X-MAP:") }.map(::hlsAttributes).singleOrNull() ?: return null
    if ("BYTERANGE" in map || lines.any { it.startsWith("#EXT-X-BYTERANGE") || it.startsWith("#EXT-X-KEY") ||
            it.startsWith("#EXT-X-DISCONTINUITY") }) return null
    val init = map["URI"]?.takeIf(String::isNotBlank) ?: return null
    var length: Double? = null
    val pieces = lines.mapNotNull { line ->
        if (line.startsWith("#EXTINF:")) length = line.substringAfter(':').substringBefore(',').toDoubleOrNull()
        if (line.startsWith("#")) return@mapNotNull null
        val seconds = length ?: return null
        length = null
        "${resolve(playlistUrl, line).edlValue()},length=$seconds"
    }
    if (pieces.isEmpty()) return null
    return "!mp4_dash,init=${resolve(playlistUrl, init).edlValue()};" + pieces.joinToString(";")
}

private val hlsClient by lazy {
    OkHttpClient.Builder().connectTimeout(10, TimeUnit.SECONDS).readTimeout(20, TimeUnit.SECONDS).build()
}

/**
 * Reads the playlists at [masterUrl], which behind the VPN is the tunnel's loopback address, as are
 * the addresses inside. Blocking. Null leaves the player with the master playlist itself.
 */
internal fun openYouTubeHls(
    masterUrl: String,
    headers: Map<String, String>,
    quality: YouTubeQuality,
    languages: (original: String?) -> List<String>,
): String? {
    fun read(url: String): String = hlsClient.newCall(Request.Builder().url(url).headers(headers.toHeaders()).build())
        .execute().use { reply ->
            if (!reply.isSuccessful) throw IOException("The video's playlist answered ${reply.code}.")
            reply.body.string()
        }
    val choice = chooseYouTubeHls(read(masterUrl), masterUrl, quality, languages) ?: return null
    return youTubeHlsEdl(choice, read(choice.video.url))
}

private val HLS_ATTRIBUTE = Regex("""([A-Z0-9-]+)=("[^"]*"|[^,]*)""")

private fun hlsAttributes(line: String): Map<String, String> =
    HLS_ATTRIBUTE.findAll(line.substringAfter(':')).associate { it.groupValues[1] to it.groupValues[2].removeSurrounding("\"") }

private fun resolve(base: String, url: String): String = if ("://" in url) url else URI(base).resolve(url).toString()

/** YouTube's own mark for the language a video was made in: a small packed list with "acont" = "original". */
private fun String?.isOriginalSound(): Boolean = !isNullOrBlank() && runCatching {
    "original" in Base64.getUrlDecoder().decode(this).decodeToString()
}.getOrDefault(false)
