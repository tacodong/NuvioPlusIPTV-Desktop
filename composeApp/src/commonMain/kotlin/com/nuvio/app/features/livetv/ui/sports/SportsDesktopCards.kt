package com.nuvio.app.features.livetv.ui.sports

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nuvio.app.core.ui.NuvioProgressBar
import com.nuvio.app.core.ui.nuvio
import com.nuvio.app.features.livetv.sports.*
import com.nuvio.app.features.livetv.ui.isHoveredOrFocused
import kotlinx.coroutines.delay

internal val desktopSportsShape = RoundedCornerShape(14.dp)
private val desktopSportsSurface = Color(0xAD1E212C)
private val desktopSportsDim = Color(0xFFABB1C0)
private val desktopSportsFlash = Color(0xFFFFD54A)

/** Keep league logos square, but let the desktop text fallback grow to fit its abbreviation. */
@Composable
internal fun DesktopSportsLeagueMark(league: League?, size: Dp) {
    if (league != null && SportsFeeds.leagueLogos[league.id] != null) {
        LeagueMark(league, size)
        return
    }
    Box(
        Modifier.defaultMinSize(minWidth = size, minHeight = size)
            .background(leagueColor(league), CircleShape).padding(horizontal = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = league?.short ?: "?",
            style = MaterialTheme.typography.labelSmall,
            fontSize = (size.value * 0.6f).sp,
            lineHeight = size.value.sp,
            color = Color.White,
            fontWeight = FontWeight.Black,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
internal fun Modifier.desktopSportsFrame(interaction: MutableInteractionSource, scaleOnHighlight: Boolean = true): Modifier {
    val highlighted = interaction.isHoveredOrFocused()
    val accent = MaterialTheme.nuvio.colors.accent
    return then(if (highlighted && scaleOnHighlight) Modifier.scale(1.02f) else Modifier)
        .border(if (highlighted) 2.dp else 1.dp, if (highlighted) accent else Color.White.copy(alpha = 0.2f), desktopSportsShape)
        .clip(desktopSportsShape)
        .background(desktopSportsSurface)
}

internal fun desktopSportsIsTrailing(event: SportsEvent, side: Side, opponent: Side): Boolean {
    if (event.state == GameState.POST && side.winner != opponent.winner) return !side.winner
    val score = side.score?.toIntOrNull() ?: return false
    val other = opponent.score?.toIntOrNull() ?: return false
    return score < other
}

@Composable
internal fun DesktopSportsScore(event: SportsEvent, side: Side, opponent: Side, style: TextStyle, modifier: Modifier = Modifier) {
    val score = side.score ?: return
    var lastScore by remember(event.id, side.home) { mutableStateOf(score) }
    var flash by remember(event.id, side.home) { mutableStateOf(false) }
    LaunchedEffect(score, event.state) {
        if (score != lastScore && event.state == GameState.LIVE) {
            lastScore = score
            flash = true
            delay(2_500)
        }
        lastScore = score
        flash = false
    }
    Text(score, modifier = modifier, style = style.copy(fontFeatureSettings = "tnum", fontWeight = FontWeight.Black),
        color = when {
            flash -> desktopSportsFlash
            desktopSportsIsTrailing(event, side, opponent) -> desktopSportsDim
            else -> Color.White
        }, textAlign = TextAlign.End, maxLines = 1)
}

@Composable
internal fun DesktopSportsLiveProgress(event: SportsEvent, hideScores: Boolean) {
    val progress = event.progress ?: return
    if (event.state == GameState.LIVE && !hideScores) NuvioProgressBar(progress = progress, height = 3.dp)
}

internal fun desktopSportsStatus(event: SportsEvent, now: Long, use24h: Boolean, hideScores: Boolean): String =
    if (event.state == GameState.LIVE) {
        event.status?.takeIf { !hideScores && event.source != EventSource.GUIDE }
            ?: if (hideScores) "On now" else cornerStatus(event, use24h, hideScores)
    } else whenLabel(event, now, use24h, hideScores)

internal val desktopSportsGridRowHeight = Modifier.height(IntrinsicSize.Min)

/** The hub alone opts in; detail and league screens still use the original card. */
@Composable
internal fun SportsHubGameCard(
    ev: SportsEvent, follows: SportsFollows, now: Long, use24h: Boolean, hideScores: Boolean,
    channels: Int?, modifier: Modifier = Modifier, showLeague: Boolean = true,
    onHighlights: (() -> Unit)? = null, onClick: () -> Unit,
) {
    if (sportsDesktopSkin) {
        DesktopSportsGameCard(ev, follows, now, use24h, hideScores, channels, modifier.fillMaxWidth().fillMaxHeight(), showLeague, onHighlights, gridFooter = true, onClick = onClick)
    } else {
        GameCard(ev, follows, now, use24h, hideScores, channels, modifier, showLeague, onHighlights, onClick)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun DesktopSportsGameCard(
    ev: SportsEvent, follows: SportsFollows, now: Long, use24h: Boolean, hideScores: Boolean,
    channels: Int?, modifier: Modifier = Modifier, showLeague: Boolean = true,
    onHighlights: (() -> Unit)? = null, channelName: String? = null, onOpenGame: (() -> Unit)? = null,
    gridFooter: Boolean = false, onClick: () -> Unit,
) {
    val league = SportsCatalog.league(ev.leagueId)
    val sport = league?.sport ?: Sport.OTHER
    val sides = ev.ordered(sport)
    val interaction = remember { MutableInteractionSource() }
    val detailsInteraction = if (onOpenGame != null) remember { MutableInteractionSource() } else null
    val cardActive = interaction.isHoveredOrFocused()
    val detailsActive = detailsInteraction?.isHoveredOrFocused() == true
    val scoreVisible = ev.hasScore && !hideScores
    val isLive = ev.state == GameState.LIVE
    val hasReminder = ev.state == GameState.PRE && ev.hasTime
    val recording = ev.state != GameState.POST && ev.hasTime && SportsRecordings.forEvent(ev) != null
    Column(
        modifier.heightIn(min = 96.dp).desktopSportsFrame(interaction)
            .combinedClickable(interactionSource = interaction, onClickLabel = if (onOpenGame != null || channelName != null) "Watch" else null,
                onLongClickLabel = if (onOpenGame != null) "Open game" else null, onLongClick = onOpenGame, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            if (isLive) SportsBadge("LIVE", SportsLiveRed)
            Text(desktopSportsStatus(ev, now, use24h, hideScores), Modifier.weight(1f), color = if (isLive) Color.White else desktopSportsDim,
                style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (recording) Icon(Icons.Filled.FiberManualRecord, "Recording set", Modifier.size(12.dp), tint = SportsLiveRed)
            if (showLeague && league != null && channelName == null) DesktopSportsLeagueMark(league, 15.dp)
            if (channels != null && channels > 0 && ev.state != GameState.POST) ChannelsBadge(channels)
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                if (sides.size == 2) {
                    sides.forEachIndexed { index, side ->
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Box(Modifier.size(22.dp).background(teamColor(side.team).copy(alpha = 0.23f), CircleShape), contentAlignment = Alignment.Center) {
                                TeamLogo(side.team, 18.dp)
                            }
                            Text(side.rankedName, Modifier.weight(1f), color = Color.White, style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (follows.followsTeam(ev.leagueId, side.team.id)) DesktopSportsFollowMark()
                            if (!hideScores && (!scoreVisible && ev.state == GameState.PRE || sport == Sport.AMERICAN_FOOTBALL)) {
                                side.record?.let { Text(it, color = desktopSportsDim, style = MaterialTheme.typography.labelSmall, maxLines = 1) }
                            }
                            OffenseMarker(side, sport, isLive && !hideScores, size = 12.dp)
                            if (scoreVisible) DesktopSportsScore(ev, side, sides[1 - index], MaterialTheme.typography.titleSmall)
                        }
                    }
                } else {
                    Text(eventHeadline(ev, league), color = Color.White, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    (ev.subtitle ?: ev.note)?.let { DesktopSportsNote(it) }
                    if (!hideScores && ev.standings.isNotEmpty()) DesktopSportsNote(ev.standings.take(3).joinToString("  ·  ") { "${it.pos} ${it.name}".trim() })
                }
            }
            if (hasReminder && !gridFooter) ReminderBell(ev, follows.reminders.any { it.eventId == ev.id }, size = 30.dp)
        }
        val detail = channelName ?: ev.situation?.takeIf { isLive && !hideScores }
            ?: if (channels == 0 && ev.state != GameState.POST) "Not on your channels" else null
        val highlights = onHighlights?.takeIf { ev.state == GameState.POST }
        if (gridFooter) {
            Spacer(Modifier.weight(1f))
            if (detail != null || hasReminder || highlights != null) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) { detail?.let { DesktopSportsNote(it) } }
                    if (hasReminder) ReminderBell(ev, follows.reminders.any { it.eventId == ev.id }, size = 30.dp)
                    if (highlights != null) HighlightsButton(highlights)
                }
            }
        } else if (highlights != null) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) { HighlightsButton(highlights) }
        } else {
            if (onOpenGame != null) {
                Row(Modifier.fillMaxWidth().heightIn(min = 28.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Box(Modifier.weight(1f)) { detail?.let { DesktopSportsNote(it) } }
                    if (detailsInteraction != null && (cardActive || detailsActive)) DesktopGameDetailsChip(detailsInteraction, onOpenGame)
                }
            } else detail?.let { DesktopSportsNote(it) }
        }
        DesktopSportsLiveProgress(ev, hideScores)
    }
}

@Composable
private fun DesktopGameDetailsChip(interaction: MutableInteractionSource, onClick: () -> Unit) {
    val active = interaction.isHoveredOrFocused()
    val accent = MaterialTheme.nuvio.colors.accent
    Box(Modifier.heightIn(min = 28.dp).clip(CircleShape)
        .background(if (active) accent else Color.White.copy(alpha = 0.13f))
        .clickable(interactionSource = interaction, role = Role.Button, onClick = onClick).padding(horizontal = 9.dp),
        contentAlignment = Alignment.Center) {
        Text("Game details", color = if (active) MaterialTheme.colorScheme.onPrimary else Color.White,
            style = MaterialTheme.typography.labelSmall, maxLines = 1)
    }
}

@Composable
internal fun DesktopSportsFollowMark() {
    Icon(Icons.Filled.Star, "You follow this team", Modifier.size(11.dp), tint = desktopSportsFlash)
}

@Composable
private fun DesktopSportsNote(text: String) {
    Text(text, color = desktopSportsDim, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
}
