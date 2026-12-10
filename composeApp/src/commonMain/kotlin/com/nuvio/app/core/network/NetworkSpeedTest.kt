package com.nuvio.app.core.network

import io.ktor.client.HttpClient
import io.ktor.client.request.header
import io.ktor.client.request.prepareGet
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsChannel
import io.ktor.client.statement.HttpResponse
import io.ktor.http.URLProtocol
import io.ktor.http.Url
import io.ktor.http.contentLength
import io.ktor.http.isSuccess
import io.ktor.utils.io.readAvailable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.time.Duration
import kotlin.time.TimeSource

internal enum class SpeedTestStage { Latency, Download }
internal data class NetworkSpeedResult(val latencyMs: Long, val downloadMbps: Double)

internal fun speedTestMbps(bytes: Long, elapsed: Duration): Double =
    if (bytes <= 0 || elapsed.inWholeNanoseconds <= 0) 0.0 else bytes * 8_000.0 / elapsed.inWholeNanoseconds

/** HTTP round-trip to Cloudflare and download goodput from Fast.com's Netflix CDN targets. */
internal suspend fun runNetworkSpeedTest(onStage: (SpeedTestStage) -> Unit): NetworkSpeedResult {
    val client = createApiHttpClient()
    try {
        onStage(SpeedTestStage.Latency)
        val latency = List(3) {
            val start = TimeSource.Monotonic.markNow()
            check(withTimeoutOrNull(5_000) {
                client.prepareGet("https://cloudflare.com/cdn-cgi/trace").execute { response ->
                    check(response.status.isSuccess())
                    val firstByte = ByteArray(1)
                    response.bodyAsChannel().readAvailable(firstByte, 0, 1) == 1
                }
            } == true)
            start.elapsedNow().inWholeMilliseconds
        }.average().toLong()

        onStage(SpeedTestStage.Download)
        val targets = checkNotNull(withTimeoutOrNull(15_000) { client.fastTargets() })
        val start = TimeSource.Monotonic.markNow()
        // Parallel CDN streams as in the TV app, bounded to avoid flooding phone connections.
        val bytes = coroutineScope {
            targets.take(4).map { target -> async { client.measureDownload(target) } }.awaitAll().sum()
        }
        check(bytes > 0)
        return NetworkSpeedResult(latency, speedTestMbps(bytes, start.elapsedNow()))
    } finally {
        client.close()
    }
}

private suspend fun HttpClient.fastTargets(): List<String> {
    val html = prepareGet("https://fast.com") { header("User-Agent", "Mozilla/5.0") }.execute { it.boundedText() }
    val script = checkNotNull(Regex("""<script src="(/app[A-Za-z0-9._/-]+\.js)"""").find(html)?.groupValues?.get(1))
    val js = prepareGet("https://fast.com$script") { header("User-Agent", "Mozilla/5.0") }.execute { it.boundedText() }
    val token = checkNotNull(Regex("""token:"([^"]+)"""").find(js)?.groupValues?.get(1))
    val body = prepareGet("https://api.fast.com/netflix/speedtest/v2") {
        header("User-Agent", "Mozilla/5.0")
        parameter("https", "true")
        parameter("token", token)
        parameter("urlCount", 4)
    }.execute { it.boundedText() }
    return Json { ignoreUnknownKeys = true }.decodeFromString<FastTestTargets>(body).targets.map { it.url }
        .filter { value ->
            runCatching { Url(value) }.getOrNull()?.let { url ->
                url.protocol == URLProtocol.HTTPS && url.host.endsWith(".nflxvideo.net", ignoreCase = true)
            } == true
        }.distinct().also { check(it.isNotEmpty()) }
}

private suspend fun HttpResponse.boundedText(): String {
    check(status.isSuccess())
    return readBoundedResponseBody(bodyAsChannel(), contentLength(), maxBytes = 2 * 1024 * 1024)
}

private suspend fun HttpClient.measureDownload(target: String): Long {
    var bytes = 0L
    try {
        withTimeoutOrNull(10_000) {
            prepareGet(target).execute { response ->
                check(response.status.isSuccess())
                val channel = response.bodyAsChannel()
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val count = channel.readAvailable(buffer, 0, buffer.size)
                    if (count < 0) break
                    bytes += count
                }
            }
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        // Other targets can still contribute; the caller reports an error if none do.
    }
    return bytes
}

@Serializable private data class FastTestTargets(val targets: List<FastTestTarget>)
@Serializable private data class FastTestTarget(val url: String)
