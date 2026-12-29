package com.nuvio.app.features.livetv.sports.probe

import com.nuvio.app.features.player.desktop.DesktopMediaRelay
import java.io.IOException
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import okhttp3.Response
import okhttp3.ResponseBody
import okio.Buffer
import okio.ForwardingSource
import okio.buffer

internal const val DESKTOP_PROBE_MAX_BYTES = 1536L * 1024

/** Counts provider response bytes delivered to the relay, including playlists, keys and ranges.
 * OkHttp/TCP can buffer ahead of the cap; closing the relay cancels those reads as well. */
internal class DesktopProbeInspection(private val maxBytes: Long = DESKTOP_PROBE_MAX_BYTES) : DesktopMediaRelay.Inspection {
    val failure = AtomicReference<SportsProbeResult?>()
    private val remaining = AtomicLong(maxBytes)
    val bytesRead get() = maxBytes - remaining.get()

    override fun response(reply: Response): Response {
        if (!reply.isSuccessful) {
            fail(SportsProbeStatus.UNAVAILABLE, "HTTP ${reply.code}")
            return reply
        }
        val body = reply.body ?: return reply
        val input = object : ForwardingSource(body.source()) {
            override fun read(sink: Buffer, byteCount: Long): Long {
                if (byteCount == 0L) return 0L
                val allowed = remaining.getAndUpdate { (it - byteCount).coerceAtLeast(0L) }.coerceAtMost(byteCount)
                if (allowed == 0L) {
                    fail(SportsProbeStatus.UNVERIFIED, "Check limit reached")
                    throw IOException("Check limit reached")
                }
                var consumed = 0L
                try {
                    return super.read(sink, allowed).also { consumed = it.coerceAtLeast(0L) }
                } finally {
                    remaining.addAndGet(allowed - consumed)
                }
            }
        }.buffer()
        return reply.newBuilder().body(object : ResponseBody() {
            override fun contentLength() = body.contentLength()
            override fun contentType() = body.contentType()
            override fun source() = input
        }).build()
    }

    override fun unsupported() = fail(SportsProbeStatus.UNVERIFIED, SPORTS_PROBE_UNKNOWN_FORMAT)

    // Give libavformat one rendition and one finite media object. Never refresh a live
    // playlist or let the HLS demuxer probe every bitrate/audio/subtitle rendition.
    override fun playlist(text: String): String {
        val lines = text.trimStart('\uFEFF', ' ', '\r', '\n', '\t').lineSequence().map(String::trim).filter(String::isNotEmpty).toList()
        val variants = lines.zipWithNext().filter { (tag, url) -> tag.startsWith("#EXT-X-STREAM-INF:") && !url.startsWith('#') }
        if (variants.isNotEmpty()) {
            val (tag, url) = variants.firstOrNull { (tag) -> "RESOLUTION=" in tag || VIDEO_CODEC.containsMatchIn(tag) }
                ?: variants.firstOrNull { (tag) -> !tag.contains("CODECS=") }
                ?: stop(SportsProbeStatus.UNVERIFIED, "No video track")
            val sessionKey = lines.firstOrNull { it.startsWith("#EXT-X-SESSION-KEY:") }
            if (sessionKey != null) checkKey(sessionKey)
            return "#EXTM3U\n${RENDITION.replace(tag, "")}\n$url\n"
        }
        val kept = mutableListOf("#EXTM3U")
        var sequence = 0L
        var duration: String? = null
        var map: String? = null
        var key: String? = null
        var range: String? = null
        var rangeEnd: Long? = null
        var previousUrl: String? = null
        var gap = false
        var independent = false
        var part: String? = null
        fun media(url: String, extinf: String, byteRange: String?): String {
            key?.let { checkKey(it); kept += it }
            map?.let { kept += it }
            kept += "#EXT-X-MEDIA-SEQUENCE:$sequence"
            kept += extinf
            byteRange?.let { kept += "#EXT-X-BYTERANGE:$it" }
            kept += url
            kept += "#EXT-X-ENDLIST"
            return kept.joinToString("\n", postfix = "\n")
        }
        for (line in lines.drop(1)) when {
            line.startsWith("#EXT-X-VERSION:") || line.startsWith("#EXT-X-TARGETDURATION:") -> kept += line
            line.startsWith("#EXT-X-MEDIA-SEQUENCE:") -> sequence = line.substringAfter(':').toLongOrNull() ?: 0
            line.startsWith("#EXT-X-KEY:") -> key = line
            line.startsWith("#EXT-X-MAP:") -> map = line
            line.startsWith("#EXTINF:") -> duration = line
            line.startsWith("#EXT-X-BYTERANGE:") -> range = line.substringAfter(':')
            line == "#EXT-X-GAP" -> gap = true
            line == "#EXT-X-INDEPENDENT-SEGMENTS" -> independent = true
            line.startsWith("#EXT-X-PART:") && ("INDEPENDENT=YES" in line || independent && part == null) && "GAP=YES" !in line -> {
                if (part == null) part = line
            }
            !line.startsWith('#') && duration != null -> {
                val absolute = range?.let {
                    val length = it.substringBefore('@').toLongOrNull()
                    val offset = it.substringAfter('@', "").toLongOrNull() ?: rangeEnd?.takeIf { line == previousUrl }
                    if (length == null || offset == null) stop(SportsProbeStatus.UNVERIFIED, SPORTS_PROBE_UNKNOWN_FORMAT)
                    rangeEnd = offset + length
                    "$length@$offset"
                }
                if (!gap) return media(line, duration, absolute)
                previousUrl = line
                if (absolute == null) rangeEnd = null
                duration = null
                range = null
                gap = false
                sequence++
            }
        }
        part?.let { line ->
            val url = PART_URI.find(line)?.groupValues?.get(1)
            val seconds = PART_DURATION.find(line)?.groupValues?.get(1)
            val byteRange = PART_RANGE.find(line)?.groupValues?.get(1)
            if (url != null && seconds != null && (byteRange == null || '@' in byteRange)) {
                if (kept.none { it.startsWith("#EXT-X-TARGETDURATION:") }) kept += "#EXT-X-TARGETDURATION:1"
                return media(url, "#EXTINF:$seconds,", byteRange)
            }
        }
        stop(SportsProbeStatus.UNVERIFIED, SPORTS_PROBE_UNKNOWN_FORMAT)
    }

    private fun checkKey(tag: String) {
        val method = tag.substringAfter("METHOD=", "").substringBefore(',')
        val format = tag.substringAfter("KEYFORMAT=", "\"identity\"").substringBefore(',')
        if (method != "NONE" && (method != "AES-128" || format != "\"identity\"")) stop(SportsProbeStatus.PROTECTED)
    }

    private fun fail(status: SportsProbeStatus, detail: String? = null) {
        failure.compareAndSet(null, sportsProbeResult(status, detail))
    }

    private fun stop(status: SportsProbeStatus, detail: String? = null): Nothing {
        fail(status, detail)
        throw IOException("Channel check stopped")
    }

    private companion object {
        val VIDEO_CODEC = Regex("avc[13]|hvc1|hev1|av01|vp09|dvhe|dvh1|mp4v", RegexOption.IGNORE_CASE)
        val RENDITION = Regex(",(?:AUDIO|VIDEO|SUBTITLES|CLOSED-CAPTIONS)=(?:\"[^\"]*\"|[^,]*)")
        val PART_URI = Regex("(?:[:,])URI=\"([^\"]+)\"")
        val PART_DURATION = Regex("(?:[:,])DURATION=([0-9.]+)")
        val PART_RANGE = Regex("(?:[:,])BYTERANGE=\"([^\"]+)\"")
    }
}
