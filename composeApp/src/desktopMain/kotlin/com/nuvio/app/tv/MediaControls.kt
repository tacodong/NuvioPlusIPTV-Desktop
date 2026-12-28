/*
 * Copyright (C) 2026 ghbarker
 * Originally developed for Nuvio + IPTV
 * https://github.com/ghbarker/NuvioPlusIPTV-Desktop
 *
 * SPDX-License-Identifier: GPL-3.0-only
 */

package com.nuvio.app.tv

import com.nuvio.app.TvChoice
import com.nuvio.app.tvTarget
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nuvio.app.core.i18n.shown
import com.nuvio.app.core.i18n.tx
import com.nuvio.app.features.livetv.ui.*
import com.nuvio.app.tv.music.MusicAudioQuality
import kotlinx.coroutines.delay
import nuvio.composeapp.generated.resources.*
import org.jetbrains.compose.resources.stringResource

internal val ink = Color(0xff10141c)
internal val tile = Color(0xff1c222e)
private val accent = Color(0xff87dcfb)

@Composable internal fun Clock() {
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            val current = System.currentTimeMillis()
            value = current
            delay(60_000L - Math.floorMod(current, 60_000L))
        }
    }
    Text(formatClock(now), color = Color.White, style = MaterialTheme.typography.labelLarge)
}

@Composable internal fun Action(label: String, click: () -> Unit) {
    val icon = when (label) {
        "Home" -> Icons.Outlined.Home
        "Sports" -> Icons.Outlined.EmojiEvents
        "Library" -> Icons.Outlined.LibraryMusic
        "Search" -> Icons.Outlined.Search
        "Guide" -> Icons.Outlined.ViewList
        "Music", "YouTube Music", "My music" -> Icons.Outlined.MusicNote
        "NuTube" -> Icons.Outlined.OndemandVideo
        "Menu & features" -> Icons.Outlined.Tune
        "Pause" -> Icons.Outlined.Pause
        "Resume" -> Icons.Outlined.PlayArrow
        "Stop" -> Icons.Outlined.Stop
        "Done", "Dismiss" -> Icons.Outlined.Close
        else -> null
    }
    TextButton(onClick = click) {
        if (icon != null) {
            Icon(icon, null, Modifier.size(19.dp), tint = accent)
            Spacer(Modifier.width(7.dp))
        }
        Text(shown(label), color = accent, maxLines = 1)
    }
}

@Composable internal fun Toggle(label: String, value: Boolean, set: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).background(tile, RoundedCornerShape(10.dp))
        .tvTarget(label).toggleable(value, role = androidx.compose.ui.semantics.Role.Switch,
        onValueChange = set).padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Switch(value, null)
    }
}

internal val musicSleepTimerChoices = listOf(0, 15, 30, 45, 60, 90)

@Composable internal fun MusicSleepTimerOptions() {
    val current by MediaDesk.current.collectAsState()
    val sleep by MediaDesk.sleepMinutes.collectAsState()
    Text(
        if (sleep > 0) tx(Res.string.wct_sleep_timer_x_min_left, sleep) else tx(Res.string.wct_sleep_timer),
        style = MaterialTheme.typography.titleMedium,
    )
    if (current == null) {
        Text(
            tx(Res.string.wct_start_playing_music_to_arm_the_sleep_tim),
            style = MaterialTheme.typography.bodySmall,
        )
    } else {
        Row(
            Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            musicSleepTimerChoices.forEach { minutes ->
                val label = if (minutes == 0) tx(Res.string.wct_off) else "${minutes}m"
                val selected = (minutes == 0 && sleep == 0) || (minutes > 0 && sleep == minutes)
                TvChoice(label, selected) { MediaDesk.setSleep(minutes) }
            }
        }
    }
}

@Composable internal fun MusicPreferences(s: DeskSettings) {
    HorizontalDivider()
    Text(tx(Res.string.wct_playback), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
    Text(tx(Res.string.wct_audio_quality), style = MaterialTheme.typography.titleMedium)
    Text(tx(Res.string.wct_preferred_stream_bitrate_for_online_yout), style = MaterialTheme.typography.bodySmall)
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        MusicAudioQuality.entries.forEach { quality ->
            TvChoice(quality.label, s.musicAudioQuality == quality) { s.changeMusicAudioQuality(quality) }
        }
    }
    Text(tx(Res.string.wct_track_transitions), style = MaterialTheme.typography.titleMedium)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(0, 2, 4).forEach { seconds ->
            TvChoice(if (seconds == 0) tx(Res.string.wct_gapless) else tx(Res.string.wct_fade_x_s, seconds), s.fadeSeconds == seconds) {
                s.changeFadeSeconds(seconds)
            }
        }
    }
    Text(tx(Res.string.wct_server_streaming_quality), style = MaterialTheme.typography.titleMedium)
    Text(tx(Res.string.wct_applies_to_the_next_track_on_navidrome_s),
        style = MaterialTheme.typography.bodySmall)
    MusicStreamQuality.entries.chunked(2).forEach { choices ->
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            choices.forEach { quality ->
                TvChoice(quality.label, s.streamQuality == quality) { s.changeStreamQuality(quality) }
            }
        }
    }
    Toggle(tx(Res.string.wct_play_the_next_local_track), s.autoplay) { s.change("autoplay", it) }
    HorizontalDivider()
    Text(tx(Res.string.wct_sound_timer), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
    Text(tx(Res.string.wct_equalizer), style = MaterialTheme.typography.titleMedium)
    MusicTone.entries.chunked(3).forEach { tones ->
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            tones.forEach { tone ->
                TvChoice(tone.label, s.tone == tone) { s.changeTone(tone) }
            }
        }
    }
    Toggle(tx(Res.string.wct_skip_silence), s.skipSilence) { s.change("skip_silence", it) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(tx(Res.string.wct_speed_x, s.speed), Modifier.weight(1f))
        Action("Slower") { s.changeSpeed((s.speed - 0.25f).coerceAtLeast(0.5f)) }
        Action("Faster") { s.changeSpeed((s.speed + 0.25f).coerceAtMost(2f)) }
    }
    MusicSleepTimerOptions()
    HorizontalDivider()
    WindowsMusicAddonOptions(s.id)
}

@Composable internal fun MusicTransport(
    titles: Map<String?, String>, queue: MusicPlaybackQueue?, skip: (Int, MusicEntry?) -> Unit,
    onNowPlaying: (() -> Unit)? = null,
) {
    val current by MediaDesk.current.collectAsState()
    val paused by MediaDesk.paused.collectAsState()
    val repeat by MediaDesk.repeatMode.collectAsState()
    val shown = current
    if (shown != null) {
        val progress by MediaDesk.progress.collectAsState()
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(titles[shown.path] ?: shown.title, Modifier.weight(1f), maxLines = 1,
                overflow = TextOverflow.Ellipsis, color = Color.White)
            if (queue != null && onNowPlaying != null) {
                Action(stringResource(Res.string.windows_music_now_playing), onNowPlaying)
            }
            if (queue?.skipTarget(shown, -1, repeat) != null) {
                IconButton({ skip(-1, shown) }, Modifier.tvTarget("localPrevious")) {
                    Icon(Icons.Outlined.SkipPrevious, tx(Res.string.wct_previous_track))
                }
            }
            Action(if (paused) "Resume" else "Pause") { MediaDesk.paused.value = !paused }
            if (queue?.skipTarget(shown, 1, repeat) != null) {
                IconButton({ skip(1, shown) }, Modifier.tvTarget("localNext")) {
                    Icon(Icons.Outlined.SkipNext, tx(Res.string.wct_next_track))
                }
            }
            Action("Stop") { MediaDesk.stop() }
        }
        progress?.takeIf { it.item === shown }?.let { track ->
            key(track.item) { MediaSeek(track.position, track.duration) { MediaDesk.seek(track.item, it) } }
        }
    }
}

@Composable internal fun MusicOptions(s: DeskSettings) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        MusicPreferences(s)
    }
}

@Composable internal fun MusicQueue(s: DeskSettings, titles: Map<String?, String>, play: (Int) -> Unit) {
    val current by MediaDesk.current.collectAsState()
    val queue by MediaDesk.queue.collectAsState()
    val playing = current?.file?.takeIf { queue?.profile == s.id && queue?.savedLocal == true }
    Column {
        Row {
            if (s.queue.isNotEmpty()) {
                Action("Shuffle") { s.replaceQueue(s.queue.shuffled()); play(0) }
                if (playing == null || s.queue.size > 1) {
                    Action(if (playing == null) "Clear" else "Clear upcoming") { s.clearQueue() }
                }
            }
        }
        Text(tx(Res.string.wct_local_queue_x_tracks, s.queue.size), color = accent)
        LazyColumn(Modifier.fillMaxSize()) {
            itemsIndexed(s.queue, key = { _, file -> file.path }) { index, file ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(titles[file.path] ?: file.nameWithoutExtension, Modifier.weight(1f).clickable { play(index) }.padding(10.dp),
                        maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (playing == file) accent else Color.White)
                    if (playing != file) {
                        Action("Remove") { s.removeQueueFiles(setOf(file.path)) }
                    }
                }
            }
        }
    }
}

/** What Settings adds under the shared NuTube and Music switches. */
@Composable internal fun WindowsMediaOptions(settings: DeskSettings, music: Boolean, host: WindowsDownloads? = null) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (music && settings.music) {
            MusicPreferences(settings)
            HorizontalDivider()
            Text(tx(Res.string.wct_downloads_background), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            Toggle(tx(Res.string.wct_wi_fi_unmetered_downloads_only), settings.musicWifiOnlyDownloads) {
                settings.changeMusicWifiOnlyDownloads(it)
            }
            Toggle(tx(Res.string.wct_keep_music_transfers_running_in_the_syst), settings.keepMusicTransfers) {
                settings.keepMusicTransfersInTray(it)
            }
            HorizontalDivider()
            Text(tx(Res.string.wct_integrations), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            TvChoice(tx(Res.string.wct_open_music_integrations), false, Icons.Outlined.LibraryMusic) {
                settings.openMusicIntegrations = true
                MediaPages.open(MediaPages.MUSIC)
            }
            host?.Integrations()
        }
        if (!music && settings.videos) {
            HorizontalDivider()
            Text(tx(Res.string.wct_header_layout), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            Text(stringResource(Res.string.windows_media_card_columns), style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                nuTubeColumnChoices.forEach { columns ->
                    TvChoice(columns.toString(), settings.nuTubeColumns == columns) { settings.changeNuTubeColumns(columns) }
                }
            }
            Toggle(stringResource(Res.string.windows_media_nutube_clock), settings.nuTubeClock) { settings.change("nutube_clock", it) }
            Toggle(stringResource(Res.string.windows_media_nutube_hide_shorts), settings.nuTubeHideShorts) { settings.change("nutube_hide_shorts", it) }
            NuTubeParityOptions(settings.id, settings.nuTubeHideShorts)
        }
        Text(tx(Res.string.wct_x_uses_youtube_inside_nuvio_over_your_wi, shown(if (music) "Music" else "NuTube")),
            style = MaterialTheme.typography.bodyMedium)
    }
}
