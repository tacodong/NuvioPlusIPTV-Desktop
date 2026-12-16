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
import androidx.compose.ui.platform.testTag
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
internal val GAME_WATCH_MIN_WIDTH = 300.dp
private val GAME_MAIN_MIN_WIDTH = 520.dp
private val GAME_RAIL_GAP = 18.dp
private val GAME_WIDE_GUTTERS = 84.dp
private val GAME_MAX_WIDTH = 1760.dp
private val GAME_SHORT_HEIGHT = 740.dp
// The 216dp playing header needs a little extra room before using the tall layout.
private val GAME_SHORT_PLAYING_HEIGHT = 790.dp

@Composable
internal fun GamePage(
    ev: SportsEvent, sides: List<Side>, now: Long, use24h: Boolean, hideScores: Boolean, onBack: () -> Unit,
    listState: LazyListState, tabs: List<GameTab>, tab: GameTab, onTab: (String) -> Unit,
    strip: (@Composable () -> Unit)?, scoreboard: @Composable () -> Unit, actions: @Composable () -> Unit,
    videoSlot: (@Composable (Modifier) -> Unit)?, windowInUse: Boolean,
    watchOn: LazyListScope.() -> Unit, tabContent: LazyListScope.() -> Unit,
    /** Where Back goes, as TV's GamePage `backLabel` ("‹  Calendar"). */
    backLabel: String = "Sports",
    active: Boolean = true,
) {
    val league = SportsCatalog.league(ev.leagueId)
    GamePageFocus(active) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val wide = maxWidth >= GAME_WIDE_GUTTERS + GAME_MAIN_MIN_WIDTH + GAME_RAIL_GAP + GAME_WATCH_MIN_WIDTH
            val watchWidth = ((maxWidth - GAME_WIDE_GUTTERS) * .42f)
                .coerceIn(GAME_WATCH_MIN_WIDTH, WATCH_WIDTH)
                .coerceAtMost(maxWidth - GAME_WIDE_GUTTERS - GAME_RAIL_GAP - GAME_MAIN_MIN_WIDTH)
            val backMaxWidth = maxWidth * .4f
            val short = maxHeight < if (videoSlot == null) GAME_SHORT_HEIGHT else GAME_SHORT_PLAYING_HEIGHT
            val verticalInset = if (short) 8.dp else 14.dp
            val previewHeight = if (short) (maxHeight * .2f).coerceIn(88.dp, 144.dp) else null
            // Reserve space for the navigation, pills, tabs and padding before giving the scoreboard
            // its share. In very short windows this one region scrolls rather than crushing the tabs.
            val shortScoreBudget = (maxHeight * .55f - 126.dp).coerceAtLeast(0.dp)
            val showVideo = videoSlot != null && windowInUse
            if (showVideo && sides.size == 2) TeamColourWash(sides, Modifier.fillMaxWidth().height(TEAM_WASH_HEIGHT))
            // Keep labels and their scores within a readable span on an ultrawide monitor.
            Column(Modifier.align(Alignment.TopCenter).widthIn(max = GAME_MAX_WIDTH).fillMaxSize()
                .padding(start = if (wide) 56.dp else 16.dp, end = if (wide) 28.dp else 16.dp,
                    top = verticalInset, bottom = verticalInset).focusGroup()) {
                if (!short && strip != null) {
                    strip()
                    Spacer(Modifier.height(6.dp))
                }
                Row(Modifier.padding(bottom = if (short) 2.dp else 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    // TV's top() line is 12sp; this is navigation at desktop reading distance.
                    val backFocus = rememberGameControl("back")
                    DesktopLine("‹  $backLabel", 15, Modifier.widthIn(max = backMaxWidth).then(backFocus.modifier)
                        .clickable { backFocus.requestFocus(); onBack() }.padding(vertical = if (short) 4.dp else 6.dp),
                        if (backFocus.focused) Color.White else Color(0xFFADB2C2), FontWeight.Bold)
                    Spacer(Modifier.width(10.dp))
                    DesktopLine(listOfNotNull(league?.name, ev.subtitle?.takeIf { sides.size == 2 }).joinToString(" · "),
                        14, Modifier.weight(1f), Color(0xFF8B90A0))
                    FullscreenActionButton(buttonSize = 28.dp, iconSize = 16.dp, contentColor = Color(0xFFADB2C2))
                }
                Row(Modifier.fillMaxSize()) {
                    Column(Modifier.weight(1f).fillMaxHeight()) {
                        Column(Modifier.fillMaxWidth()
                            .then(if (short) Modifier.heightIn(max = shortScoreBudget).verticalScroll(rememberScrollState()) else Modifier)) {
                            Box(Modifier.fillMaxWidth()) {
                                // The desktop surface resolves and starts the stream on attachment. Keep
                                // that same instance mounted behind the scoreboard until its first frame.
                                if (videoSlot != null) {
                                    Box(if (showVideo) Modifier.fillMaxWidth() else Modifier.matchParentSize().alpha(0f)) {
                                        GamePreviewHeader(ev, sides, hideScores, now, use24h, league?.sport ?: Sport.OTHER,
                                            videoSlot, compactHeight = previewHeight)
                                    }
                                }
                                if (!showVideo) CompositionLocalProvider(LocalCompactGameScore provides short) { scoreboard() }
                            }
                        }
                        Spacer(Modifier.height(if (short) 4.dp else 8.dp))
                        actions()
                        Spacer(Modifier.height(if (short) 2.dp else 4.dp))
                        GameTabs(tabs, tab, onTab)
                        Spacer(Modifier.height(if (short) 4.dp else 6.dp))
                        val details = rememberLazyListState()
                        val state = if (wide) details else listState
                        // Restored list positions belong to the route; jump to the top only on a tab change.
                        var lastTab by remember { mutableStateOf(tab.title) }
                        LaunchedEffect(tab.title) {
                            if (lastTab != tab.title) {
                                lastTab = tab.title
                                state.scrollToItem(0)
                            }
                        }
                        LazyColumn(Modifier.weight(1f).fillMaxWidth().testTag("desktop-game-content"), state = state,
                            verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (short && strip != null) item(key = "desktop-game-strip") { strip() }
                            tabContent()
                            if (!wide) watchOn()
                        }
                    }
                    if (wide) {
                        Spacer(Modifier.width(GAME_RAIL_GAP))
                        LazyColumn(Modifier.width(watchWidth).testTag("desktop-game-watch-rail"), state = listState,
                            verticalArrangement = Arrangement.spacedBy(8.dp), content = watchOn)
                    }
                }
            }
        }
    }
}

private val LocalCompactGameScore = staticCompositionLocalOf { false }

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
        GamePillRow(tag = "desktop-game-actions", spacing = 8.dp, verticalPadding = 4.dp) { content() }
    } else Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }
}

@Composable
internal fun ScoreboardStrip(
    ev: SportsEvent, sides: List<Side>, follows: SportsFollows, table: Standings?, extras: GameExtras?,
    matches: List<ChannelMatch>, now: Long, use24h: Boolean, hideScores: Boolean, onTeam: (TeamInfo) -> Unit,
) {
    val league = SportsCatalog.league(ev.leagueId)
    val sport = league?.sport ?: Sport.OTHER
    val compact = LocalCompactGameScore.current
    val pre = ev.state == GameState.PRE
    val networks = (listOfNotNull(matches.firstOrNull()?.channel?.name?.takeIf { pre && it.isNotBlank() }) + ev.broadcasts).distinct().take(3)
    val line = listOfNotNull(if (ev.state == GameState.POST || (pre && ev.hasTime)) dayWord(ev.startMs, now) else null,
        networks.joinToString(", ").ifBlank { null }).joinToString(" · ")
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth().height(if (compact) 96.dp else if (sides.size == 2) 124.dp else 100.dp)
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
                            offenseSport = sport.takeIf { ev.state == GameState.LIVE && !hideScores }, compact = compact) { onTeam(s.team) }
                    }
                } else {
                    DesktopLine(eventHeadline(ev, league), 19, Modifier.padding(horizontal = 12.dp))
                    ev.about?.let { Text(it, Modifier.padding(horizontal = 12.dp), fontSize = 12.sp, maxLines = 3, overflow = TextOverflow.Ellipsis) }
                }
            }
            StatusColumn(ev, now, use24h, hideScores, Modifier.width(if (compact) 128.dp else 150.dp), line)
        }
    }
}

@Composable
internal fun ChannelLine(match: ChannelMatch, sides: List<Side>, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val focused = interaction.isHoveredOrFocused()
    val shape = RoundedCornerShape(10.dp)
    val control = rememberGameControl("replay:${match.channel.key}")
    Row(Modifier.fillMaxWidth().then(control.modifier).clip(shape)
        .background(if (focused) Color.White.copy(.12f) else Color.Transparent)
        .border(2.dp, if (focused) Color.White else Color.Transparent, shape)
        .clickable(interactionSource = interaction, indication = null, onClickLabel = "Play") { control.requestFocus(); onClick() }
        .padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (sides.size == 2) {
            Row(Modifier.size(34.dp, 22.dp).clip(RoundedCornerShape(5.dp))) {
                sides.forEach { Box(Modifier.weight(1f).fillMaxHeight().background(desktopBandColor(teamColor(it.team)))) }
            }
            Spacer(Modifier.width(10.dp))
        }
        DesktopLine(match.channel.name, 14, Modifier.weight(1f).then(if (focused) Modifier.basicMarquee() else Modifier))
        Spacer(Modifier.width(10.dp))
        DesktopLine(match.how.text(), 11, Modifier.widthIn(max = 112.dp), Color(0xFF8B90A0))
    }
}
