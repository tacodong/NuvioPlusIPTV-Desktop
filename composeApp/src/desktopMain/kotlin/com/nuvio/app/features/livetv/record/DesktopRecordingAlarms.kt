package com.nuvio.app.features.livetv.record

import kotlinx.serialization.json.Json
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.ScheduledThreadPoolExecutor
import java.util.concurrent.TimeUnit

/** A single daemon timer for all Live TV alarms. Keep only ids and wall-clock timestamps. */
internal class DesktopRecordingAlarms(
    load: () -> String?,
    private val save: (String) -> Unit,
    private val fire: (String) -> Unit,
    private val now: () -> Long = System::currentTimeMillis,
) : AutoCloseable {
    private val pending = runCatching {
        load()?.let { Json.decodeFromString<Map<String, Long>>(it) }?.toMutableMap()
    }.getOrNull() ?: mutableMapOf()
    private val timer = ScheduledThreadPoolExecutor(1) { work -> Thread(work, "Nuvio Live TV alarms").apply { isDaemon = true } }
        .apply { removeOnCancelPolicy = true }
    private var wake: ScheduledFuture<*>? = null
    private var started = false
    private var closed = false

    @Synchronized fun start() {
        if (closed || started) return
        started = true
        arm()
    }

    @Synchronized fun schedule(id: String, atMs: Long) {
        if (closed || pending[id] == atMs) return
        pending[id] = atMs
        try { persist() } finally { arm() }
    }

    @Synchronized fun cancel(id: String) {
        if (closed || pending.remove(id) == null) return
        try { persist() } finally { arm() }
    }

    private fun persist() = save(Json.encodeToString(pending.toMap()))

    private fun arm() {
        if (!started || closed) return
        wake?.cancel(false)
        // Recheck wall time after a clock change or system sleep, not just elapsed JVM time.
        wake = pending.values.minOrNull()?.let { at ->
            timer.schedule(::tick, (at - now()).coerceIn(0L, 15_000L), TimeUnit.MILLISECONDS)
        }
    }

    private fun tick() {
        while (true) {
            val due = synchronized(this) {
                if (closed) return
                val at = now()
                val item = pending.entries.filter { it.value <= at }.minByOrNull { it.value }
                if (item == null) { arm(); return }
                item.key.also { pending.remove(it); runCatching { persist() } }
            }
            // Shared handlers own missed-show/game policy; the timer does not discard stale dates.
            runCatching { fire(due) }
        }
    }

    @Synchronized override fun close() {
        if (closed) return
        closed = true
        timer.shutdownNow()
    }
}
