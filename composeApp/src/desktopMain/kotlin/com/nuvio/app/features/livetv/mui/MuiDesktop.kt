/*
 * Copyright (C) 2026 ghbarker
 * Originally developed for Nuvio + IPTV
 *
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.nuvio.app.features.livetv.mui

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import coil3.PlatformContext
import com.nuvio.app.core.storage.DesktopStorage
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.roundToInt

/*
 * The few Android classes the Modern Interface leans on, with the same names and the same answers, so the screens in
 * this package can stay close to the Android TV files they come from and later TV changes are easy to bring over.
 */

/** Where the Android files ask for a Context: only its cache folder is used here. */
internal object Context {
    val applicationContext: Context get() = this
    val cacheDir: File get() = DesktopStorage.cacheDir.resolve("livetv-artwork").toFile().also { it.mkdirs() }
    /** What Coil calls a context. */
    val coil: PlatformContext get() = PlatformContext.INSTANCE
}

internal object SystemClock {
    fun uptimeMillis(): Long = TimeUnit.NANOSECONDS.toMillis(System.nanoTime())
}

/** Least recently used first out, safe from any thread (android.util.LruCache). */
internal class LruCache<K : Any, V : Any>(private val max: Int) {
    private val map = object : LinkedHashMap<K, V>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<K, V>?): Boolean = size > max
    }
    @Synchronized fun get(key: K): V? = map[key]
    @Synchronized fun put(key: K, value: V): V? = map.put(key, value)
    @Synchronized fun remove(key: K): V? = map.remove(key)
}

/** android.graphics.Color's conversions: hue 0..360, saturation and value 0..1. */
internal object AColor {
    fun argb(a: Int, r: Int, g: Int, b: Int): Int = (a shl 24) or (r shl 16) or (g shl 8) or b

    fun RGBToHSV(r: Int, g: Int, b: Int, out: FloatArray) {
        val max = maxOf(r, g, b); val min = minOf(r, g, b)
        val d = (max - min).toFloat()
        out[2] = max / 255f
        out[1] = if (max == 0) 0f else d / max
        out[0] = when {
            d == 0f -> 0f
            max == r -> ((g - b) / d * 60f + 360f) % 360f
            max == g -> (b - r) / d * 60f + 120f
            else -> (r - g) / d * 60f + 240f
        }
    }

    fun colorToHSV(color: Int, out: FloatArray) = RGBToHSV((color shr 16) and 255, (color shr 8) and 255, color and 255, out)

    fun HSVToColor(hsv: FloatArray): Int {
        val h = ((hsv[0] % 360f) + 360f) % 360f
        val s = hsv[1].coerceIn(0f, 1f); val v = hsv[2].coerceIn(0f, 1f)
        val c = v * s
        val x = c * (1f - abs((h / 60f) % 2f - 1f))
        val m = v - c
        val (r, g, b) = when ((h / 60f).toInt()) {
            0 -> Triple(c, x, 0f); 1 -> Triple(x, c, 0f); 2 -> Triple(0f, c, x)
            3 -> Triple(0f, x, c); 4 -> Triple(x, 0f, c); else -> Triple(c, 0f, x)
        }
        fun byte(f: Float) = ((f + m) * 255f).roundToInt().coerceIn(0, 255)
        return argb(255, byte(r), byte(g), byte(b))
    }

    fun parseColor(text: String): Int {
        require(text.startsWith("#"))
        val n = text.drop(1).toLong(16)
        return if (text.length == 7) (n or 0xFF000000L).toInt() else n.toInt()
    }
}

/** A small picture whose pixels can be read (ARGB, not premultiplied). */
internal class Bitmap(val width: Int, val height: Int, val pixels: IntArray) {
    private val image by lazy { buffered().toComposeImageBitmap() }
    fun asImageBitmap(): ImageBitmap = image

    fun buffered(): BufferedImage =
        BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB).also { it.setRGB(0, 0, width, height, pixels, 0, width) }

    fun crop(x: Int, y: Int, w: Int, h: Int): Bitmap =
        Bitmap(w, h, IntArray(w * h) { pixels[(y + it / w) * width + x + it % w] })

    /** Drawn to fit inside [w] x [h], or stretched to exactly that. */
    fun scaled(w: Int, h: Int, fit: Boolean = false): Bitmap {
        if (w == width && h == height) return this
        val out = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB)
        val k = minOf(w / width.toFloat(), h / height.toFloat())
        val dw = if (fit) (width * k).roundToInt().coerceAtLeast(1) else w
        val dh = if (fit) (height * k).roundToInt().coerceAtLeast(1) else h
        out.createGraphics().apply {
            setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
            drawImage(buffered(), (w - dw) / 2, (h - dh) / 2, dw, dh, null)
            dispose()
        }
        return of(out)
    }

    companion object {
        fun of(image: BufferedImage): Bitmap =
            Bitmap(image.width, image.height, image.getRGB(0, 0, image.width, image.height, null, 0, image.width))

        fun of(image: ImageBitmap): Bitmap {
            val map = image.toPixelMap()
            return Bitmap(image.width, image.height, IntArray(image.width * image.height) {
                val c = map[it % image.width, it / image.width]
                AColor.argb((c.alpha * 255f).roundToInt(), (c.red * 255f).roundToInt(), (c.green * 255f).roundToInt(), (c.blue * 255f).roundToInt())
            })
        }

        /** Any picture format the app itself can show (PNG, JPEG, WebP, GIF); null when it isn't one. */
        fun decode(bytes: ByteArray): Bitmap? = runCatching {
            org.jetbrains.skia.Image.makeFromEncoded(bytes).use { of(it.toComposeImageBitmap()) }
        }.getOrNull()

        fun read(file: File): Bitmap? = if (file.exists()) decode(file.readBytes()) else null
    }

    fun write(file: File) {
        val part = File(file.path + ".part")
        javax.imageio.ImageIO.write(buffered(), "png", part)
        java.nio.file.Files.move(part.toPath(), file.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
    }
}
