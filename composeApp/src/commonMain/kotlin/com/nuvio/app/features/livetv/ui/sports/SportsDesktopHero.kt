package com.nuvio.app.features.livetv.ui.sports

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nuvio.app.core.ui.nuvio
import com.nuvio.app.features.livetv.sports.*
import com.nuvio.app.features.livetv.ui.isHoveredOrFocused
import kotlinx.coroutines.launch

private val desktopSportsHeroHeight = 186.dp

@Composable
internal fun DesktopMySportsHero(
    games: List<SportsEvent>, matches: Map<String, List<ChannelMatch>>, follows: SportsFollows,
    tables: Map<String, Standings>, now: Long, use24h: Boolean, hideScores: Boolean,
    actions: SportsActions, modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val wide = maxWidth >= 920.dp
        val pager = rememberPagerState { games.size }
        val id = games.getOrNull(pager.settledPage)?.leagueId
        val standings = if (wide && !hideScores && id != null) remember(id, tables, follows) {
            val league = SportsCatalog.league(id) ?: return@remember null
            val table = tables[id] ?: return@remember null
            val preview = previewRows(table, follows)
            val rows = (preview.filter { follows.followsTeam(id, it.id) } + preview)
                .distinctBy { it.id }.take(4).sortedBy { it.pos }
            if (rows.isEmpty()) null else Triple(league, table, rows)
        } else null
        val channels = if (wide && standings == null) remember(games, matches, now) {
            liveOnChannels(games.filter { it.state == GameState.LIVE }, matches, now).take(2)
        } else emptyList()
        if (standings == null && channels.isEmpty()) {
            DesktopSportsHero(games, matches, follows, now, use24h, hideScores, actions.onOpenGame, label = "Your teams", pager = pager)
        } else {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                DesktopSportsHero(games, matches, follows, now, use24h, hideScores, actions.onOpenGame,
                    Modifier.weight(1.25f), label = "Your teams", pager = pager)
                val panel = Modifier.weight(1f).height(desktopSportsHeroHeight)
                if (standings != null) {
                    val (league, table, rows) = standings
                    LeagueTablePreview(league, follows, table, rows, panel, compact = true) { actions.onOpenLeague(league) }
                } else {
                    DesktopHeroChannels(channels, actions, panel)
                }
            }
        }
    }
}

@Composable
private fun DesktopHeroChannels(games: List<LiveOnChannel>, actions: SportsActions, modifier: Modifier) {
    val tokens = MaterialTheme.nuvio
    Column(modifier.clip(desktopSportsShape).background(tokens.colors.surface).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("Live on your channels", style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold, color = tokens.colors.textPrimary)
        games.forEach { item ->
            Column(Modifier.fillMaxWidth().clip(desktopSportsShape).clickable(onClickLabel = "Watch") {
                actions.onPlay(item.match.channel, item.event.title)
            }.padding(8.dp)) {
                Text(item.event.title, style = MaterialTheme.typography.bodySmall, color = tokens.colors.textPrimary,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(item.match.channel.name, style = MaterialTheme.typography.labelMedium, color = tokens.colors.accent,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
internal fun DesktopSportsHero(
    games: List<SportsEvent>, matches: Map<String, List<ChannelMatch>>, follows: SportsFollows,
    now: Long, use24h: Boolean, hideScores: Boolean, onOpen: (SportsEvent) -> Unit,
    modifier: Modifier = Modifier, label: String? = null,
    pager: PagerState = rememberPagerState { games.size },
) {
    val scope = rememberCoroutineScope()
    Box(modifier.fillMaxWidth()) {
        HorizontalPager(state = pager, modifier = Modifier.fillMaxWidth().height(desktopSportsHeroHeight), key = { games[it].id }) { index ->
            val game = games[index]
            DesktopSportsHeroCard(game, matches[game.id], follows, now, use24h, hideScores, label, games.size > 1) { onOpen(game) }
        }
        if (games.size > 1) {
            Row(Modifier.align(Alignment.BottomEnd).padding(end = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                DesktopSportsPagerArrow(Icons.Filled.ChevronLeft, "Previous featured game", pager.currentPage > 0) {
                    scope.launch { pager.animateScrollToPage(pager.currentPage - 1) }
                }
                repeat(games.size) { index ->
                    Box(Modifier.size(if (index == pager.currentPage) 8.dp else 6.dp)
                        .background(Color.White.copy(alpha = if (index == pager.currentPage) 0.95f else 0.30f), CircleShape))
                }
                DesktopSportsPagerArrow(Icons.Filled.ChevronRight, "Next featured game", pager.currentPage < games.lastIndex) {
                    scope.launch { pager.animateScrollToPage(pager.currentPage + 1) }
                }
            }
        }
    }
}

@Composable
private fun DesktopSportsPagerArrow(icon: ImageVector, label: String, enabled: Boolean, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val highlighted = enabled && interaction.isHoveredOrFocused()
    val foreground = MaterialTheme.colorScheme.onSurface
    IconButton(modifier = Modifier.size(40.dp), onClick = onClick, enabled = enabled, interactionSource = interaction) {
        Box(
            Modifier.size(32.dp).background(foreground.copy(alpha = if (highlighted) 0.16f else 0.08f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, label, tint = foreground.copy(alpha = when {
                !enabled -> 0.45f
                highlighted -> 1f
                else -> 0.75f
            }))
        }
    }
}

@Composable
private fun DesktopSportsHeroCard(
    event: SportsEvent, found: List<ChannelMatch>?, follows: SportsFollows,
    now: Long, use24h: Boolean, hideScores: Boolean, label: String?, paging: Boolean, onOpen: () -> Unit,
) {
    val league = SportsCatalog.league(event.leagueId)
    val sport = league?.sport ?: Sport.OTHER
    val sides = event.ordered(sport)
    val live = event.state == GameState.LIVE
    val showScore = event.hasScore && !hideScores
    val interaction = remember { MutableInteractionSource() }
    val channels = found?.let { SportsMatcher.groupCopies(it) }
    val broadcast = when {
        event.state == GameState.POST -> null
        !channels.isNullOrEmpty() -> channels.first().first().channel.name +
            (if (channels.size > 1) " · +${channels.size - 1} channel${if (channels.size > 2) "s" else ""}" else "")
        channels != null -> "Not on your channels"
        else -> event.broadcasts.take(2).joinToString(", ").ifBlank { null }
    }
    val status = desktopSportsStatus(event, now, use24h, hideScores)
    Box(Modifier.fillMaxSize().desktopSportsFrame(interaction, scaleOnHighlight = false, radius = 16.dp)
        .clickable(interactionSource = interaction, indication = null, onClick = onOpen)) {
        if (sides.size == 2) {
            val left = desktopBandColor(teamColor(sides[0].team))
            val right = desktopBandColor(teamColor(sides[1].team))
            Row(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f).fillMaxHeight().background(Brush.horizontalGradient(
                    0f to left.copy(alpha = .98f), .7f to left.copy(alpha = .75f), 1f to left.copy(alpha = .45f))))
                Box(Modifier.width(2.dp).fillMaxHeight().background(Color.Black.copy(alpha = .35f)))
                Box(Modifier.weight(1f).fillMaxHeight().background(Brush.horizontalGradient(
                    0f to right.copy(alpha = .45f), .3f to right.copy(alpha = .75f), 1f to right.copy(alpha = .98f))))
            }
        } else Box(Modifier.fillMaxSize().background(featuredBrush(sides, league)))
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(46.dp)
            .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = .55f)))))
        Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                DesktopLine(if (live) "LIVE" else status, 10, Modifier.background(
                    if (live) Color(0xFFE53935) else Color.Black.copy(alpha = .4f), RoundedCornerShape(6.dp))
                    .padding(horizontal = 8.dp, vertical = 3.dp), weight = FontWeight.Black)
                Spacer(Modifier.weight(1f))
                Box(Modifier.defaultMinSize(minWidth = 30.dp, minHeight = 30.dp).background(Color.Black.copy(alpha = .3f), RoundedCornerShape(8.dp))
                    .padding(4.dp), contentAlignment = Alignment.Center) { DesktopSportsLeagueMark(league, 22.dp) }
            }
            if (sides.size == 2) {
                Row(Modifier.fillMaxWidth().weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    DesktopSportsHeroTeam(event, sides[0], sport, follows, hideScores, Modifier.weight(1f))
                    Row(Modifier.clip(desktopSportsShape).background(Color.Black.copy(alpha = 0.4f)).padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        if (showScore) {
                            DesktopSportsScore(event, sides[0], sides[1], MaterialTheme.typography.headlineMedium.copy(fontSize = 24.sp))
                            Text("–", color = Color.White, style = MaterialTheme.typography.titleMedium)
                            DesktopSportsScore(event, sides[1], sides[0], MaterialTheme.typography.headlineMedium.copy(fontSize = 24.sp))
                        } else {
                            Text(if (sport.homeFirst) "VS" else "AT", color = Color.White,
                                style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1)
                        }
                    }
                    DesktopSportsHeroTeam(event, sides[1], sport, follows, hideScores, Modifier.weight(1f), right = true)
                }
            } else {
                Column(Modifier.fillMaxWidth().weight(1f), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(eventHeadline(event, league), color = Color.White, style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    event.subtitle?.let { HeroText(it) }
                    if (!live) HeroText(desktopSportsStatus(event, now, use24h, hideScores))
                }
            }
            DesktopLine(listOfNotNull(league?.name ?: label, event.subtitle, status, broadcast).joinToString("  ·  "), 12,
                Modifier.fillMaxWidth().padding(end = if (paging) 170.dp else 0.dp))
        }
    }
}

@Composable
private fun DesktopSportsHeroTeam(event: SportsEvent, side: Side, sport: Sport, follows: SportsFollows, hideScores: Boolean, modifier: Modifier, right: Boolean = false) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        if (!right) DesktopCrest(side.team, 50.dp)
        Column(Modifier.weight(1f), horizontalAlignment = if (right) Alignment.End else Alignment.Start) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                DesktopLine(side.rankedName, 19, Modifier.weight(1f, false), weight = FontWeight.Black)
                if (follows.followsTeam(event.leagueId, side.team.id)) DesktopSportsFollowMark()
                OffenseMarker(side, sport, !hideScores && event.state == GameState.LIVE)
            }
            if (!hideScores && sport == Sport.AMERICAN_FOOTBALL) side.record?.let { HeroText(it) }
        }
        if (right) DesktopCrest(side.team, 50.dp)
    }
}

@Composable
private fun HeroText(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, color = Color.White.copy(alpha = 0.9f), style = MaterialTheme.typography.labelMedium,
        maxLines = 1, overflow = TextOverflow.Ellipsis)
}
