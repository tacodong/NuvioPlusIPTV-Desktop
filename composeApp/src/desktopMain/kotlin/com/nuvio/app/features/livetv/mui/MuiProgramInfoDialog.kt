// Ported from Nuvio + IPTV for Android TV: livetv/mui/MuiProgramInfoDialog.kt (GPL-3.0-only).
package com.nuvio.app.features.livetv.mui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.nuvio.app.features.livetv.data.LiveTvPreferences
import com.nuvio.app.features.livetv.data.LiveTvRepository
import com.nuvio.app.features.livetv.data.TitleMatchFixes
import com.nuvio.app.features.livetv.ui.FixMatchSheet
import com.nuvio.app.features.livetv.ui.NuvioTitleFind
import com.nuvio.app.features.livetv.model.*
import com.nuvio.app.features.livetv.ui.formatClock
import nuvio.composeapp.generated.resources.*
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun MuiProgramInfoDialog(channel: LiveChannel, program: EpgProgram, onClose: () -> Unit, onDetails: () -> Unit, onReplay: (() -> Unit)?) {
    val full by produceState(program, channel.key, program) {
        value = LiveTvRepository.programDetails(channel.key, program.startMs) ?: program
    }
    var fix by remember(channel.key, program.startMs) { mutableStateOf(false) }
    if (fix) {
        val series = NuvioTitleFind.seriesHint(full)
        FixMatchSheet(full.title, stringResource(Res.string.livetv_fix_match_guide_scope),
            key = TitleMatchFixes.recordingKey(full.title), initialQuery = NuvioTitleFind.queryOf(full, series),
            initialSeries = series, initialYear = NuvioTitleFind.yearOf(full, series), onDismiss = { fix = false })
        return
    }
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { muiTakeFocus(first) }
    MuiDialogFrame(program.title, subtitle = channel.name, onClose = onClose, width = 680.dp) {
        MuiText("${formatClock(program.startMs, Mui.use24h)} – ${formatClock(program.stopMs, Mui.use24h)}", size = 16, color = Mui.Dim)
        GuideProgramDescription(full)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            onReplay?.let { MuiPill(stringResource(Res.string.iptv_guide_play_from_archive), true, onClick = it) }
            MuiPill(stringResource(Res.string.mui_options), false, requester = first, onClick = onDetails)
            if (full.eventScheduleEstimatedEnd == null && NuvioTitleFind.canLookUp(full, channel.name)) {
                MuiPill(stringResource(Res.string.livetv_fix_match), false, onClick = { fix = true })
            }
            MuiPill(stringResource(Res.string.action_close), false, onClick = onClose)
        }
    }
}

@Composable
private fun GuideProgramDescription(program: EpgProgram) {
    program.descriptionText?.let { MuiText(it, Modifier.padding(vertical = 12.dp), size = 16, maxLines = 6) }
    if (program.people.isNotEmpty()) MuiText(program.people.take(8).joinToString(", "), size = 14, color = Mui.Dim)
}

@Composable
internal fun MuiBrowseArtwork(channel: LiveChannel, program: EpgProgram?, modifier: Modifier = Modifier) {
    Box(modifier.clip(RoundedCornerShape(12.dp)).background(Mui.Raised), contentAlignment = Alignment.Center) {
        MuiLogo(channel.logo, 56.dp, name = channel.name)
        program?.icon?.takeIf { it.isNotBlank() }?.let { AsyncImage(it, null, Modifier.matchParentSize(), contentScale = ContentScale.Crop) }
    }
}

@Composable
internal fun MuiShowText(channel: LiveChannel, program: EpgProgram?, now: Long, detailsLines: Int, guideSettings: LiveTvSettings? = null) {
    val settings = guideSettings ?: LiveTvPreferences.settings.collectAsStateWithLifecycle().value
    val hidden = remember(settings.guideInfoHidden) { settings.guideInfoHidden.split(',').toSet() }
    val airing = program?.isLive(now) == true
    val zone = java.time.ZoneId.systemDefault()
    val otherDay = guideSettings != null && program != null && archiveDay(program.startMs, zone) != archiveDay(now, zone)
    val status = if (guideSettings == null || program == null) null else when {
        airing -> stringResource(Res.string.livetv_tv_guide_on_now)
        otherDay -> guideDayLabel(program.startMs, now)
        program.stopMs <= now -> stringResource(Res.string.livetv_tv_guide_earlier)
        else -> stringResource(Res.string.livetv_tv_guide_later)
    }
    if ("channel" !in hidden) MuiText(listOfNotNull(channel.name, status,
        channel.sourceName.takeIf { settings.showPlaylistInInfo && it.isNotBlank() }).joinToString(" · "),
        size = if (guideSettings == null) 16 else 14, color = Mui.Dim, strong = guideSettings != null)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        if ("title" !in hidden) MuiText(program?.title ?: channel.name, modifier = Modifier.weight(1f, fill = false).testTag("modern-show-title"),
            size = 26, strong = true, maxLines = 2)
        if (airing && "tags" !in hidden) MuiLiveTag(text = stringResource(Res.string.livetv_tv_guide_live_tag))
    }
    if (program == null) {
        MuiText(stringResource(Res.string.mui_no_guide_for_this_channel), size = 15, color = Mui.Dim)
        return
    }
    val meta = listOfNotNull(
        if ("time" !in hidden) {
            val startDay = if (otherDay) "${guideDayLabel(program.startMs, now)} · " else ""
            "$startDay${formatClock(program.startMs, settings.use24HourClock)} – ${formatClock(program.stopMs, settings.use24HourClock)}"
        } else null,
        if (airing && "left" !in hidden) stringResource(Res.string.livetv_tv_guide_minutes_left, ((program.stopMs - now + 59_999) / 60_000).toInt()) else null,
        program.category.takeUnless { "category" in hidden },
        program.episode.takeIf { settings.showEpisodeNumbers },
    ).joinToString(" · ")
    if (meta.isNotBlank()) MuiText(meta, size = 15, color = if (guideSettings == null) Mui.Dim else Mui.Text.copy(alpha = .82f))
    if (airing && "progress" !in hidden) MuiProgress(program.progress(now), Modifier.widthIn(max = 320.dp).fillMaxWidth().padding(vertical = 7.dp))
    if ("description" !in hidden) program.descriptionText?.takeIf { it.isNotBlank() }?.let {
        MuiText(it, Modifier.padding(top = 4.dp), size = 15, color = Mui.Dim, maxLines = detailsLines)
    }
}
