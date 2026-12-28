/*
 * Copyright (C) 2026 ghbarker
 * Originally developed for Nuvio + IPTV
 * https://github.com/ghbarker/NuvioPlusIPTV-Desktop
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.nuvio.app.tv

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asComposeImageBitmap
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.nuvio.app.features.player.desktop.DesktopMediaRelay
import com.nuvio.app.features.trailer.InAppYouTubeExtractor
import com.nuvio.app.features.vpn.WindowsPlaybackVpn
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.Call
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Image
import java.nio.file.Files
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

private val previewDecoder = Mutex()
internal fun nuTubePreviewUrl(raw: String) = raw.toHttpUrlOrNull()?.takeIf {
    it.isHttps && it.username.isEmpty() && it.password.isEmpty() &&
        (it.host == "googlevideo.com" || it.host.endsWith(".googlevideo.com"))
}

/** Draws sixteen small frames from the first eight seconds into one picture, with the player's own libmpv. */
private suspend fun renderSheet(
    mpv: LibMpv, source: String, folder: java.nio.file.Path, allowed: () -> Boolean,
): Boolean {
    val player = mpv.mpv_create() ?: return false
    try {
        val options = mapOf(
            "config" to "no", "terminal" to "no", "load-scripts" to "no", "ytdl" to "no", "osc" to "no",
            "input-default-bindings" to "no", "audio" to "no", "sid" to "no", "hwdec" to "no",
            "vo" to "image", "vo-image-format" to "jpg", "vo-image-outdir" to folder.toString(),
            "end" to "8", "frames" to "1", "untimed" to "yes", "demuxer-lavf-o" to "http_proxy=",
            "vf" to "lavfi=[fps=2,scale=240:136:force_original_aspect_ratio=decrease," +
                "pad=240:136:(ow-iw)/2:(oh-ih)/2,setsar=1,tile=4x4]",
        )
        options.forEach { (name, value) -> mpv.mpv_set_option_string(player, name, value) }
        if (mpv.mpv_initialize(player) < 0) return false
        if (mpv.mpv_command(player, arrayOf("loadfile", source, null)) < 0) return false
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(30)
        while (System.nanoTime() < deadline) {
            currentCoroutineContext().ensureActive()
            if (!allowed()) return false
            when (mpv.mpv_wait_event(player, 0.2)?.getInt(0)) {
                LibMpv.EVENT_SHUTDOWN, LibMpv.EVENT_END_FILE -> return true
            }
        }
        return false
    } finally {
        mpv.mpv_terminate_destroy(player)
    }
}

/** Short silent previews are decoded only after focus settles. No provider URLs reach mpv. */
private suspend fun loadPreview(id: String, ticket: WindowsPlaybackVpn.Ticket): ImageBitmap? =
    withContext(Dispatchers.IO) {
        previewDecoder.withLock {
            val mpv = LibMpv.instance ?: return@withLock null
            if (!id.matches(Regex("[A-Za-z0-9_-]{11}"))) return@withLock null
            var lease: WindowsPlaybackVpn.Lease? = null
            var relay: DesktopMediaRelay? = null
            var folder: java.nio.file.Path? = null
            try {
                WindowsPlaybackVpn.requireCurrent(ticket)
                if (ticket.enabled) lease = WindowsPlaybackVpn.acquire(ticket)
                val source = InAppYouTubeExtractor().extractProgressiveDownload(
                    "https://www.youtube.com/watch?v=$id", 360
                ) ?: return@withLock null
                val url = nuTubePreviewUrl(source.videoUrl) ?: return@withLock null
                val base = OkHttpClient.Builder().followRedirects(false).retryOnConnectionFailure(false)
                    .readTimeout(20, TimeUnit.SECONDS).build()
                val client = lease?.session?.protect(base) ?: base
                val transport = Call.Factory { request ->
                    client.newCall(request.newBuilder().header("Referer", "https://www.youtube.com/").build())
                }
                relay = DesktopMediaRelay.open(url.toString(), transport, { candidate ->
                    WindowsPlaybackVpn.requireCurrent(ticket)
                    check(candidate.host == url.host && candidate.isHttps)
                })
                folder = Files.createTempDirectory("nuvio-preview-")
                if (!renderSheet(mpv, relay.url, folder) { WindowsPlaybackVpn.isCurrent(ticket) }) return@withLock null
                val sheet = folder.resolve("00000001.jpg")
                if (!Files.isRegularFile(sheet) || Files.size(sheet) > 2_000_000) return@withLock null
                Image.makeFromEncoded(Files.readAllBytes(sheet)).use {
                    check(it.width == 960 && it.height == 544)
                    Bitmap.makeFromImage(it).asComposeImageBitmap()
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            } finally {
                relay?.close()
                lease?.close()
                folder?.let { dir ->
                    runCatching { Files.deleteIfExists(dir.resolve("00000001.jpg")); Files.deleteIfExists(dir) }
                }
            }
        }
    }

@Composable
internal fun NuTubeCardPreview(id: String, active: Boolean) {
    val ticket by WindowsPlaybackVpn.changes.collectAsState()
    var sheet by remember(id, ticket) { mutableStateOf<ImageBitmap?>(null) }
    var frame by remember(id, ticket) { mutableIntStateOf(0) }
    LaunchedEffect(id, active, ticket) {
        sheet = null
        frame = 0
        if (!active) return@LaunchedEffect
        delay(1500)
        sheet = loadPreview(id, ticket) ?: return@LaunchedEffect
        repeat(60) {
            frame = it % 16
            delay(500)
        }
        sheet = null
    }
    val image = sheet ?: return
    Canvas(Modifier.fillMaxSize()) {
        drawImage(image, srcOffset = IntOffset((frame % 4) * 240, (frame / 4) * 136),
            srcSize = IntSize(240, 136), dstOffset = IntOffset.Zero,
            dstSize = IntSize(size.width.roundToInt().coerceAtLeast(1), size.height.roundToInt().coerceAtLeast(1)))
    }
}
