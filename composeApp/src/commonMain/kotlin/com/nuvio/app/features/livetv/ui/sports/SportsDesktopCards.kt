package com.nuvio.app.features.livetv.ui.sports

import com.nuvio.app.core.ui.onDesktopSecondaryClick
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import coil3.compose.AsyncImage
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
private val desktopSportsDim = Color(0xFF8B90A0)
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
internal fun Modifier.desktopSportsFrame(interaction: MutableInteractionSource, scaleOnHighlight: Boolean = true, radius: Dp = 14.dp): Modifier {
    val shape = RoundedCornerShape(radius)
    val highlighted = interaction.isHoveredOrFocused()
    val accent = MaterialTheme.nuvio.colors.accent
    return then(if (highlighted && scaleOnHighlight) Modifier.scale(1.02f) else Modifier)
        .border(if (highlighted) 2.dp else 1.dp, if (highlighted) accent else Color.White.copy(alpha = 0.16f), shape)
        .clip(shape)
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

@Composable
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
    LookAheadWhilePointed(ev, cardActive)
    val detailsActive = detailsInteraction?.isHoveredOrFocused() == true
    val scoreVisible = ev.hasScore && !hideScores
    val isLive = ev.state == GameState.LIVE
    val hasReminder = ev.state == GameState.PRE && ev.hasTime
    val recording = ev.state != GameState.POST && ev.hasTime && SportsRecordings.forEvent(ev) != null
    val status = desktopSportsStatus(ev, now, use24h, hideScores)
    val channel = channelName ?: ev.broadcasts.firstOrNull()
    val accent = MaterialTheme.nuvio.colors.accent
    Box(modifier.height(if (gridFooter) 108.dp else 96.dp)
        .desktopSportsFrame(interaction, radius = if (gridFooter) 14.dp else 12.dp)
        .then(if (onOpenGame != null) Modifier.onDesktopSecondaryClick(onOpenGame) else Modifier)
        .combinedClickable(interactionSource = interaction, indication = null,
            onClickLabel = if (onOpenGame != null || channelName != null) "Watch" else null,
            onLongClickLabel = if (onOpenGame != null) "Open game" else null, onLongClick = onOpenGame, onClick = onClick)) {
        Column(Modifier.fillMaxSize()) {
            if (!gridFooter) {
                Row(Modifier.fillMaxWidth().height(24.dp).padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    DesktopSportsLeagueMark(league, 14.dp)
                    DesktopLine(listOfNotNull(league?.name, ev.subtitle).joinToString(" · "), 10, Modifier.weight(1f), Color(0xFFB4B9C6))
                    if (recording) Icon(Icons.Filled.FiberManualRecord, "Recording set", Modifier.size(12.dp), tint = SportsLiveRed)
                    if (isLive) SportsBadge("LIVE", Color(0xFFE53935))
                    else if (hasReminder) {
                        val day = dayWord(ev.startMs, now)
                        if (day == "Today" || day == "Tomorrow") DesktopLine(day.uppercase(), 9,
                            Modifier.background(accent.copy(alpha = .16f), RoundedCornerShape(5.dp))
                                .border(1.dp, accent.copy(alpha = .6f), RoundedCornerShape(5.dp)).padding(horizontal = 5.dp))
                    }
                }
            }
            Row(Modifier.fillMaxWidth().weight(1f), verticalAlignment = Alignment.CenterVertically) {
                if (gridFooter && showLeague) Box(Modifier.width(48.dp).fillMaxHeight().background(Color.White.copy(alpha = .03f)),
                    contentAlignment = Alignment.Center) { DesktopSportsLeagueMark(league, 28.dp) }
                Column(Modifier.weight(1f).fillMaxHeight()) {
                    if (sides.size == 2) {
                        sides.forEachIndexed { index, side ->
                            val c = desktopBandColor(teamColor(side.team))
                            Row(Modifier.weight(1f).fillMaxWidth().background(Brush.horizontalGradient(
                                0f to c.copy(alpha = .92f), .7f to c.copy(alpha = .28f), 1f to c.copy(alpha = .05f)))
                                .padding(start = 9.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                DesktopCrest(side.team, if (gridFooter) 30.dp else 18.dp)
                                Spacer(Modifier.width(9.dp))
                                Column(Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        val dim = scoreVisible && desktopSportsIsTrailing(ev, side, sides[1 - index])
                                        DesktopLine(side.rankedName, if (gridFooter) 13 else 11, Modifier.weight(1f, false),
                                            Color.White.copy(alpha = if (dim) .75f else 1f), FontWeight.ExtraBold)
                                        if (follows.followsTeam(ev.leagueId, side.team.id)) DesktopSportsFollowMark()
                                    }
                                    if (gridFooter && !hideScores) side.record?.let { DesktopLine(it, 9, color = Color.White.copy(alpha = .65f)) }
                                }
                                OffenseMarker(side, sport, isLive && !hideScores, size = 12.dp)
                                if (scoreVisible) DesktopSportsScore(ev, side, sides[1 - index], TextStyle(fontSize = if (gridFooter) 22.sp else 14.sp))
                            }
                        }
                    } else {
                        val color = desktopBandColor(leagueColor(league))
                        Column(Modifier.fillMaxSize().background(Brush.horizontalGradient(listOf(color, Color.Transparent))).padding(horizontal = 10.dp),
                            verticalArrangement = Arrangement.Center) {
                            DesktopLine(eventHeadline(ev, league), 15, weight = FontWeight.Black)
                            if (!hideScores && ev.standings.isNotEmpty()) DesktopLine(ev.standings.take(3).joinToString("  ·  ") { "${it.pos} ${it.name}" }, 10)
                            else (ev.subtitle ?: ev.note)?.let { DesktopLine(it, 10) }
                        }
                    }
                }
                if (gridFooter) {
                    Column(Modifier.width(108.dp).padding(horizontal = 9.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        if (isLive) SportsBadge("LIVE", Color(0xFFE53935))
                        DesktopLine(status.substringBefore(" · ").takeIf { ev.state == GameState.POST } ?: status, 11, weight = FontWeight.Black)
                        if (ev.state == GameState.POST && " · " in status) DesktopLine(status.substringAfter(" · "), 10, color = desktopSportsDim)
                        if (isLive && !hideScores) ev.situation?.let { DesktopLine(it.substringAfter(" · "), 9, color = desktopSportsDim) }
                        DesktopSportsLiveProgress(ev, hideScores)
                    }
                }
            }
            Row(Modifier.fillMaxWidth().height(if (gridFooter) 32.dp else 24.dp).padding(horizontal = 7.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                if (gridFooter) {
                    if (recording) Icon(Icons.Filled.FiberManualRecord, "Recording set", Modifier.size(12.dp), tint = SportsLiveRed)
                    if (channels != null && channels > 0 && ev.state != GameState.POST) ChannelsBadge(channels)
                    DesktopLine(if (channels == 0 && ev.state != GameState.POST) "Not on your channels" else channel.orEmpty(), 10, Modifier.weight(1f), desktopSportsDim)
                } else {
                    DesktopLine(status, 10, Modifier.weight(1f), weight = FontWeight.Black)
                    if (onOpenGame != null && detailsInteraction != null && (cardActive || detailsActive)) {
                        DesktopGameDetailsChip(detailsInteraction, onOpenGame)
                    } else if (channel != null && ev.state != GameState.POST) {
                        DesktopLine(channel, 9, Modifier.widthIn(max = 72.dp).background(Color.White.copy(alpha = .1f), RoundedCornerShape(5.dp)).padding(horizontal = 5.dp))
                    }
                }
                if (hasReminder) ReminderBell(ev, follows.reminders.any { it.eventId == ev.id }, size = if (gridFooter) 30.dp else 22.dp)
                if (ev.state == GameState.POST && onHighlights != null) {
                    if (gridFooter) HighlightsButton(onHighlights)
                    else DesktopLine("Highlights", 10, Modifier.clip(CircleShape).clickable(onClick = onHighlights).padding(4.dp), accent)
                }
            }
        }
        if (!gridFooter) Box(Modifier.align(Alignment.BottomCenter)) { DesktopSportsLiveProgress(ev, hideScores) }
    }
}

internal fun desktopBandColor(c: Color): Color = lerp(c, Color(0xFF0B0C10), when {
    c.luminance() > .5f -> .5f
    c.luminance() > .25f -> .25f
    else -> .08f
})

/** Smallest text the desktop sports skin draws, in sp. */
internal const val DESKTOP_MIN_TEXT = 11

@Composable
internal fun DesktopLine(text: String, size: Int, modifier: Modifier = Modifier, color: Color = Color.White,
                         weight: FontWeight = FontWeight.SemiBold) {
    // TV sizes go down to 9sp; on a desktop screen nothing reads below 11sp.
    val shown = size.coerceAtLeast(DESKTOP_MIN_TEXT)
    Text(text, modifier, color = color, fontSize = shown.sp, lineHeight = (shown + 2).sp, fontWeight = weight,
        maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
}

@Composable
internal fun DesktopCrest(team: TeamInfo, size: Dp) {
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        val c = teamColor(team)
        if (!team.logo.isNullOrBlank()) {
            AsyncImage(team.logo, null, Modifier.fillMaxSize().background(Brush.radialGradient(
                listOf(Color.White.copy(alpha = .16f), Color.Transparent)), CircleShape))
        } else {
            Box(Modifier.size(size * .86f).background(c, CircleShape).border(1.dp, Color.White.copy(alpha = .85f), CircleShape),
                contentAlignment = Alignment.Center) {
                Text(team.abbr.ifBlank { team.name }.take(3).uppercase(), fontSize = (size.value * .26f).sp,
                    lineHeight = (size.value * .32f).sp, fontWeight = FontWeight.Black, maxLines = 1, softWrap = false,
                    color = if (c.luminance() > .55f) Color.Black else Color.White)
            }
        }
    }
}

@Composable
private fun DesktopGameDetailsChip(interaction: MutableInteractionSource, onClick: () -> Unit) {
    val active = interaction.isHoveredOrFocused()
    val accent = MaterialTheme.nuvio.colors.accent
    Box(Modifier.height(22.dp).clip(CircleShape)
        .background(if (active) accent else Color.White.copy(alpha = 0.13f))
        .clickable(interactionSource = interaction, role = Role.Button, onClick = onClick).padding(horizontal = 9.dp),
        contentAlignment = Alignment.Center) {
        Text("Game details", color = if (active) MaterialTheme.colorScheme.onPrimary else Color.White,
            style = MaterialTheme.typography.labelSmall, fontSize = 11.sp, maxLines = 1)
    }
}

@Composable
internal fun DesktopSportsFollowMark() {
    Icon(Icons.Filled.Star, "You follow this team", Modifier.size(11.dp), tint = desktopSportsFlash)
}
