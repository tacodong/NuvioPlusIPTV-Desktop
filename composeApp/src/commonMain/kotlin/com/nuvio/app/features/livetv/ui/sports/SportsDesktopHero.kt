package com.nuvio.app.features.livetv.ui.sports

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.LiveTv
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
import com.nuvio.app.features.livetv.sports.*
import com.nuvio.app.features.livetv.ui.isHoveredOrFocused
import kotlinx.coroutines.launch

@Composable
internal fun DesktopSportsHero(
    games: List<SportsEvent>, matches: Map<String, List<ChannelMatch>>, follows: SportsFollows,
    now: Long, use24h: Boolean, hideScores: Boolean, onOpen: (SportsEvent) -> Unit,
    modifier: Modifier = Modifier, label: String? = null,
) {
    val pager = rememberPagerState { games.size }
    val scope = rememberCoroutineScope()
    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        HorizontalPager(state = pager, modifier = Modifier.fillMaxWidth().height(184.dp), key = { games[it].id }) { index ->
            val game = games[index]
            DesktopSportsHeroCard(game, matches[game.id], follows, now, use24h, hideScores, label) { onOpen(game) }
        }
        if (games.size > 1) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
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
    IconButton(onClick = onClick, enabled = enabled, interactionSource = interaction) {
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
    now: Long, use24h: Boolean, hideScores: Boolean, label: String?, onOpen: () -> Unit,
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
    Box(Modifier.fillMaxSize().padding(vertical = 3.dp).desktopSportsFrame(interaction, scaleOnHighlight = false)
        .background(featuredBrush(sides, league)).clickable(interactionSource = interaction, onClick = onOpen)) {
        Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.24f), Color.Transparent, Color.Black.copy(alpha = 0.5f)))))
        Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 11.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                DesktopSportsLeagueMark(league, 20.dp)
                HeroText(listOfNotNull(label, league?.name).joinToString(" · "), Modifier.weight(1f))
                if (live) {
                    SportsBadge("LIVE", SportsLiveRed)
                    if (!hideScores) HeroText(desktopSportsStatus(event, now, use24h, hideScores))
                }
            }
            if (sides.size == 2) {
                Row(Modifier.fillMaxWidth().weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    DesktopSportsHeroTeam(event, sides[0], sport, follows, hideScores, Modifier.weight(1f))
                    Row(Modifier.clip(desktopSportsShape).background(Color.Black.copy(alpha = 0.4f)).padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        if (showScore) {
                            DesktopSportsScore(event, sides[0], sides[1], MaterialTheme.typography.headlineMedium)
                            Text("–", color = Color.White, style = MaterialTheme.typography.titleMedium)
                            DesktopSportsScore(event, sides[1], sides[0], MaterialTheme.typography.headlineMedium)
                        } else {
                            Text(desktopSportsStatus(event, now, use24h, hideScores), color = Color.White,
                                style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1)
                        }
                    }
                    DesktopSportsHeroTeam(event, sides[1], sport, follows, hideScores, Modifier.weight(1f))
                }
            } else {
                Column(Modifier.fillMaxWidth().weight(1f), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(eventHeadline(event, league), color = Color.White, style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    event.subtitle?.let { HeroText(it) }
                    if (!live) HeroText(desktopSportsStatus(event, now, use24h, hideScores))
                }
            }
            broadcast?.let {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Filled.LiveTv, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                    HeroText(it)
                }
            }
            DesktopSportsLiveProgress(event, hideScores)
        }
    }
}

@Composable
private fun DesktopSportsHeroTeam(event: SportsEvent, side: Side, sport: Sport, follows: SportsFollows, hideScores: Boolean, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        TeamLogo(side.team, 50.dp)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(side.rankedName, Modifier.weight(1f, fill = false), color = Color.White, style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
            if (follows.followsTeam(event.leagueId, side.team.id)) DesktopSportsFollowMark()
            OffenseMarker(side, sport, !hideScores && event.state == GameState.LIVE)
        }
        if (!hideScores && sport == Sport.AMERICAN_FOOTBALL) side.record?.let { HeroText(it) }
    }
}

@Composable
private fun HeroText(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, color = Color.White.copy(alpha = 0.9f), style = MaterialTheme.typography.labelMedium,
        maxLines = 1, overflow = TextOverflow.Ellipsis)
}
