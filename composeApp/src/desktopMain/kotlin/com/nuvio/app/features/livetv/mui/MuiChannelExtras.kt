// Ported from Nuvio + IPTV for Android TV: livetv/mui/MuiChannelExtras.kt (GPL-3.0-only).
package com.nuvio.app.features.livetv.mui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.material3.Icon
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
        MuiSidePanel(title, subtitle = channel.name, onClose = onClose) {
            item {
                MuiGearButton(Icons.Filled.CalendarMonth, day.format(dateFormat), Modifier.fillMaxWidth()) { choosingDay = true }
            }
            when {
                shows == null -> item { MuiText(stringResource(Res.string.mui_past_loading), color = Mui.Dim) }
                shows.isNullOrEmpty() -> item { MuiText(stringResource(Res.string.livetv_no_results), color = Mui.Dim) }
                else -> items(shows.orEmpty(), key = { it.startMs }) { show -> PastShowRow(show) { onReplay(show) } }
            }
        }
    }
}

@Composable
private fun PastShowRow(program: EpgProgram, onClick: () -> Unit) {
    MuiFocusBox(Modifier.fillMaxWidth(), fill = Mui.Focus, scale = 1f, onClick = onClick) { focused ->
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Replay, null, Modifier.size(22.dp), tint = Mui.accent)
            Column(Modifier.weight(1f)) {
                MuiText(program.title, size = 17, strong = focused)
                program.descriptionText?.let { MuiText(it, size = 14, color = Mui.Dim) }
            }
            MuiText(formatClock(program.startMs, Mui.use24h), color = Mui.Dim, size = 14)
        }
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

@Composable
internal fun MuiCopySeveral(channels: List<LiveChannel>, profile: Int, onBack: () -> Unit, onDone: () -> Unit) {
    val state by LiveTvViewState.list.collectAsStateWithLifecycle()
    val choices = remember(channels, state) {
        val bases = channels.map { it.groupId to ChannelPlacement.baseKeyOf(it.key) }
        state.sections.filter { section ->
            val group = section.group
            if (group.sourceId == null || group.special || group.locked) return@filter false
            val present = section.channels.mapTo(HashSet()) { ChannelPlacement.baseKeyOf(it.key) }
            bases.any { (owner, base) -> owner != group.id && base !in present }
        }
    }
    MuiMenu(stringResource(Res.string.livetv_action_copy_to_group), onClose = onBack,
        header = { CopyChips(channels) }, items = choices.map { section ->
            MuiItem(section.group.title, hint = section.group.count.toString()) {
                if (LiveTvPreferences.activeProfile.value == profile) {
                    val current = LiveTvViewState.list.value
                    val visible = current.sections.asSequence().flatMap { it.channels.asSequence() }.associateBy { it.key }
                    val latest = current.sections.firstOrNull { it.group.id == section.group.id &&
                        it.group.sourceId != null && !it.group.special && !it.group.locked } ?: return@MuiItem
                    val present = latest.channels.mapTo(HashSet()) { ChannelPlacement.baseKeyOf(it.key) }
                    val keys = channels.asSequence().mapNotNull { visible[it.key] }.mapNotNull { channel ->
                        ChannelPlacement.baseKeyOf(channel.key).takeIf { channel.groupId != latest.group.id && present.add(it) }
                    }.toList()
                    if (keys.isNotEmpty()) LiveTvPreferences.copyChannels(section.group.id, keys)
                    onDone()
                }
            }
        })
}

@Composable
private fun CopyChips(channels: List<LiveChannel>) {
    MuiText(channels.take(3).joinToString(" · ") { it.name }, size = 14, color = Mui.Dim, maxLines = 2)
}
