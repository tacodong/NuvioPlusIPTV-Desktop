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
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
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
internal fun MuiBrowseArtwork(channel: LiveChannel, program: EpgProgram?, modifier: Modifier = Modifier, logo: androidx.compose.ui.unit.Dp = 56.dp) {
    Box(modifier.clip(RoundedCornerShape(12.dp)).background(Mui.Raised), contentAlignment = Alignment.Center) {
        MuiLogo(channel.logo, logo, name = channel.name)
        program?.icon?.takeIf { it.isNotBlank() }?.let { AsyncImage(it, null, Modifier.matchParentSize(), contentScale = ContentScale.Crop) }
    }
}
