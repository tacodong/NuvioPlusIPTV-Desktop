// Ported from Nuvio + IPTV for Android TV: livetv/mui/MuiCrestMasks.kt (GPL-3.0-only).
package com.nuvio.app.features.livetv.mui

import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.size.Size
import coil3.toBitmap
import androidx.compose.ui.graphics.asComposeImageBitmap
import com.nuvio.app.features.livetv.sports.SportsLogoResolver
import com.nuvio.app.features.livetv.sports.TeamInfo
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest

/*
 * Two masks made from a crest's own pixels, each worked out once on a small 128 x 128 copy, off the main thread, two
 * at a time, and kept on disk:
 *   - the OUTLINE for the Split Ghost card: only the lines of the crest (its edge and the contrast inside it), no solid fill,
 *     so a solid shield still shows its lion, star and border;
 *   - the SHADOW under a crest: the crest's own alpha, blurred, drawn a little lower and tinted black.
 * The working copy is always decoded with allowHardware(false): a hardware bitmap cannot be read pixel by pixel.
 */
internal object CrestMasks {
    class Outline(val bitmap: Bitmap, /** True when the crest has no clean inner lines: only its outer contour, at a low opacity. */ val contourOnly: Boolean)

    private const val N = 128
    private val workers = Semaphore(2)
    private val shadowWorkers = Semaphore(2)
    // Kept in memory as ALPHA_8 (16 KB each instead of 64 KB): every mask is drawn tinted with SrcIn, which uses only the
    // alpha, so the picture is the same and four times as many fit in the same memory (fewer re-reads while scrolling).
    private val outlines = LruCache<String, Outline>(96)
    private val shadows = LruCache<String, Bitmap>(96)

    private fun hash(s: String): String =
        MessageDigest.getInstance("MD5").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }.take(16)

    /** The crest as a readable 128 x 128 ARGB picture, or null. */
    private suspend fun working(ctx: Context, url: String): Bitmap? {
        val req = ImageRequest.Builder(ctx.coil).data(url).size(Size(N, N)).build()
        val img = (SingletonImageLoader.get(ctx.coil).execute(req) as? SuccessResult)?.image ?: return null
        return Bitmap.of(img.toBitmap().asComposeImageBitmap()).scaled(N, N, fit = true)
    }

    // ------------------------------------------------------------------ outline

    suspend fun outline(ctx: Context, url: String): Outline? {
        val key = hash(url)
        outlines.get(key)?.let { return it }
        return workers.withPermit {
            outlines.get(key)?.let { return@withPermit it }
            withContext(Dispatchers.Default) {
                val dir = ctx.cacheDir
                val plain = File(dir, "ghost_outline_$key.png")
                val contour = File(dir, "ghost_outline_${key}_f.png")
                val cached = when { plain.exists() -> plain to false; contour.exists() -> contour to true; else -> null }
                cached?.let { (f, flag) -> Bitmap.read(f)?.let { Outline(it, flag).also { o -> outlines.put(key, o) } } }
                    ?: make(ctx, url, plain, contour)?.also { outlines.put(key, it) }
            }
        }
    }

    private suspend fun make(ctx: Context, url: String, plain: File, contour: File): Outline? {
        val src = working(ctx, url) ?: return null
        val px = src.pixels
        val a = FloatArray(N * N) { (px[it] ushr 24 and 0xFF) / 255f }
        val l = FloatArray(N * N) { i ->
            val c = px[i]
            // Luminance counted where the crest is: a see-through pixel has no contrast of its own.
            (0.299f * (c shr 16 and 0xFF) + 0.587f * (c shr 8 and 0xFF) + 0.114f * (c and 0xFF)) / 255f * a[i]
        }
        // A 3 x 3 Sobel on the alpha (the crest's edge) and on the luminance (the lines inside it).
        val edge = FloatArray(N * N)
        var opaque = 0
        for (i in a.indices) if (a[i] > 0.5f) opaque++
        for (y in 1 until N - 1) for (x in 1 until N - 1) {
            fun sobel(p: FloatArray): Float {
                val i = y * N + x
                val gx = -p[i - N - 1] - 2 * p[i - 1] - p[i + N - 1] + p[i - N + 1] + 2 * p[i + 1] + p[i + N + 1]
                val gy = -p[i - N - 1] - 2 * p[i - N] - p[i - N + 1] + p[i + N - 1] + 2 * p[i + N] + p[i + N + 1]
                return kotlin.math.sqrt(gx * gx + gy * gy) / 4f
            }
            edge[y * N + x] = maxOf(sobel(a), sobel(l) * 0.9f)
        }
        // Thin crisp lines only: strength is kept above a threshold and stretched, nothing is filled.
        val out = IntArray(N * N)
        var lines = 0
        for (i in edge.indices) {
            val e = edge[i]
            if (e > 0.12f) {
                lines++
                out[i] = AColor.argb(((e * 2.2f).coerceIn(0.35f, 1f) * 255).toInt(), 255, 255, 255)
            }
        }
        val ratio = if (opaque > 0) lines.toFloat() / opaque else 0f
        // No clean inner lines (a flat disc, or a photo-like badge full of noise): the outer contour alone.
        val noisy = ratio > 0.45f || ratio < 0.03f
        val bmp = if (!noisy) {
            Bitmap(N, N, out)
        } else {
            val ring = IntArray(N * N)
            for (y in 1 until N - 1) for (x in 1 until N - 1) {
                val i = y * N + x
                var mx = 0f; var mn = 1f
                for (dy in -1..1) for (dx in -1..1) { val v = a[i + dy * N + dx]; if (v > mx) mx = v; if (v < mn) mn = v }
                // dilated alpha minus eroded alpha
                val d = mx - mn
                if (d > 0.2f) ring[i] = AColor.argb((d.coerceIn(0f, 1f) * 255).toInt(), 255, 255, 255)
            }
            Bitmap(N, N, ring)
        }
        runCatching { bmp.write(if (noisy) contour else plain) }
        return Outline(bmp, noisy)
    }

    // ------------------------------------------------------------------ ghost (the crest's own outline)

    /**
     * What the Split Ghost card draws for one half: the crest's own [outline]. (Android TV first looks for a white version
     * of the crest, but no source of those is left there either.) It answers from memory or the small PNG on disk, and
     * otherwise waits for the single background worker ([submit]). Null: nothing to draw.
     */
    suspend fun ghost(ctx: Context, url: String): Outline? = withContext(Dispatchers.Default) {
        outlineCached(ctx, url)?.let { return@withContext it }
        if (cooling(url)) return@withContext null
        submit(ctx, url)
    }

    /** The outline already made (memory, then disk): no network. */
    private fun outlineCached(app: Context, url: String): Outline? {
        val key = hash(url)
        outlines.get(key)?.let { return it }
        val plain = File(app.cacheDir, "ghost_outline_$key.png")
        val contour = File(app.cacheDir, "ghost_outline_${key}_f.png")
        val (file, flag) = when { plain.exists() -> plain to false; contour.exists() -> contour to true; else -> return null }
        return Bitmap.read(file)?.let { Outline(it, flag).also { o -> outlines.put(key, o) } }
    }

    // ------------------------------------------------------------------ answers without waiting (memory only)

    /** The ghost [ghost] would answer with, if it is already in memory. */
    fun peekGhost(url: String): Outline? = outlines.get(hash(url))

    /** The crest's shadow if it is already in memory (see [shadow]). */
    fun peekShadow(url: String): Bitmap? = shadows.get(hash(url))

    /** The crest's shadow from memory or its small PNG on disk; never makes one (no network, no second fetch of the crest). */
    suspend fun shadowStored(ctx: Context, url: String): Bitmap? {
        val key = hash(url)
        shadows.get(key)?.let { return it }
        return withContext(Dispatchers.IO) {
            val f = File(ctx.cacheDir, "crest_shadow_$key.png")
            if (!f.exists()) return@withContext null
            Bitmap.read(f)?.also { shadows.put(key, it) }
        }
    }

    // The one worker. A card that needs a ghost which is not cached yet joins this queue; the worker makes them one at a time,
    // the newest request first (what is on screen now), and waits while a video plays (the same rule as the logo lookups: the
    // stream keeps the network and the decoder). Waiting is bounded, so scrolling cannot pile up requests.
    private class GhostJob(val url: String) {
        val result = CompletableDeferred<Outline?>()
        @Volatile var started = false
    }

    private const val MAX_WAITING = 32
    private const val HEAD_START_MS = 1_000L   // the cards' own crests and league marks go first
    private const val GAP_MS = 60L
    private const val COOLDOWN_MS = 10 * 60_000L

    private val lock = Any()
    private val byKey = HashMap<String, GhostJob>()
    private val stack = ArrayList<GhostJob>()   // the end is the newest
    private var running = false
    private val failedUntil = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** True while a thing that just failed is not tried again (a missing white version falls back to the outline meanwhile). */
    private fun cooling(key: String): Boolean = (failedUntil[key] ?: 0L) > System.currentTimeMillis()

    private suspend fun submit(app: Context, url: String): Outline? {
        var start = false
        val job: GhostJob
        synchronized(lock) {
            val old = byKey[url]
            if (old != null) {
                // Asked for again (the card is back on screen): it moves to the front, unless it is already being made.
                if (!old.started && stack.remove(old)) stack.add(old)
                job = old
            } else {
                val j = GhostJob(url)
                byKey[url] = j
                stack.add(j)
                if (stack.size > MAX_WAITING) {
                    val drop = stack.removeAt(0)
                    byKey.remove(drop.url)
                    drop.result.complete(null)
                }
                job = j
            }
            if (!running) { running = true; start = true }
        }
        if (start) scope.launch { work(app) }
        return job.result.await()
    }

    private suspend fun work(app: Context) {
        delay(HEAD_START_MS)
        while (true) {
            val job = synchronized(lock) {
                if (stack.isEmpty()) { running = false; null } else stack.removeAt(stack.size - 1).also { it.started = true }
            } ?: return
            val made = runCatching { build(app, job) }.getOrNull()
            synchronized(lock) { byKey.remove(job.url) }
            job.result.complete(made)
            delay(GAP_MS)
        }
    }

    private suspend fun build(app: Context, job: GhostJob): Outline? =
        outline(app, job.url).also { if (it == null) failedUntil[job.url] = System.currentTimeMillis() + COOLDOWN_MS }

    // ------------------------------------------------------------------ shadow

    /** The crest's alpha, blurred: an ALPHA_8 128 x 128 bitmap to be tinted and drawn under the crest. */
    suspend fun shadow(ctx: Context, url: String): Bitmap? {
        val key = hash(url)
        shadows.get(key)?.let { return it }
        return shadowWorkers.withPermit {
            shadows.get(key)?.let { return@withPermit it }
            withContext(Dispatchers.Default) {
                val f = File(ctx.cacheDir, "crest_shadow_$key.png")
                val disk = if (f.exists()) Bitmap.read(f) else null
                val bmp = (disk ?: makeShadow(working(ctx, url), f))
                bmp?.also { shadows.put(key, it) }
            }
        }
    }

    private suspend fun makeShadow(src: Bitmap?, file: File): Bitmap? {
        val s = src ?: return null
        val px = s.pixels
        var a = FloatArray(N * N) { (px[it] ushr 24 and 0xFF) / 255f }
        // Three box blurs of radius 3 make a soft, round falloff that follows the crest's own shape.
        repeat(3) { a = boxBlur(a, 3) }
        val out = IntArray(N * N) { AColor.argb((a[it].coerceIn(0f, 1f) * 255).toInt(), 0, 0, 0) }
        val bmp = Bitmap(N, N, out)
        runCatching { bmp.write(file) }
        return bmp
    }

    private fun boxBlur(src: FloatArray, r: Int): FloatArray {
        val tmp = FloatArray(N * N); val dst = FloatArray(N * N)
        val k = 2 * r + 1
        for (y in 0 until N) for (x in 0 until N) {
            var s = 0f
            for (dx in -r..r) s += src[y * N + (x + dx).coerceIn(0, N - 1)]
            tmp[y * N + x] = s / k
        }
        for (y in 0 until N) for (x in 0 until N) {
            var s = 0f
            for (dy in -r..r) s += tmp[(y + dy).coerceIn(0, N - 1) * N + x]
            dst[y * N + x] = s / k
        }
        return dst
    }
}
