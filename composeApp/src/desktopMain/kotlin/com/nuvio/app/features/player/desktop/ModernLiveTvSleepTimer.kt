package com.nuvio.app.features.player.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal class ModernLiveTvSleepTimer(private val scope: CoroutineScope, private val owner: Long,
    private val activeOwner: () -> Long, private val pause: () -> Unit) {
    private var job: Job? = null
    var isOn by mutableStateOf(false)
        private set

    fun set(durationMs: Long) {
        stop()
        if (durationMs <= 0L || activeOwner() != owner) return
        isOn = true
        job = scope.launch {
            delay(durationMs)
            job = null
            isOn = false
            if (activeOwner() == owner) pause()
        }
    }

    fun stop() {
        job?.cancel()
        job = null
        isOn = false
    }
}
