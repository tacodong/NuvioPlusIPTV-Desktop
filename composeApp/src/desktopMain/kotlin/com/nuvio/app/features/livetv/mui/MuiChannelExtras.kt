// Ported from Nuvio + IPTV for Android TV: livetv/mui/MuiChannelExtras.kt (GPL-3.0-only).
package com.nuvio.app.features.livetv.mui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.runtime.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nuvio.app.features.livetv.data.LiveTvPreferences
import com.nuvio.app.features.livetv.ui.LiveTvViewState
import com.nuvio.app.features.livetv.ui.channelCopyDestinations
import com.nuvio.app.features.livetv.data.LiveTvRepository
import com.nuvio.app.features.livetv.model.*
import com.nuvio.app.features.livetv.player.LiveTvCatchup
import com.nuvio.app.features.livetv.ui.formatClock
import kotlinx.coroutines.CancellationException
import nuvio.composeapp.generated.resources.*
import org.jetbrains.compose.resources.stringResource
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

internal fun archiveDay(ms: Long, zone: ZoneId): LocalDate = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()

@Composable
internal fun MuiArchiveSheet(channel: LiveChannel, now: Long, onClose: () -> Unit, onReplay: (EpgProgram) -> Unit,
    load: suspend (String, Long, Long) -> List<EpgProgram> = LiveTvRepository::channelSchedule,
) {
    val zone = ZoneId.systemDefault()
    val today = archiveDay(now, zone)
    val days = channel.catchup?.days?.coerceIn(1, 30) ?: 1
    var day by remember(channel.key) { mutableStateOf(today) }
    var choosingDay by remember { mutableStateOf(false) }
    val shows by produceState<List<EpgProgram>?>(null, channel.key, day) {
        value = null
        val from = day.atStartOfDay(zone).toInstant().toEpochMilli()
        val to = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        value = try {
            load(channel.key, from, to)
                .filter { LiveTvCatchup.isReplayable(channel, it, now) && it.startMs < now }
                .sortedByDescending { it.startMs }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
    }
    val dateFormat = DateTimeFormatter.ofPattern("EEE, MMM d")
    val title = stringResource(Res.string.mui_past_pill, channel.catchup?.days ?: 1)
    if (choosingDay) {
        MuiMenu(title, subtitle = channel.name, onClose = { choosingDay = false }, items = (0..days).map { i ->
            val date = today.minusDays(i.toLong())
            MuiItem(date.format(dateFormat), selected = date == day) { day = date; choosingDay = false }
        })
    } else {
        MuiMenu(title, subtitle = channel.name, onClose = onClose, items = buildList {
            add(MuiItem(day.format(dateFormat), icon = Icons.Filled.CalendarMonth) { choosingDay = true })
            when {
                shows == null -> add(MuiItem(stringResource(Res.string.mui_past_loading), header = true))
                shows.isNullOrEmpty() -> add(MuiItem(stringResource(Res.string.livetv_no_results), header = true))
                else -> shows.orEmpty().forEach { p ->
                    add(MuiItem(p.title, hint = formatClock(p.startMs, Mui.use24h), icon = Icons.Filled.History) { onReplay(p) })
                }
            }
        })
    }
}

@Composable
internal fun MuiCopyOne(channel: LiveChannel, profile: Int, onBack: () -> Unit, onDone: () -> Unit) {
    val state by LiveTvViewState.list.collectAsStateWithLifecycle()
    val choices = remember(channel.key, state) { channelCopyDestinations(channel, state) }
    MuiMenu(stringResource(Res.string.livetv_action_copy_to_group), subtitle = channel.name, onClose = onBack, items = choices.map { section ->
        MuiItem(section.group.title, hint = section.group.count.toString(), icon = Icons.Filled.Folder) {
            if (LiveTvPreferences.activeProfile.value == profile) {
                val current = LiveTvViewState.list.value
                val currentChannel = current.sections.asSequence().flatMap { it.channels.asSequence() }
                    .firstOrNull { it.key == channel.key }
                if (currentChannel != null && channelCopyDestinations(currentChannel, current).any { it.group.id == section.group.id }) {
                    LiveTvPreferences.copyChannel(section.group.id, channel.key)
                    onDone()
                }
            }
        }
    })
}

@Composable
internal fun MuiChannelVisibility(channel: LiveChannel, profile: Int, onBack: () -> Unit, onDone: () -> Unit) {
    val title = stringResource(Res.string.livetv_action_hide)
    MuiConfirmDialog(title, channel.name, title, onConfirm = {
        if (LiveTvPreferences.activeProfile.value == profile &&
            LiveTvViewState.list.value.sections.any { row -> row.channels.any { it.key == channel.key } }) {
            LiveTvPreferences.setChannelHidden(channel.key, true)
            onDone()
        }
    }, onClose = onBack)
}
