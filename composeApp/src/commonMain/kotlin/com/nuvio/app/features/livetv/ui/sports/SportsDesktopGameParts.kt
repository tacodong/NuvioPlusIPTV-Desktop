// Desktop port of Android TV SportsGameParts.kt (GameTabButton) and SportsDesign.kt (TeamBand, StatusColumn).
package com.nuvio.app.features.livetv.ui.sports

import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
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
internal fun GameTabButton(text: String, selected: Boolean, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val focused = interaction.isHoveredOrFocused()
    val shape = RoundedCornerShape(50)
    val colors = MaterialTheme.nuvio.colors
    Box(Modifier.height(32.dp).clip(shape)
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
    extra: String, offenseSport: Sport?, onClick: () -> Unit,
) {
    val c = desktopBandColor(teamColor(side.team))
    val interaction = remember { MutableInteractionSource() }
    val ink = if (dim) Color.White.copy(alpha = .75f) else Color.White
    Row(modifier.fillMaxWidth()
        .background(Brush.horizontalGradient(0f to c.copy(alpha = .92f), .7f to c.copy(alpha = .28f), 1f to c.copy(alpha = .05f)))
        .border(2.dp, if (interaction.isHoveredOrFocused()) Color.White else Color.Transparent, RoundedCornerShape(10.dp))
        .clickable(interactionSource = interaction, indication = null, onClickLabel = side.team.name, onClick = onClick)
        .padding(start = 9.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        DesktopCrest(side.team, 44.dp)
        Spacer(Modifier.width(9.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                DesktopLine(side.rankedName, 19, Modifier.weight(1f, fill = false), ink, FontWeight.ExtraBold)
                if (followed) DesktopLine(" ★", 15, color = Color(0xFFF5C400))
            }
            DesktopLine(extra, 13, color = Color.White.copy(.7f))
        }
        if (offenseSport != null) OffenseMarker(side, offenseSport, true, size = 19.dp)
        if (showScore) DesktopLine(side.score ?: "–", 34, color = ink, weight = FontWeight.Black)
    }
}

@Composable
internal fun StatusColumn(ev: SportsEvent, now: Long, use24h: Boolean, hideScores: Boolean, modifier: Modifier) {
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
        if (live) {
            Spacer(Modifier.height(6.dp))
            DesktopSportsLiveProgress(ev, hideScores)
        }
    }
}
