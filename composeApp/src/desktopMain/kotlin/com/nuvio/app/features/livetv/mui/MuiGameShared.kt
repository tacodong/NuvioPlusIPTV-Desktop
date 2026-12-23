// Ported from Nuvio + IPTV for Android TV: mui/MuiSports.kt (GPL-3.0-only).
package com.nuvio.app.features.livetv.mui

import androidx.compose.foundation.*
import com.nuvio.app.features.livetv.ForkService
import java.net.URLEncoder
import java.time.Instant
import java.time.ZoneOffset
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.CancellationException
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import com.nuvio.app.features.livetv.sports.probe.SportsProbeStatus
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import coil3.compose.AsyncImage
import com.nuvio.app.core.ui.*
import com.nuvio.app.features.livetv.sports.*
import com.nuvio.app.features.livetv.ui.sports.*
import nuvio.composeapp.generated.resources.*
import org.jetbrains.compose.resources.stringResource

internal fun Modifier.sportsGradient(c1: Color, c2: Color): Modifier = matchGradient(c1, c2)

internal data class EventArt(val poster: String?, val backdrop: String?)

private val gameArt = LruCache<String, EventArt>(80)

@Composable
internal fun rememberEventArt(ev: SportsEvent, league: League?, hideScores: Boolean): EventArt? {
    if (!LocalGameArtwork.current || hideScores || ev.sides.size == 2 || league?.kind != LeagueKind.EVENT) return null
    val art by produceState(gameArt.get(ev.id), ev.id) {
        if (value != null) return@produceState
        val id = ev.id.takeIf { it.startsWith("tsdb:") }?.substringAfterLast(':')?.takeIf { it.all(Char::isDigit) }
        val call = if (id != null) "lookupevent.php?id=$id"
            else "searchevents.php?e=" + URLEncoder.encode(ev.title, Charsets.UTF_8.name())
        val url = SportsTsdbApi.url(call)
        val headers = if (ForkService.hasKey) mapOf(ForkService.HEADER to ForkService.appKey) else emptyMap()
        val parsed = try { JSONObject(SportsPlatform.get(url, headers)).optJSONArray("events") }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { null }
        if (parsed == null) return@produceState
        val day = Instant.ofEpochMilli(ev.startMs).atZone(ZoneOffset.UTC).toLocalDate()
        val row = (0 until parsed.length()).mapNotNull { parsed.optJSONObject(it) }.firstOrNull { item ->
            if (id != null) item.optString("idEvent") == id else {
                val named = listOf(item.optString("strEvent"), item.optString("strEventAlternate"))
                    .any { it.equals(ev.title, ignoreCase = true) }
                val date = runCatching { LocalDate.parse(item.optString("dateEvent")) }.getOrNull()
                named && date != null && kotlin.math.abs(ChronoUnit.DAYS.between(day, date)) <= 1L
            }
        } ?: return@produceState
        fun image(key: String) = row.optString(key).takeIf { it.startsWith("https://") || it.startsWith("http://") }
        val result = EventArt(image("strPoster"), image("strFanart") ?: image("strThumb") ?: image("strBanner"))
        if (result.poster != null || result.backdrop != null) { gameArt.put(ev.id, result); value = result }
    }
    return art
}

internal fun gameArtworkRequest(url: String, width: Int, height: Int) =
    coil3.request.ImageRequest.Builder(Context.coil).data(url.replaceFirst("http://", "https://"))
        .size(width, height).build()

@Composable
internal fun EventHero(art: EventArt?) {
    val back = art?.backdrop
    val poster = art?.poster
    var backOk by remember(back) { mutableStateOf(true) }
    var posterOk by remember(poster) { mutableStateOf(true) }
    val showBack = back != null && backOk
    val showPoster = poster != null && posterOk && poster != back
    if (!showBack && !showPoster) return
    Box(Modifier.fillMaxWidth().height(176.dp).clip(RoundedCornerShape(22.dp)).background(Mui.Raised)) {
        if (showBack && back != null) {
            AsyncImage(
                model = remember(back) { gameArtworkRequest( back, 1000, 400) },
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
                onError = { backOk = false },
            )
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color(0x99000000)))))
        }
        if (showPoster && poster != null) {
            AsyncImage(
                model = remember(poster) { gameArtworkRequest( poster, 300, 450) },
                contentDescription = null,
                contentScale = if (showBack) ContentScale.Crop else ContentScale.Fit,
                modifier = if (showBack) {
                    Modifier.align(Alignment.CenterStart).padding(12.dp).fillMaxHeight().aspectRatio(2f / 3f).clip(RoundedCornerShape(12.dp))
                } else {
                    Modifier.align(Alignment.Center).fillMaxHeight().padding(8.dp)
                },
                onError = { posterOk = false },
            )
        }
    }
}

@Composable
internal fun ChannelPlayRow(m: ChannelMatch, tag: String?, tagColor: Color, requester: FocusRequester?, modifier: Modifier = Modifier, title: String = m.channel.name, showLogo: Boolean = true, onClick: () -> Unit) {
    MuiFocusBox(Modifier.fillMaxWidth().then(modifier), shape = RoundedCornerShape(20.dp), scale = 1f, ring = false, requester = requester, onClick = onClick, fill = Mui.Raised) { focused ->
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Mui.Raised.copy(alpha = 0.6f)).padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MuiLogo(m.channel.logo.takeIf { showLogo }, 46.dp, name = title)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                MuiText(title, size = 19, weight = FontWeight.Bold)
                val detail = listOfNotNull(tag, m.quality).joinToString(" · ")
                if (detail.isNotEmpty()) MuiText(detail, size = 14, weight = FontWeight.SemiBold, color = if (tag != null) tagColor else Mui.Dim)
            }
            Box(
                Modifier.size(44.dp).clip(CircleShape).background(if (focused) Mui.accent else Mui.Track),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Filled.PlayArrow, null, tint = if (focused) Mui.onAccent else Mui.Text, modifier = Modifier.size(24.dp)) }
        }
    }
}


@Composable
internal fun GameChannelRow(channel: SportsGameChannel) {
    val row = channel.row
    val match = row.match
    val (tags, providerName) = remember(match.channel.name) { ChannelNameTags.split(match.channel.name) }
    val name = if (channel.hideScores && match.channel.sourceId == SportsAddonSource.SOURCE_ID)
        match.channel.sourceName.ifBlank { stringResource(Res.string.modern_game_channel) } else providerName
    val probe = channel.probe
    val down = probe?.status == SportsProbeStatus.UNAVAILABLE
    val issue = probe?.status in setOf(SportsProbeStatus.UNAVAILABLE, SportsProbeStatus.PROTECTED,
        SportsProbeStatus.UNVERIFIED, SportsProbeStatus.DEFERRED)
    val hideProvider = channel.hideScores && match.channel.sourceId == SportsAddonSource.SOURCE_ID
    val guide = channel.guide
    val program = match.program
    val sub = when {
        issue -> listOfNotNull(probeText(probe?.status), probe?.detail.takeUnless { channel.hideScores }).joinToString(" · ")
        channel.hideScores -> match.channel.sourceName
        guide?.kind == GuideKind.NOW -> guide.detail ?: guide.text
        guide != null -> listOfNotNull(guide.text, guide.detail).joinToString(" · ")
        else -> program?.title?.takeUnless { it == name } ?: match.channel.sourceName
    }
    val secondary = listOfNotNull(sub.takeIf(String::isNotBlank), tags.joinToString(" · ").takeIf { !hideProvider && it.isNotBlank() },
        if (row.copies > 1) "+${row.copies - 1}" else null).joinToString(" · ")
    val progress = program?.takeIf { !down && channel.now in it.startMs until it.stopMs }?.let {
        ((channel.now - it.startMs).toFloat() / (it.stopMs - it.startMs)).coerceIn(0f, 1f)
    }
    val color = when {
        down -> Color(0xFFFF9B95)
        issue -> Color(0xFFF0C36A)
        else -> Mui.Dim
    }
    MuiFocusBox(Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp), scale = 1f,
        fill = Mui.Focus, onLong = channel.onMenu, onClick = channel.onPlay) { focused ->
        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
            .background(if (focused) Color.Transparent else Mui.Raised.copy(alpha = 0.55f))) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                MuiLogo(match.channel.logo.takeUnless { hideProvider }, 42.dp, name = name)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    MuiText(name, size = 18, strong = true, maxLines = 1, color = if (down && !focused) Mui.Dim else Mui.Text)
                    if (secondary.isNotEmpty()) MuiText(secondary, size = 14, color = color, maxLines = 1,
                        modifier = Modifier.padding(top = 2.dp))
                }
                Spacer(Modifier.width(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (!match.sure && channel.live) MuiText(stringResource(Res.string.livetv_sports_maybe), size = 12, color = Mui.Dim)
                    val badge = when {
                        channel.best && !down -> Res.string.sports_channel_best
                        row.usedBackup -> Res.string.livetv_sports_used_backup
                        match.score >= 150 -> Res.string.livetv_sports_your_pick
                        else -> null
                    }
                    if (badge != null) MuiText(stringResource(badge), size = 12, strong = true, color = if (channel.best && !down) Mui.accent else Mui.Dim)
                    row.quality?.let { q ->
                        GameQualityTag(q.tier ?: q.label, q.measured)
                        q.rateBadge?.let { GameQualityTag(it, q.measured && q.reportedRateLabel == null, rate = true) }
                    }
                    channel.onMenu?.let { menu ->
                        // Keep the mouse-accessible overflow without reserving a second column.
                        Box(Modifier.size(22.dp).clip(CircleShape).clickable(onClick = menu), contentAlignment = Alignment.Center) {
                            Icon(Icons.Filled.MoreVert, stringResource(Res.string.modern_game_channel_details), tint = Mui.Dim, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
            progress?.let { fraction ->
                Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(horizontal = 10.dp)) {
                    Box(Modifier.fillMaxWidth(fraction).height(2.dp).background(Mui.accent))
                }
            }
        }
    }
}

@Composable
private fun GameQualityTag(label: String, measured: Boolean, rate: Boolean = false) {
    val shape = RoundedCornerShape(5.dp)
    val background = when (label) {
        "4K" -> Mui.accent
        "FHD" -> Color(0xFFE6E9F0)
        "HD" -> Color.White.copy(alpha = 0.24f)
        else -> Mui.Track
    }
    val guessed = Modifier.drawBehind {
        val line = 1.dp.toPx()
        drawRoundRect(Mui.Dim, topLeft = Offset(line / 2, line / 2), size = Size(size.width - line, size.height - line),
            cornerRadius = CornerRadius(5.dp.toPx()), style = Stroke(line, pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 2.dp.toPx()))))
    }
    MuiText(label, size = 12, strong = true, color = if (measured && label == "4K") Mui.onAccent else if (measured && label == "FHD") Color(0xFF141821) else Mui.Text,
        modifier = Modifier.clip(shape).then(if (!measured) guessed else if (rate) Modifier.border(1.dp, Mui.Dim, shape) else Modifier.background(background))
            .padding(horizontal = 6.dp, vertical = 2.dp))
}

@Composable
private fun probeText(status: SportsProbeStatus?): String? = when (status) {
    SportsProbeStatus.WORKING -> stringResource(Res.string.sports_channel_check_available)
    SportsProbeStatus.UNAVAILABLE -> stringResource(Res.string.sports_channel_check_unavailable)
    SportsProbeStatus.UNVERIFIED -> stringResource(Res.string.sports_channel_check_unverified)
    SportsProbeStatus.PROTECTED -> stringResource(Res.string.sports_channel_check_protected)
    SportsProbeStatus.DEFERRED -> stringResource(Res.string.sports_channel_check_unverified)
    SportsProbeStatus.CHECKING -> stringResource(Res.string.sports_channel_check_checking)
    else -> null
}

@Composable
private fun ChannelCount(title: String, count: Int) {
    MuiText(if (count > 0) "$title · $count" else title, size = 14, strong = true, color = Mui.Dim)
}

@Composable
internal fun GameChannelHeader(title: String, count: Int, bestFirst: Boolean, sortOpen: Boolean, onToggleSort: () -> Unit, controls: @Composable () -> Unit) {
    val channels = title == stringResource(Res.string.livetv_sports_watch_on)
    if (!channels) {
        GameHorizontalRow { ChannelCount(title, count); controls() }
        return
    }
    val caption = if (count > 0) {
        val order = stringResource(if (bestFirst) Res.string.msp_best_first else Res.string.msp_your_order)
        "$count ${stringResource(Res.string.mpb_channels)} · $order"
    } else stringResource(Res.string.mpb_channels)
    Column {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            MuiText(caption.uppercase(java.util.Locale.getDefault()), size = 12, strong = true,
                color = Color(0xFF8F98A8), modifier = Modifier.weight(1f), maxLines = 1)
            if (count > 0) MuiPill(stringResource(Res.string.msp_sort_recheck), sortOpen, height = 38.dp, off = Mui.Raised,
                vector = Icons.Filled.SwapVert, onClick = onToggleSort)
        }
        if (sortOpen) GameHorizontalRow { controls() }
        else if (count == 0) controls()
    }
}
