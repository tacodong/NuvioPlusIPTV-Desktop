/*
 * Copyright (C) 2026 ghbarker
 * Originally developed for Nuvio + IPTV
 * https://github.com/ghbarker/NuvioPlusIPTV-Desktop
 *
 * SPDX-License-Identifier: GPL-3.0-only
 */

package com.nuvio.app.tv

import androidx.compose.runtime.*
import com.nuvio.app.core.storage.DesktopStorage
import com.nuvio.app.features.livetv.data.LiveTvPreferences
import com.nuvio.app.features.livetv.model.LiveTvSettings
import com.nuvio.app.tv.music.MusicAudioQuality
import java.io.File

/** One profile's NuTube and Music settings on this computer. The page switches are shared with the rest of the app. */
internal class DeskSettings(val id: String, val profile: Int) {
    private val local = DesktopStorage.store("media-menu-$id")
    private val store = DesktopStorage.store("media_menu")
    private fun read(key: String, fallback: Boolean = false) = store.getBoolean("${key}_$profile") ?: fallback

    /** The shared page switches are the active profile's; another profile's page never changes them. */
    private fun shared() = LiveTvPreferences.settings.value.takeIf { LiveTvPreferences.activeProfile.value == profile }
    private fun updateShared(change: (LiveTvSettings) -> LiveTvSettings) {
        if (LiveTvPreferences.activeProfile.value == profile) LiveTvPreferences.updateSettings(change)
        refresh()
    }

    var music by mutableStateOf(shared()?.musicEnabled == true)
        private set
    var videos by mutableStateOf(shared()?.videosEnabled == true)
        private set
    var keepMusicTransfers by mutableStateOf(local.getBoolean("keep_music_transfers") == true)
        private set
    var nuTubeColumns by mutableStateOf(readNuTubeColumns())
        private set
    var nuTubeClock by mutableStateOf(read("nutube_clock", true))
        private set
    var nuTubeHideShorts by mutableStateOf(read("nutube_hide_shorts"))
        private set
    val nuTubeBrowse get() = NuTubeBrowseOptions(nuTubeColumns, nuTubeClock, nuTubeHideShorts)
    var background by mutableStateOf(shared()?.musicWhileBrowsing ?: true)
        private set
    fun changeBackground(value: Boolean) = updateShared { it.copy(musicWhileBrowsing = value) }
    var musicBackgroundPlay by mutableStateOf(shared()?.musicBackgroundPlay ?: true)
        private set
    fun changeMusicBackgroundPlay(value: Boolean) {
        updateShared { it.copy(musicBackgroundPlay = value) }
    }
    var musicAudioQuality by mutableStateOf(readMusicAudioQuality())
        private set
    private fun readMusicAudioQuality() = MusicAudioQuality.entries.firstOrNull {
        it.name == store.getString("music_audio_quality_$profile")
    } ?: MusicAudioQuality.HIGH
    fun changeMusicAudioQuality(value: MusicAudioQuality) {
        store.putString("music_audio_quality_$profile", value.name)
        refresh()
    }
    var musicDownloadQuality by mutableStateOf(readMusicDownloadQuality())
        private set
    private fun readMusicDownloadQuality() = MusicAudioQuality.entries.firstOrNull {
        it.name == store.getString("music_download_quality_$profile")
    } ?: MusicAudioQuality.HIGH
    fun changeMusicDownloadQuality(value: MusicAudioQuality) {
        store.putString("music_download_quality_$profile", value.name)
        refresh()
    }
    var musicWifiOnlyDownloads by mutableStateOf(read("music_wifi_only_downloads", false))
        private set
    fun changeMusicWifiOnlyDownloads(value: Boolean) {
        store.putBoolean("music_wifi_only_downloads_$profile", value)
        refresh()
    }
    var openMusicIntegrations by mutableStateOf(false)
    var autoplay by mutableStateOf(read("autoplay", true))
    var streamQuality by mutableStateOf(readStreamQuality())
        private set
    var fadeSeconds by mutableIntStateOf(readFadeSeconds())
        private set
    private fun readFadeSeconds() = store.getInt("fade_seconds_$profile")?.takeIf { it in listOf(0, 2, 4) } ?: 0
    fun changeFadeSeconds(value: Int) {
        if (value !in listOf(0, 2, 4)) return
        store.putInt("fade_seconds_$profile", value)
        refresh()
    }
    private fun readStreamQuality() = MusicStreamQuality.entries.firstOrNull {
        it.name == store.getString("stream_quality_$profile")
    } ?: MusicStreamQuality.Original
    fun changeStreamQuality(value: MusicStreamQuality) {
        store.putString("stream_quality_$profile", value.name)
        refresh()
    }
    var skipSilence by mutableStateOf(read("skip_silence"))
    var speed by mutableStateOf(readSpeed())
    var tone by mutableStateOf(readTone())
    var videoToResume by mutableStateOf<MediaTile?>(null)
    private fun readTone(): MusicTone {
        val saved = store.getString("equalizer_$profile")
        return MusicTone.entries.firstOrNull { it.name == saved } ?: MusicTone.Flat
    }
    fun changeTone(next: MusicTone) {
        store.putString("equalizer_$profile", next.name)
        refresh()
    }
    private fun readSpeed() = store.getFloat("speed_$profile")?.takeIf { it in 0.5f..2f } ?: 1f
    private fun readNuTubeColumns() = store.getInt("nutube_columns_$profile")?.takeIf { it in nuTubeColumnChoices } ?: 5

    fun changeNuTubeColumns(value: Int) {
        if (value !in nuTubeColumnChoices) return
        store.putInt("nutube_columns_$profile", value)
        nuTubeColumns = value
    }

    fun setMediaEnabled(music: Boolean, enabled: Boolean) {
        updateShared { if (music) it.copy(musicEnabled = enabled) else it.copy(videosEnabled = enabled) }
    }

    fun keepMusicTransfersInTray(enabled: Boolean) {
        local.putBoolean("keep_music_transfers", enabled)
        keepMusicTransfers = enabled
        WindowsMusicTransferTray.setConsent(id, enabled)
    }

    fun refresh() {
        music = shared()?.musicEnabled == true
        videos = shared()?.videosEnabled == true
        nuTubeColumns = readNuTubeColumns()
        nuTubeClock = read("nutube_clock", true)
        nuTubeHideShorts = read("nutube_hide_shorts")
        background = shared()?.musicWhileBrowsing ?: true
        musicBackgroundPlay = shared()?.musicBackgroundPlay ?: true
        musicAudioQuality = readMusicAudioQuality()
        musicDownloadQuality = readMusicDownloadQuality()
        musicWifiOnlyDownloads = read("music_wifi_only_downloads", false)
        autoplay = read("autoplay", true)
        streamQuality = readStreamQuality()
        fadeSeconds = readFadeSeconds()
        skipSilence = read("skip_silence")
        speed = readSpeed()
        tone = readTone()
        if (!videos) videoToResume = null
        MediaDesk.updatePlaybackSettings(
            id, autoplay, speed, skipSilence, tone, streamQuality, fadeSeconds,
            audioQuality = musicAudioQuality, onlineAddonProfile = id,
        )
    }
    var queue by mutableStateOf(local.getString("queue").orEmpty().lines().filter(String::isNotBlank)
        .map(::File).filter(::supportedAudio).distinct().take(2000))
        private set
    fun change(key: String, value: Boolean) {
        store.putBoolean("${key}_$profile", value)
        refresh()
    }
    fun changeSpeed(value: Float) {
        store.putFloat("speed_$profile", value)
        refresh()
    }
    fun replaceQueue(files: List<File>) {
        queue = files.filter(::supportedAudio).distinct().take(2000)
        local.putString("queue", queue.joinToString("\n") { it.absolutePath })
    }
    fun removeQueueFiles(paths: Set<String>) {
        replaceQueue(MediaDesk.editSavedQueue(id, queue) { it.path !in paths })
    }
    fun clearQueue() {
        replaceQueue(MediaDesk.editSavedQueue(id, queue) { false })
    }
}
