// Port of Android TV SportsScreen.kt: GamePreviewHeader, TeamColourWash and GameScoreColumn.
package com.nuvio.app.features.livetv.ui.sports

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nuvio.app.core.ui.NuvioProgressBar
import com.nuvio.app.features.livetv.sports.*

private val GAME_VIDEO_HEIGHT = 216.dp
private const val GAME_VIDEO_ASPECT_RATIO = 16f / 9f
private val GAME_SCORE_MIN_WIDTH = 144.dp
private val GAME_VIDEO_MIN_WIDTH = 160.dp
private val GAME_SCORE_GAP = 12.dp

internal val TEAM_WASH_HEIGHT = 300.dp

@Composable
internal fun GamePreviewHeader(
    ev: SportsEvent,
    sides: List<Side>,
    hideScores: Boolean,
    now: Long,
    use24h: Boolean,
    sport: Sport,
    videoSlot: @Composable (Modifier) -> Unit,
    compactHeight: Dp? = null,
) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val availableVideoWidth = maxWidth - GAME_SCORE_MIN_WIDTH - GAME_SCORE_GAP
        if (availableVideoWidth >= GAME_VIDEO_MIN_WIDTH) {
            val videoWidth = minOf((compactHeight ?: GAME_VIDEO_HEIGHT) * GAME_VIDEO_ASPECT_RATIO, availableVideoWidth)
            Row(Modifier.fillMaxWidth()) {
                videoSlot(Modifier.width(videoWidth).aspectRatio(GAME_VIDEO_ASPECT_RATIO))
                Spacer(Modifier.width(GAME_SCORE_GAP))
                GameScoreColumn(
                    ev, sides, hideScores, now, use24h, sport,
                    Modifier.weight(1f).heightIn(min = videoWidth / GAME_VIDEO_ASPECT_RATIO), compact = compactHeight != null,
                )
            }
        } else {
            val videoWidth = minOf(maxWidth, GAME_VIDEO_MIN_WIDTH)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                GameScoreColumn(ev, sides, hideScores, now, use24h, sport, Modifier.fillMaxWidth(), compact = true)
                videoSlot(Modifier.width(videoWidth).aspectRatio(GAME_VIDEO_ASPECT_RATIO))
            }
        }
    }
}

/** The two teams' colours across the top of a game page, one each side, fading out downwards. */
@Composable
internal fun TeamColourWash(sides: List<Side>, modifier: Modifier) {
    val a = desktopBandColor(teamColor(sides[0].team))
    val b = desktopBandColor(teamColor(sides[1].team))
    Box(
        modifier
            .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                drawRect(
                    androidx.compose.ui.graphics.Brush.verticalGradient(0f to Color.Black, 0.45f to Color.Black.copy(alpha = 0.7f), 1f to Color.Transparent),
                    blendMode = androidx.compose.ui.graphics.BlendMode.DstIn
                )
            }
            .background(
                androidx.compose.ui.graphics.Brush.horizontalGradient(
                    0f to a.copy(alpha = 0.78f), 0.38f to a.copy(alpha = 0.30f),
                    0.62f to b.copy(alpha = 0.30f), 1f to b.copy(alpha = 0.78f)
                )
            )
    )
}

/**
 * Beside the video on a game page: the two teams big (logo, name, record, score; the beaten side
 * dimmed), the state (LIVE clock, FINAL), and the score by period. Too narrow for that: the
 * small version (abbreviations and scores).
 */
@Composable
private fun GameScoreColumn(
    ev: SportsEvent,
    sides: List<Side>,
    hideScores: Boolean,
    now: Long,
    use24h: Boolean,
    sport: Sport,
    modifier: Modifier,
    compact: Boolean = false,
) {
    val showScore = ev.hasScore && !hideScores && ev.state != GameState.PRE
    val live = ev.state == GameState.LIVE
    BoxWithConstraints(modifier, propagateMinConstraints = true) {
        val wide = maxWidth >= 240.dp && sides.size == 2
        if (!wide) {
            Column(Modifier.fillMaxWidth().padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (sides.size == 2) {
                    sides.forEach { s ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                                DesktopCrest(s.team, 22.dp)
                                Spacer(Modifier.width(6.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(s.team.abbr.ifBlank { s.rankedName }, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    if (sport == Sport.AMERICAN_FOOTBALL && !hideScores) s.record?.let { Text(it, fontSize = 11.sp, color = Color(0xFF8B90A0)) }
                                }
                                if (s.onOffense && live && !hideScores) OffenseMarker(s, sport, true, 13.dp)
                            }
                            if (showScore) {
                                Text(s.score.orEmpty(), modifier = Modifier.padding(start = 4.dp),
                                    color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Black)
                            }
                        }
                    }
                } else {
                    Text(ev.title, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, maxLines = 3)
                }
                Text(
                    (if (live) "● " else "") + cornerStatus(ev, use24h, hideScores),
                    color = if (live) SportsLiveRed else Color(0xFF8B90A0), fontSize = 11.sp, fontWeight = FontWeight.Black, maxLines = 2
                )
                if (live) NuvioProgressBar(progress = progressOf(ev, now), height = 3.dp)
            }
            return@BoxWithConstraints
        }
        val lead = if (showScore) sides.maxByOrNull { it.score?.toDoubleOrNull() ?: 0.0 } else null
        val tied = showScore && sides[0].score == sides[1].score
        val periods = showScore && sides.any { it.periods.isNotEmpty() } && (sport != Sport.RUGBY || periodsAddUp(sides))
        Column(Modifier.fillMaxWidth().padding(start = 6.dp, end = 4.dp), verticalArrangement = Arrangement.Center) {
            sides.forEach { s ->
                val dim = showScore && !tied && s != lead && ev.state == GameState.POST
                Row(
                    Modifier.fillMaxWidth().padding(vertical = if (compact) 2.dp else 5.dp).graphicsLayer { alpha = if (dim) 0.62f else 1f },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    DesktopCrest(s.team, if (compact) 27.dp else 44.dp)
                    Spacer(Modifier.width(if (compact) 8.dp else 12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(s.rankedName, color = Color.White, fontSize = if (compact) 15.sp else 19.sp, fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (!compact) Text(
                            listOfNotNull(s.team.fullName.takeIf { it.isNotBlank() && it != s.team.name }, s.record?.takeIf { !hideScores }).joinToString(" · "),
                            color = Color.White.copy(alpha = 0.72f), fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (s.onOffense && live && !hideScores) OffenseMarker(s, sport, true, if (compact) 15.dp else 19.dp)
                    if (showScore) Text(s.score.orEmpty(), color = Color.White, fontSize = if (compact) 23.sp else 40.sp, fontWeight = FontWeight.Black)
                }
            }
            Spacer(Modifier.height(if (compact) 2.dp else 6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    (if (live) "● " else "") + cornerStatus(ev, use24h, hideScores).uppercase(),
                    color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Black, maxLines = 1,
                    modifier = Modifier.clip(RoundedCornerShape(5.dp))
                        .background(if (live) SportsLiveRed else Color.Black.copy(alpha = 0.42f))
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                )
                if (periods) {
                    Spacer(Modifier.width(10.dp))
                    DesktopLine(periodLine(sides, sport), 11, Modifier.weight(1f), Color.White.copy(alpha = 0.8f))
                }
            }
            if (live) {
                Spacer(Modifier.height(if (compact) 3.dp else 6.dp))
                NuvioProgressBar(progress = progressOf(ev, now), height = 3.dp)
            }
        }
    }
}

/** "Q1 14–3 · Q2 20–7 · Q3 8–11 · Q4 3–6": the score in each period, in the sport's team order. */
private fun periodLine(sides: List<Side>, sport: Sport): String {
    val n = sides.maxOf { it.periods.size }
    val prefix = when (sport) {
        Sport.AMERICAN_FOOTBALL -> "Q"
        Sport.BASKETBALL -> "Q"
        Sport.HOCKEY -> "P"
        Sport.FOOTBALL, Sport.RUGBY, Sport.HANDBALL -> "H"
        else -> ""
    }
    return (0 until n).joinToString(" · ") { i ->
        val label = if (prefix.isEmpty()) "${i + 1}" else if (prefix == "Q" && i >= 4) "OT" else if (prefix == "P" && i >= 3) "OT" else "$prefix${i + 1}"
        "$label ${sides[0].periods.getOrNull(i) ?: "–"}–${sides[1].periods.getOrNull(i) ?: "–"}"
    }
}
