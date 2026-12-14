// Desktop port of Android TV SportsScreen.kt (GamePage, ScoreboardStrip and ChannelLine).
package com.nuvio.app.features.livetv.ui.sports

import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nuvio.app.core.ui.nuvio
import com.nuvio.app.features.livetv.sports.*

private val WATCH_WIDTH = 360.dp

@Composable
internal fun GamePage(
    listState: LazyListState, showingPreview: Boolean, tabs: List<GameTab>, tab: GameTab?, onTab: (String) -> Unit,
    strip: (@Composable () -> Unit)?, scoreboard: @Composable () -> Unit, actions: @Composable () -> Unit,
    preview: LazyListScope.() -> Unit, watchOn: LazyListScope.() -> Unit, tabContent: LazyListScope.() -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 900.dp
        val watchWidth = minOf(WATCH_WIDTH, maxWidth * .42f)
        val details = rememberLazyListState()
        val main = if (wide) details else listState
        LaunchedEffect(wide, showingPreview) {
            if (showingPreview) main.scrollToItem(2)
            else if (!wide) listState.scrollToItem(0)
        }
        Column(Modifier.fillMaxSize().padding(horizontal = if (wide) 28.dp else 16.dp)) {
            if (strip != null) {
                strip()
                Spacer(Modifier.height(6.dp))
            }
            Row(Modifier.fillMaxSize()) {
                LazyColumn(Modifier.weight(1f), state = main, contentPadding = PaddingValues(bottom = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    item("head") { scoreboard() }
                    item("actions") { actions() }
                    preview()
                    if (tab != null) {
                        item("tabs") {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(7.dp),
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)) {
                                items(tabs) { t -> GameTabButton(t.title, t.title == tab.title) { onTab(t.title) } }
                            }
                        }
                        tabContent()
                    }
                    if (!wide) watchOn()
                }
                if (wide) {
                    Spacer(Modifier.width(18.dp))
                    LazyColumn(Modifier.width(watchWidth), state = listState,
                        contentPadding = PaddingValues(bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
                        content = watchOn)
                }
            }
        }
    }
}

@Composable
internal fun GameActions(content: @Composable () -> Unit) {
    if (sportsDesktopSkin) {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) { content() }
    } else Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }
}

@Composable
internal fun ScoreboardStrip(
    ev: SportsEvent, sides: List<Side>, follows: SportsFollows, table: Standings?, extras: GameExtras?,
    matches: List<ChannelMatch>, now: Long, use24h: Boolean, hideScores: Boolean, onTeam: (TeamInfo) -> Unit,
) {
    val league = SportsCatalog.league(ev.leagueId)
    val sport = league?.sport ?: Sport.OTHER
    val pre = ev.state == GameState.PRE
    val networks = (listOfNotNull(matches.firstOrNull()?.channel?.name?.takeIf { pre && it.isNotBlank() }) + ev.broadcasts).distinct().take(3)
    val line = listOfNotNull(if (ev.state == GameState.POST || (pre && ev.hasTime)) dayWord(ev.startMs, now) else null,
        ev.subtitle?.takeIf { sides.size == 2 }, networks.joinToString(", ").ifBlank { null }).joinToString(" · ")
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (line.isNotBlank()) DesktopLine(line, 12, color = Color(0xFFADB2C2))
        Row(Modifier.fillMaxWidth().height(if (sides.size == 2) 124.dp else 100.dp)
            .desktopSportsFrame(remember { MutableInteractionSource() }, scaleOnHighlight = false)) {
            Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.Center) {
                if (sides.size == 2) {
                    val showScore = ev.hasScore && !hideScores
                    sides.forEachIndexed { i, s ->
                        val place = if (hideScores) null else if (pre) preGameLine(s, table, extras)
                            else table?.placeText(s.team.id)?.substringBefore(" in ")
                        TeamBand(s, showScore, showScore && desktopSportsIsTrailing(ev, s, sides[1 - i]),
                            follows.followsTeam(ev.leagueId, s.team.id), Modifier.weight(1f),
                            extra = listOfNotNull(if (hideScores) null else s.record, if (s.home) "Home" else "Away", place).joinToString(" · "),
                            offenseSport = sport.takeIf { ev.state == GameState.LIVE && !hideScores }) { onTeam(s.team) }
                    }
                } else {
                    DesktopLine(eventHeadline(ev, league), 19, Modifier.padding(horizontal = 12.dp))
                    ev.about?.let { Text(it, Modifier.padding(horizontal = 12.dp), fontSize = 12.sp, maxLines = 3, overflow = TextOverflow.Ellipsis) }
                }
            }
            StatusColumn(ev, now, use24h, hideScores, Modifier.width(150.dp))
        }
    }
}

@Composable
internal fun ChannelLine(match: ChannelMatch, sides: List<Side>, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    Row(Modifier.fillMaxWidth().desktopSportsFrame(interaction, radius = 10.dp)
        .clickable(interactionSource = interaction, indication = null, onClickLabel = "Play", onClick = onClick)
        .padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
        // The TV replay feeds usually have no artwork. Enlarge the split-colour tile for desktop.
        Box(Modifier.size(112.dp, 63.dp).clip(RoundedCornerShape(5.dp)).background(featuredBrush(sides, null)),
            contentAlignment = Alignment.Center) {
            if (sides.size == 2) Row(Modifier.fillMaxSize()) {
                sides.forEach { side ->
                    Box(Modifier.weight(1f).fillMaxHeight().background(desktopBandColor(teamColor(side.team))),
                        contentAlignment = Alignment.Center) { DesktopCrest(side.team, 34.dp) }
                }
            }
            Icon(Icons.Filled.PlayArrow, null, Modifier.background(Color.Black.copy(.65f), RoundedCornerShape(50)).padding(3.dp), tint = Color.White)
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(match.channel.name, color = Color.White, fontSize = 14.sp, lineHeight = 17.sp,
                fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            DesktopLine(listOfNotNull(match.how, match.quality).joinToString(" · "), 11, color = MaterialTheme.nuvio.colors.textSecondary)
        }
    }
}
