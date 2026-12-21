// Ported from Nuvio + IPTV for Android TV: livetv/ui/LiveTvComponents.kt (GPL-3.0-only).
package com.nuvio.app.features.livetv.ui

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Logo links the server said don't exist (404, 410…). They're left alone for a while (30 minutes), then tried once more.
 * Network trouble (no connection yet, a timeout) doesn't count: those logos are tried again as usual.
 */
internal object DeadLogos {
    private const val RETRY_AFTER_MS = 30 * 60_000L
    private val dead = java.util.concurrent.ConcurrentHashMap<String, Long>()

    fun isDead(url: String): Boolean {
        val at = dead[url] ?: return false
        if (System.currentTimeMillis() - at < RETRY_AFTER_MS) return true
        dead.remove(url)
        return false
    }

    fun failed(url: String, error: Throwable) {
        // Coil's HttpException reads "HTTP 404": only answers that mean "not there" count.
        val code = error.message?.trim()?.takeIf { error.javaClass.simpleName == "HttpException" }
            ?.removePrefix("HTTP")?.trim()?.take(3)?.toIntOrNull() ?: return
        if (code in 400..499 && code != 408 && code != 429) {
            if (dead.size > 5_000) dead.clear()
            dead[url] = System.currentTimeMillis()
        }
    }
}

/** A small least-recently-used memory, safe from any thread. */
internal class LiveMemo<K, V>(private val max: Int) {
    private val map = object : java.util.LinkedHashMap<K, V>(max, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<K, V>?): Boolean = size > max
    }
    @Synchronized fun get(key: K, make: (K) -> V): V = map[key] ?: make(key).also { map[key] = it }
}

/** Clock times ("7:30 PM"): formatters are kept (one per thread), and each minute's text is remembered. */
private val clockFormatters = ThreadLocal<HashMap<String, SimpleDateFormat>>()
private val clockMemo = LiveMemo<String, String>(2048)

private fun clockFormatter(pattern: String, locale: Locale, zone: java.util.TimeZone): SimpleDateFormat {
    val all = clockFormatters.get() ?: HashMap<String, SimpleDateFormat>().also { clockFormatters.set(it) }
    val key = pattern + '|' + locale + '|' + zone.id
    return all.getOrPut(key) { SimpleDateFormat(pattern, locale).also { it.timeZone = zone } }
}

internal fun formatClock(ms: Long, use24h: Boolean): String {
    val locale = Locale.getDefault()
    val zone = java.util.TimeZone.getDefault()
    val pattern = if (use24h) "HH:mm" else "h:mm a"
    // Seconds never show, so one text per minute (and per language and time zone).
    val minute = Math.floorDiv(ms, 60_000L)
    return clockMemo.get("$minute|$pattern|$locale|${zone.id}") {
        clockFormatter(pattern, locale, zone).format(Date(minute * 60_000L))
    }
}

internal fun formatRange(startMs: Long, stopMs: Long, use24h: Boolean): String =
    "${formatClock(startMs, use24h)} – ${formatClock(stopMs, use24h)}"
