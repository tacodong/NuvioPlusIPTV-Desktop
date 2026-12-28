package com.nuvio.app.features.livetv.record

import com.nuvio.app.features.livetv.data.ForkDns
import com.nuvio.app.features.livetv.stalker.StalkerMediaPolicy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Request
import okhttp3.Response
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.WeakHashMap
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext

internal object DesktopRecordingHttp {
    private val http by lazy {
        com.nuvio.app.features.addons.desktopHttpClient.newBuilder()
            .dns(ForkDns.provider).connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS).callTimeout(0, TimeUnit.SECONDS)
            .followRedirects(true).followSslRedirects(true)
            // A recording is playback too: with the VPN on it is made through the tunnel or not at all.
            .addInterceptor(com.nuvio.app.features.vpn.playbackSourceVpn()).build()
    }

    private fun calls(policy: StalkerMediaPolicy): Call.Factory {
        // The portal's per-redirect checks below do not run inside the tunnel.
        if (com.nuvio.app.features.vpn.WindowsPlaybackVpn.current().enabled) throw IOException("Portal recordings are not supported through the playback VPN")
        (policy.platformTransport.value as? Call.Factory)?.let { return it }
        val secure = WeakHashMap<Call, Boolean>()
        val client = http.newBuilder().dns(ForkDns.provider).addNetworkInterceptor { chain ->
            val request = chain.request()
            synchronized(secure) {
                if (request.url.isHttps) secure[chain.call()] = true
                else if (secure[chain.call()] == true) throw IOException("A Stalker media redirect cannot downgrade HTTPS")
            }
            val headers = try { policy.headersFor(request.url.toString()) }
            catch (_: Exception) { throw IOException("The Stalker source changed; reopen the stream") }
            val safe = request.newBuilder().header("User-Agent", "Mozilla/5.0 (QtEmbedded; U; Linux; C) AppleWebKit/533.3 (KHTML, like Gecko) MAG250 stbapp ver: 2 rev: 250 Safari/533.3")
            listOf("Authorization", "Cookie", "SN", "X-User-Agent", "Origin", "Referer").forEach(safe::removeHeader)
            headers.forEach { (name, value) -> safe.header(name, value) }
            chain.proceed(safe.build())
        }.build()
        return if (policy.platformTransport.compareAndSet(null, client)) client else policy.platformTransport.value as Call.Factory
    }

    @OptIn(kotlinx.coroutines.InternalCoroutinesApi::class)
    private suspend fun <T> get(url: String, headers: Map<String, String>, policy: StalkerMediaPolicy?,
        stop: (() -> Boolean)? = null, read: (Response) -> T): T? = withContext(Dispatchers.IO) {
        coroutineScope {
            val request = Request.Builder().url(url).apply {
                headers.forEach { (k, v) -> if (k.isNotBlank() && v.isNotBlank()) header(k, v) }
            }.build()
            val call = (policy?.let(::calls) ?: http).newCall(request)
            val cancellation = coroutineContext[Job]?.invokeOnCompletion(onCancelling = true, invokeImmediately = true) {
                if (it != null) call.cancel()
            }
            val stopped = AtomicBoolean(false)
            val stopWatcher = stop?.let { requested ->
                launch {
                    while (!requested()) delay(250)
                    stopped.set(true)
                    call.cancel()
                }
            }
            try {
                call.execute().use { response ->
                    if (!response.isSuccessful) throw RecordingHttpError(response.code)
                    read(response)
                }
            } catch (failure: IOException) {
                coroutineContext.ensureActive()
                if (stopped.get()) return@coroutineScope null
                val message = when (failure) {
                    is UnknownHostException -> "Couldn't find the provider's server"
                    is SocketTimeoutException -> "The provider stopped sending (timeout)"
                    is ConnectException -> "Couldn't connect to the provider's server"
                    else -> "The recording connection could not be opened"
                }
                throw IllegalStateException(message, failure)
            } finally { stopWatcher?.cancel(); cancellation?.dispose() }
        }
    }

    suspend fun download(url: String, headers: Map<String, String>, target: () -> File, append: Boolean,
        shouldStop: () -> Boolean, policy: StalkerMediaPolicy?, onProgress: (Long) -> Unit) {
        if (shouldStop()) return
        get(url, headers, policy, stop = shouldStop) { response ->
            val body = response.body ?: error("Empty response")
            // Inspect the same response as Android's recorder so the shared HLS fallback can reuse it.
            val source = body.source()
            // Inspect the response being saved, not another HEAD/GET. Peeking leaves the
            // binary prefix in the same source for the ordinary stream copy below.
            source.request(512)
            val bytes = source.buffer.clone().readByteArray(minOf(source.buffer.size, 512L))
            val prefix = bytes.toString(Charsets.UTF_8).removePrefix("\uFEFF").trimStart()
            val type = body.contentType()?.toString()?.substringBefore(';')?.lowercase().orEmpty()
            val binary = (bytes.size > 376 && listOf(0, 188, 376).all { bytes[it] == 0x47.toByte() }) ||
                (bytes.size >= 8 && bytes.copyOfRange(4, 8).toString(Charsets.US_ASCII) in setOf("ftyp", "styp")) ||
                (bytes.size >= 4 && bytes.take(4) == listOf(0x1a, 0x45, 0xdf, 0xa3).map { it.toByte() })
            val hlsHint = type in HLS_TYPES ||
                response.request.url.encodedPath.endsWith(".m3u8", ignoreCase = true)
            if (!binary && prefix.startsWith("#EXTM3U")) {
                if (source.request(MAX_PLAYLIST_BYTES + 1)) throw RecordingContentError("The provider's HLS playlist is too large")
                val text = source.readUtf8().removePrefix("\uFEFF").trimStart()
                if (!text.startsWith("#EXTM3U")) throw RecordingContentError("The provider returned an invalid HLS playlist")
                throw RecordingHlsResponse(text, response.request.url.toString())
            }
            val text = prefix.none { it == '\uFFFD' || (it.code < 32 && !it.isWhitespace()) }
            val jsonStart = prefix.drop(1).trimStart().firstOrNull()
            val json = (prefix.startsWith("{") && jsonStart in listOf('"', '}')) ||
                (prefix.startsWith("[") && jsonStart in listOf('"', '{', '[', ']'))
            if (!binary && text && (hlsHint || type == "text/html" || type == "application/json" || type == "text/json" ||
                prefix.startsWith("<!doctype html", ignoreCase = true) || prefix.startsWith("<html", ignoreCase = true) || json)) {
                throw RecordingContentError(if (hlsHint) "The provider returned an invalid HLS playlist"
                    else "The provider returned an error page instead of video")
            }
            if (shouldStop()) return@get
            val file = target()
            var total = if (append) file.length() else 0L
            val input = body.byteStream()
            FileOutputStream(file, append).buffered(256 * 1024).use { out ->
                val buf = ByteArray(64 * 1024)
                while (!shouldStop()) {
                    val count = input.read(buf)
                    if (count < 0 || shouldStop()) break
                    if (count == 0) continue
                    out.write(buf, 0, count)
                    total += count
                    onProgress(total)
                }
            }
        }
    }

    suspend fun fetch(url: String, headers: Map<String, String>, policy: StalkerMediaPolicy?): Pair<String, String> =
        get(url, headers, policy) { response ->
            val body = response.body ?: error("Empty response")
            if (body.source().request(MAX_PLAYLIST_BYTES + 1)) throw RecordingContentError("The provider's HLS playlist is too large")
            body.string() to response.request.url.toString()
        } ?: error("Empty response")

    private const val MAX_PLAYLIST_BYTES = 1024L * 1024
    private val HLS_TYPES = setOf("application/vnd.apple.mpegurl", "application/x-mpegurl", "application/mpegurl",
        "application/m3u8", "audio/mpegurl", "audio/x-mpegurl")
}
