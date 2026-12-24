// Ported from Nuvio + IPTV for Android TV: livetv/mui/MuiMenus.kt (GPL-3.0-only).
package com.nuvio.app.features.livetv.mui

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nuvio.app.core.ui.NuvioInputField
import com.nuvio.app.features.livetv.data.LiveTvPreferences
import com.nuvio.app.features.livetv.data.LiveTvRepository
import com.nuvio.app.features.livetv.data.TitleMatchFixes
import com.nuvio.app.features.livetv.model.*
import com.nuvio.app.features.livetv.player.LiveTvCatchup
import com.nuvio.app.features.livetv.record.LiveTvRecorder
import com.nuvio.app.features.livetv.ui.*
import nuvio.composeapp.generated.resources.*
import org.jetbrains.compose.resources.stringResource

private enum class ChannelPanel { Options, Copy, Visibility, Rename, Number, Logo, Guide, Record, Schedule, FixMatch }

@Composable
internal fun MuiChannelOptions(channel: LiveChannel, favorite: Boolean, onClose: () -> Unit, onMore: () -> Unit, onPast: (() -> Unit)?,
    onPlay: () -> Unit, onRestart: ((EpgProgram) -> Unit)? = null, now: Long = LiveTvClock.nowMs(),
) {
    val profile = remember(channel.key) { LiveTvPreferences.activeProfile.value }
    val state by LiveTvViewState.list.collectAsStateWithLifecycle()
    val recordings by LiveTvRecorder.recordings.collectAsStateWithLifecycle()
    var panel by remember(channel.key) { mutableStateOf(ChannelPanel.Options) }
    val back = { panel = ChannelPanel.Options }
    val listing = visibleListing(channel.key, now, 0)
    val show = listing?.now
    val canCopy = remember(channel.key, state) { channelCopyDestinations(channel, state).isNotEmpty() }
    fun stillVisible(): Boolean = LiveTvPreferences.activeProfile.value == profile &&
        LiveTvViewState.list.value.sections.any { section -> section.channels.any { it.key == channel.key } }
    fun edit(action: () -> Unit) {
        if (stillVisible()) action()
        onClose()
    }
    when (panel) {
        ChannelPanel.Copy -> MuiCopyOne(channel, profile, back, onClose)
        ChannelPanel.Visibility -> MuiChannelVisibility(channel, profile, back, onClose)
        ChannelPanel.Rename -> MuiTextPrompt(stringResource(Res.string.livetv_action_rename), channel.name,
            onDone = { name -> edit { LiveTvPreferences.setChannelName(channel.key, name.trim().ifBlank { null }) } }, onClose = back)
        ChannelPanel.Number -> ChannelNumberDialog(channel.number,
            onSave = { value -> if (stillVisible()) LiveTvPreferences.setChannelNumber(channel.key, value) }, onDismiss = back)
        ChannelPanel.Logo -> ChangeLogoDialog(channel, onDismiss = back)
        ChannelPanel.Guide -> MuiEpgPicker(channel, back) { assignment -> edit {
            LiveTvRepository.applyEpgChanges(mapOf(channel.key to assignment))
        } }
        ChannelPanel.Record, ChannelPanel.Schedule -> ManualRecordingDialog(channel, scheduleOnly = panel == ChannelPanel.Schedule, onDismiss = back)
        ChannelPanel.FixMatch -> show?.let { program ->
            val series = NuvioTitleFind.seriesHint(program)
            FixMatchSheet(program.title, stringResource(Res.string.livetv_fix_match_guide_scope),
                key = TitleMatchFixes.recordingKey(program.title), initialQuery = NuvioTitleFind.queryOf(program, series),
                initialSeries = series, initialYear = NuvioTitleFind.yearOf(program, series), onDismiss = back)
        } ?: LaunchedEffect(Unit) { back() }
        ChannelPanel.Options -> {
            val past = show?.takeIf { LiveTvCatchup.canWatchFromStart(channel, it, now) }
            val active = recordings.firstOrNull { it.channelKey == channel.key && it.isRecording }
            MuiMenu(channel.name, subtitle = channel.sourceName.takeUnless { it.isBlank() }, headerLogo = channel.logo,
                logoName = channel.name, onClose = onClose, items = buildList {
                    add(MuiItem(stringResource(Res.string.livetv_tv_guide_watch_channel), icon = Icons.Filled.PlayArrow, onClick = onPlay))
                    if (past != null && onRestart != null) add(MuiItem(stringResource(Res.string.livetv_watch_from_start), icon = Icons.Filled.Replay) { onRestart(past) })
                    onPast?.let { add(MuiItem(stringResource(Res.string.mui_past_pill, channel.catchup?.days ?: 1), icon = Icons.Filled.History, onClick = it)) }
                    add(MuiItem(stringResource(if (favorite) Res.string.livetv_action_remove_favorite else Res.string.livetv_action_add_favorite),
                        icon = if (favorite) Icons.Filled.Star else Icons.Filled.StarBorder) { edit { LiveTvPreferences.toggleFavorite(channel.key) } })
                    add(MuiItem(stringResource(if (active != null) Res.string.livetv_rec_stop else Res.string.livetv_rec_record_now), icon = Icons.Filled.FiberManualRecord) {
                        if (active != null) { LiveTvRecorder.stop(active.id); onClose() } else panel = ChannelPanel.Record
                    })
                    add(MuiItem(stringResource(Res.string.livetv_rec_schedule), icon = Icons.Filled.Schedule) { panel = ChannelPanel.Schedule })
                    add(MuiItem(stringResource(Res.string.livetv_action_rename), icon = Icons.Filled.Edit) { panel = ChannelPanel.Rename })
                    add(MuiItem(stringResource(Res.string.livetv_action_renumber), icon = Icons.Filled.FormatListNumbered) { panel = ChannelPanel.Number })
                    add(MuiItem(stringResource(Res.string.livetv_action_change_logo), icon = Icons.Filled.Image) { panel = ChannelPanel.Logo })
                    add(MuiItem(stringResource(Res.string.livetv_action_assign_epg), icon = Icons.Filled.Tv) { panel = ChannelPanel.Guide })
                    if (canCopy) add(MuiItem(stringResource(Res.string.livetv_action_copy_to_group), icon = Icons.Filled.ContentCopy) { panel = ChannelPanel.Copy })
                    if (show != null && show.eventScheduleEstimatedEnd == null && NuvioTitleFind.canLookUp(show, channel.name)) {
                        add(MuiItem(stringResource(Res.string.livetv_fix_match), icon = Icons.Filled.Image) { panel = ChannelPanel.FixMatch })
                    }
                    add(MuiItem(stringResource(Res.string.livetv_action_hide), danger = true, icon = Icons.Filled.VisibilityOff) { panel = ChannelPanel.Visibility })
                    add(MuiItem(stringResource(Res.string.details_actions_menu_label), icon = Icons.Filled.MoreHoriz, onClick = onMore))
                })
        }
    }
}

@Composable
private fun MuiEpgPicker(channel: LiveChannel, onBack: () -> Unit, onPick: (EpgAssignment?) -> Unit) {
    val sources by LiveTvRepository.epgSources.collectAsStateWithLifecycle()
    val user by LiveTvPreferences.userState.collectAsStateWithLifecycle()
    val current = user.epgOverrides[ChannelPlacement.baseKeyOf(channel.key)]
    var query by remember { mutableStateOf("") }
    DisposableEffect(Unit) {
        LiveTvRepository.ensureSourceLists()
        onDispose { LiveTvRepository.releaseSourceLists() }
    }
    val choices = remember(sources, channel.sourceId, query) {
        val q = query.trim()
        sources.filter { it.playlistIds == null || channel.sourceId in it.playlistIds }.flatMap { source ->
            source.channels.asSequence().filter { q.isBlank() || it.displayName.contains(q, true) || it.id.contains(q, true) }
                .take(if (q.isBlank()) 40 else 200).map { source to it }.toList()
        }
    }
    MuiMenu(stringResource(Res.string.livetv_action_assign_epg), subtitle = channel.name, onClose = onBack,
        header = {
            NuvioInputField(query, { query = it }, placeholder = stringResource(Res.string.livetv_epg_search_hint),
                modifier = Modifier.padding(bottom = 8.dp))
        }, items = buildList {
            add(MuiItem(stringResource(Res.string.livetv_epg_automatic), selected = current == null) { onPick(null) })
            add(MuiItem(stringResource(Res.string.livetv_epg_none), selected = current?.isNone == true) { onPick(EpgAssignment.None) })
            choices.forEach { (source, entry) ->
                val result = EpgAssignment(source.sourceId, entry.id)
                add(MuiItem(entry.displayName, hint = source.label, selected = result == current) { onPick(result) })
            }
        })
}
