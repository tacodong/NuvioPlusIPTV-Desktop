// Desktop port of Android TV SportsScreen.kt (GamePage, ScoreboardStrip and ChannelLine).
package com.nuvio.app.features.livetv.ui.sports

import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.style.TextOverflow
import com.nuvio.app.core.ui.FullscreenActionButton
import com.nuvio.app.features.livetv.ui.isHoveredOrFocused
import androidx.compose.ui.draw.alpha
import com.nuvio.app.features.livetv.sports.*

private val WATCH_WIDTH = 360.dp

@Composable
internal fun GamePage(
    ev: SportsEvent, sides: List<Side>, now: Long, use24h: Boolean, hideScores: Boolean, onBack: () -> Unit,
    listState: LazyListState, tabs: List<GameTab>, tab: GameTab, onTab: (String) -> Unit,
    strip: (@Composable () -> Unit)?, scoreboard: @Composable () -> Unit, actions: @Composable () -> Unit,
    videoSlot: (@Composable (Modifier) -> Unit)?, windowInUse: Boolean,
    watchOn: LazyListScope.() -> Unit, tabContent: LazyListScope.() -> Unit,
    /** Where Back goes, as TV's GamePage `backLabel` ("‹  Calendar"). */
    backLabel: String = "Sports",
) {
    val league = SportsCatalog.league(ev.leagueId)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 640.dp
        val watchWidth = minOf(WATCH_WIDTH, (maxWidth - 84.dp) * .42f)
        val showVideo = videoSlot != null && windowInUse
        if (showVideo && sides.size == 2) TeamColourWash(sides, Modifier.fillMaxWidth().height(TEAM_WASH_HEIGHT))
        Column(Modifier.fillMaxSize().padding(start = if (wide) 56.dp else 16.dp, end = if (wide) 28.dp else 16.dp, top = 14.dp)) {
            if (strip != null) {
                strip()
                Spacer(Modifier.height(6.dp))
            }
            Row(Modifier.padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                // TV's top() line is 12sp for a 10-foot screen; at desktop reading distance it's navigation, so body size and up.
                DesktopLine("‹  $backLabel", 15, Modifier.clickable(onClick = onBack).padding(vertical = 6.dp), Color(0xFFADB2C2), FontWeight.Bold)
                Spacer(Modifier.width(10.dp))
                DesktopLine(listOfNotNull(league?.name, ev.subtitle?.takeIf { sides.size == 2 }).joinToString(" · "),
                    14, Modifier.weight(1f), Color(0xFF8B90A0))
                FullscreenActionButton(buttonSize = 28.dp, iconSize = 16.dp, contentColor = Color(0xFFADB2C2))
            }
            val header: @Composable () -> Unit = {
                Column {
                    Box(Modifier.fillMaxWidth()) {
                        // The desktop surface resolves and starts the stream on attachment. Keep
                        // that same instance mounted behind the scoreboard until its first frame.
                        if (videoSlot != null) {
                            Box(if (showVideo) Modifier.fillMaxWidth() else Modifier.matchParentSize().alpha(0f)) {
                                GamePreviewHeader(ev, sides, hideScores, now, use24h, league?.sport ?: Sport.OTHER, videoSlot)
                            }
                        }
                        if (!showVideo) scoreboard()
                    }
                    Spacer(Modifier.height(8.dp))
                    actions()
                    Spacer(Modifier.height(4.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(7.dp),
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)) {
                        items(tabs) { t -> GameTabButton(t.title, t.title == tab.title) { onTab(t.title) } }
                    }
                    Spacer(Modifier.height(6.dp))
                }
            }
            Row(Modifier.fillMaxSize().padding(bottom = 14.dp)) {
                Column(Modifier.weight(1f).fillMaxHeight()) {
                    // Keep the player and tabs mounted while the selected panel scrolls.
                    header()
                    val details = rememberLazyListState()
                    val state = if (wide) details else listState
                    LaunchedEffect(tab.title, wide) { state.scrollToItem(0) }
                    LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = state,
                        verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        tabContent()
                        if (!wide) watchOn()
                    }
                }
                if (wide) {
                    Spacer(Modifier.width(18.dp))
                    LazyColumn(Modifier.width(watchWidth), state = listState,
                        verticalArrangement = Arrangement.spacedBy(8.dp), content = watchOn)
                }
            }
        }
    }
}

@Composable
internal fun YourChannels(onWatch: (() -> Unit)?, controls: @Composable () -> Unit) {
    Row(Modifier.padding(top = 10.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        DesktopLine("YOUR CHANNELS", 11, color = Color(0xFFC9CCD6), weight = FontWeight.Black)
        Spacer(Modifier.width(10.dp))
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
            Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (onWatch != null) SportsAction("Watch now", false, onWatch)
                controls()
            }
        }
    }
}

@Composable
internal fun ReplaysBlock(replays: List<ChannelMatch>, sides: List<Side>, onPlay: (ChannelMatch) -> Unit) {
    LazyColumn(Modifier.heightIn(max = 170.dp), verticalArrangement = Arrangement.spacedBy(4.dp),
        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp)) {
        items(replays, key = { it.channel.key }) { m -> ChannelLine(m, sides) { onPlay(m) } }
    }
}

@Composable
internal fun GameActions(content: @Composable () -> Unit) {
    if (sportsDesktopSkin) {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 6.dp, vertical = 4.dp),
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
        networks.joinToString(", ").ifBlank { null }).joinToString(" · ")
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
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
            StatusColumn(ev, now, use24h, hideScores, Modifier.width(150.dp), line)
        }
    }
}

@Composable
internal fun ChannelLine(match: ChannelMatch, sides: List<Side>, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val focused = interaction.isHoveredOrFocused()
    val shape = RoundedCornerShape(10.dp)
    Row(Modifier.fillMaxWidth().clip(shape)
        .background(if (focused) Color.White.copy(.12f) else Color.Transparent)
        .border(2.dp, if (focused) Color.White else Color.Transparent, shape)
        .clickable(interactionSource = interaction, indication = null, onClickLabel = "Play", onClick = onClick)
        .padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (sides.size == 2) {
            Row(Modifier.size(34.dp, 22.dp).clip(RoundedCornerShape(5.dp))) {
                sides.forEach { Box(Modifier.weight(1f).fillMaxHeight().background(desktopBandColor(teamColor(it.team)))) }
            }
            Spacer(Modifier.width(10.dp))
        }
        DesktopLine(match.channel.name, 14, Modifier.weight(1f).then(if (focused) Modifier.basicMarquee() else Modifier))
        Spacer(Modifier.width(10.dp))
        DesktopLine(match.how, 11, Modifier.widthIn(max = 112.dp), Color(0xFF8B90A0))
    }
}
