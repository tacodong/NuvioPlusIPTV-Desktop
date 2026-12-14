// Desktop port of Android TV SportsGameParts.kt (GameTabButton) and SportsDesign.kt (TeamBand, StatusColumn).
package com.nuvio.app.features.livetv.ui.sports

import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nuvio.app.core.ui.nuvio
import com.nuvio.app.features.livetv.sports.*
import com.nuvio.app.features.livetv.ui.isHoveredOrFocused

@Composable
internal fun GameTabButton(text: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val focused = interaction.isHoveredOrFocused()
    val shape = RoundedCornerShape(50)
    val colors = MaterialTheme.nuvio.colors
    Box(modifier.height(32.dp).clip(shape)
        .background(when {
            selected -> colors.accent
            focused -> Color(0xB8282C3A)
            else -> Color(0xAD1E212C)
        })
        .border(if (focused) 2.dp else 1.dp, if (focused) Color.White else Color.White.copy(.2f), shape)
        .clickable(interactionSource = interaction, indication = null, onClick = onClick)
        .padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
        DesktopLine(text, 12, color = if (selected) colors.onAccent else Color.White, weight = FontWeight.ExtraBold)
    }
}

@Composable
internal fun TeamBand(
    side: Side, showScore: Boolean, dim: Boolean, followed: Boolean, modifier: Modifier,
    extra: String, offenseSport: Sport?, compact: Boolean = false, onClick: () -> Unit,
) {
    val c = desktopBandColor(teamColor(side.team))
    val interaction = remember { MutableInteractionSource() }
    val ink = if (dim) Color.White.copy(alpha = .75f) else Color.White
    val control = rememberGameControl("team:${side.team.id}:${side.home}")
    Row(modifier.fillMaxWidth().then(control.modifier)
        .background(Brush.horizontalGradient(0f to c.copy(alpha = .92f), .7f to c.copy(alpha = .28f), 1f to c.copy(alpha = .05f)))
        .border(2.dp, if (interaction.isHoveredOrFocused()) Color.White else Color.Transparent, RoundedCornerShape(10.dp))
        .clickable(interactionSource = interaction, indication = null, onClickLabel = side.team.name) { control.requestFocus(); onClick() }
        .padding(start = 9.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        DesktopCrest(side.team, if (compact) 34.dp else 44.dp)
        Spacer(Modifier.width(9.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                DesktopLine(side.rankedName, if (compact) 17 else 19, Modifier.weight(1f, fill = false), ink, FontWeight.ExtraBold)
                if (followed) DesktopLine(" ★", 15, color = Color(0xFFF5C400))
            }
            DesktopLine(extra, if (compact) 11 else 13, color = Color.White.copy(.7f))
        }
        if (offenseSport != null) OffenseMarker(side, offenseSport, true, size = 19.dp)
        if (showScore) DesktopLine(side.score ?: "–", if (compact) 27 else 34, color = ink, weight = FontWeight.Black)
    }
}

@Composable
internal fun StatusColumn(ev: SportsEvent, now: Long, use24h: Boolean, hideScores: Boolean, modifier: Modifier, detail: String) {
    Column(modifier.fillMaxHeight().padding(start = 11.dp, end = 12.dp), verticalArrangement = Arrangement.Center) {
        val live = ev.state == GameState.LIVE
        val state = when (ev.state) {
            GameState.LIVE -> "LIVE"
            GameState.PRE -> startLabel(ev, use24h)
            else -> cornerStatus(ev, use24h, hideScores)
        }
        SportsBadge(state, if (live) SportsLiveRed else Color.White.copy(.14f))
        Spacer(Modifier.height(4.dp))
        val clockText = when (ev.state) {
            GameState.LIVE -> if (hideScores) null else cornerStatus(ev, use24h, false)
            GameState.PRE -> if (ev.hasTime) countdownLabel(ev.startMs, now) else ev.note
            else -> null
        }
        if (!clockText.isNullOrBlank()) DesktopLine(clockText, 12, weight = FontWeight.Black)
        ev.situation?.takeIf { !hideScores }?.let { DesktopLine(it, 10, color = Color(0xFFAAB0BE)) }
        if (detail.isNotBlank()) DesktopLine(detail, 11, color = Color(0xFFADB2C2))
        if (live) {
            Spacer(Modifier.height(6.dp))
            DesktopSportsLiveProgress(ev, hideScores)
        }
    }
}

// SportsDesign.kt uses the same 32dp pill for ordinary actions and tabs.
@Composable
internal fun SportsAction(label: String, selected: Boolean, onClick: () -> Unit) {
    if (sportsDesktopSkin) {
        val control = rememberGameControl("action:$label")
        GameTabButton(label, selected, control.modifier) { control.requestFocus(); onClick() }
    } else com.nuvio.app.core.ui.Chip(label, selected, onClick)
}

// SportsGameParts.kt: GamesStrip and StripCard, with desktop hover and keyboard focus.
@Composable
internal fun DesktopGamesStrip(games: List<SportsEvent>, openId: String, use24h: Boolean, hideScores: Boolean, onOpen: (SportsEvent) -> Unit) {
    val at = games.indexOfFirst { it.id == openId }
    LazyRow(Modifier.fillMaxWidth(), state = rememberLazyListState((at - 1).coerceAtLeast(0)),
        horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(horizontal = 4.dp, vertical = 3.dp)) {
        items(games, key = { it.id }) { g ->
            StripCard(g, g.id == openId, hideScores, use24h) { if (g.id != openId) onOpen(g) }
        }
    }
}

@Composable
private fun StripCard(ev: SportsEvent, open: Boolean, hideScores: Boolean, use24h: Boolean, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val focused = interaction.isHoveredOrFocused()
    val accent = MaterialTheme.nuvio.colors.accent
    val league = SportsCatalog.league(ev.leagueId)
    val sides = ev.ordered(league?.sport ?: Sport.OTHER)
    val shape = RoundedCornerShape(10.dp)
    val showScore = ev.hasScore && !hideScores && ev.state != GameState.PRE
    val control = rememberGameControl("strip:${ev.id}")
    Column(Modifier.size(164.dp, 50.dp).then(control.modifier).clip(shape)
        .background(if (open) accent.copy(alpha = .16f) else Color(0xAD1E212C))
        .border(when {
            focused -> BorderStroke(2.dp, Color.White)
            open -> BorderStroke(1.5.dp, accent)
            else -> BorderStroke(1.dp, Color.White.copy(.2f))
        }, shape)
        .clickable(interactionSource = interaction, indication = null) { control.requestFocus(); onClick() }
        .padding(horizontal = 9.dp, vertical = 5.dp), verticalArrangement = Arrangement.SpaceBetween) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            DesktopLine(league?.name.orEmpty(), 9, Modifier.weight(1f), Color(0xFF8B90A0), FontWeight.Bold)
            val live = ev.state == GameState.LIVE
            val status = cornerStatus(ev, use24h, hideScores)
            DesktopLine(if (live) "● $status" else status, 9, color = if (live) SportsLiveRed else Color(0xFFC9CCD6), weight = FontWeight.Black)
        }
        if (sides.size == 2) {
            fun short(t: TeamInfo) = t.abbr.takeIf { it.isNotBlank() && it.length <= 5 } ?: t.name
            Row(verticalAlignment = Alignment.CenterVertically) {
                DesktopCrest(sides[0].team, 15.dp)
                Spacer(Modifier.width(4.dp))
                DesktopLine(short(sides[0].team), 11, Modifier.weight(1f, fill = false), weight = FontWeight.ExtraBold)
                if (showScore) DesktopLine(" ${sides[0].score.orEmpty()}–${sides[1].score.orEmpty()} ", 11, weight = FontWeight.Black)
                else DesktopLine("  v  ", 10, color = Color(0xFF8B90A0))
                DesktopLine(short(sides[1].team), 11, Modifier.weight(1f, fill = false), weight = FontWeight.ExtraBold)
                Spacer(Modifier.width(4.dp))
                DesktopCrest(sides[1].team, 15.dp)
            }
        } else DesktopLine(eventHeadline(ev, league), 11, weight = FontWeight.ExtraBold)
    }
}
