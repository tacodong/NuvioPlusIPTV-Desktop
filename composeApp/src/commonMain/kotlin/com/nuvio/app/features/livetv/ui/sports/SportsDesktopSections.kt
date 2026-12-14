package com.nuvio.app.features.livetv.ui.sports

import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import com.nuvio.app.features.livetv.ui.isHoveredOrFocused
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nuvio.app.core.ui.nuvio
import com.nuvio.app.features.livetv.sports.*

internal fun desktopSportsRows(page: MyTeamsPage): List<SportsRow> {
    val seen = page.heroes.mapTo(HashSet()) { it.id }
    return page.rows.mapNotNull { row ->
        val events = row.events.filter { seen.add(it.id) }
        // Preserve access to standings even when a followed team's games all appear above.
        val league = row.league ?: row.team?.let { SportsCatalog.league(it.leagueId) }
        if (events.isEmpty() && (league == null || !SportsRepository.mayHaveTable(league))) return@mapNotNull null
        val anchor = row.events.getOrNull(row.startIndex)?.id
        val index = events.indexOfFirst { it.id == anchor }.takeIf { it >= 0 }
            ?: events.indexOfFirst { it.state != GameState.POST }.takeIf { it >= 0 }
            ?: (events.size - 1).coerceAtLeast(0)
        SportsRow(row.key, row.title, row.kind, row.team, row.league, events, index)
    }
}

@Composable
internal fun DesktopMySportsHeader(row: SportsRow, tables: Map<String, Standings>, now: Long, actions: SportsActions) {
    val team = row.team
    val league = row.league ?: team?.let { SportsCatalog.league(it.leagueId) }
    val week = row.events.count { it.startMs in now..(now + 7 * 24 * 3_600_000L) || it.state == GameState.LIVE }
    val subtitle = when {
        team != null -> {
            val table = tables[team.leagueId]
            val form = table?.find(team.teamId)?.second?.form?.takeLast(5)?.uppercase()?.toList()?.joinToString(" ")
            listOfNotNull(table?.placeText(team.teamId) ?: league?.name, form?.takeIf { it.isNotBlank() }).joinToString(" · ")
        }
        row.league != null -> if (week > 0) "League you follow · $week ${if (week == 1) "game" else "games"} this week" else "League you follow"
        row.kind == SportsRow.Kind.UPCOMING -> "Games from your follows"
        else -> null
    }
    val tableLeague = league?.takeIf { SportsRepository.mayHaveTable(it) }
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(32.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
        when {
            team != null -> DesktopCrest(TeamInfo(team.leagueId, team.teamId, team.name, team.name, team.abbr, null, team.color, null, team.logo), 22.dp)
            league != null -> DesktopSportsLeagueMark(league, 20.dp)
            row.kind == SportsRow.Kind.UPCOMING -> Box(Modifier.size(10.dp).background(Color(0xFFE53935), CircleShape))
            else -> DesktopSportsFollowMark()
        }
        DesktopLine(row.title, 15, Modifier.widthIn(max = 320.dp), weight = FontWeight.Black)
        DesktopLine(subtitle.orEmpty(), 12, Modifier.weight(1f), Color(0xFF8B90A0))
        tableLeague?.let { DesktopSportsTableLink { actions.onOpenLeague(it) } }
    }
}

@Composable
internal fun SportsHubTab(label: String, selected: Boolean, onClick: () -> Unit) {
    if (!sportsDesktopSkin) return com.nuvio.app.core.ui.Chip(label, selected, onClick)
    val interaction = remember { MutableInteractionSource() }
    val active = interaction.isHoveredOrFocused()
    val accent = MaterialTheme.nuvio.colors.accent
    Box(Modifier.height(32.dp).clip(CircleShape)
        .background(if (selected) accent else Color.Transparent)
        .border(2.dp, if (active) Color.White else Color.Transparent, CircleShape)
        .clickable(interactionSource = interaction, indication = null, onClick = onClick).padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center) {
        DesktopLine(label, 12, color = if (selected) MaterialTheme.colorScheme.onPrimary else if (active) Color.White else Color(0xFFADB2C2), weight = FontWeight.Bold)
    }
}

@Composable
internal fun DesktopLeagueGroupHeader(
    name: String, live: Int, onChannels: Int?, total: Int, open: Boolean,
    onToggle: () -> Unit, onOpenLeague: (() -> Unit)?, hasTable: Boolean,
) {
    val tokens = MaterialTheme.nuvio
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.weight(1f).heightIn(min = 42.dp).clickable(onClickLabel = if (open) "Close" else "Open", onClick = onToggle),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(Icons.Filled.ExpandMore, null, Modifier.size(18.dp).rotate(if (open) 0f else -90f), tint = tokens.colors.textMuted)
            DesktopSportsSectionText(name, "$total ${if (total == 1) "game" else "games"}", Modifier.weight(1f))
        }
        if (live > 0) SportsBadge("$live live", SportsLiveRed)
        if (onChannels != null && onChannels > 0) ChannelsBadge(onChannels)
        if (onOpenLeague != null) DesktopSportsTableLink(if (hasTable) "Table" else "League", onOpenLeague)
    }
}

@Composable
private fun DesktopSportsSectionText(title: String, subtitle: String?, modifier: Modifier) {
    val tokens = MaterialTheme.nuvio
    Column(modifier) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = tokens.colors.textPrimary,
            fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        DesktopSportsSectionSubtitle(subtitle)
    }
}

@Composable
private fun DesktopSportsSectionSubtitle(subtitle: String?) {
    if (!subtitle.isNullOrBlank()) Text(subtitle, style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.nuvio.colors.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@Composable
private fun DesktopSportsTableLink(label: String = "Table", onClick: () -> Unit) {
    TextButton(onClick = onClick) {
        Text(label)
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(16.dp))
    }
}

@Composable
internal fun DesktopLiveOnChannelsRow(
    games: List<LiveOnChannel>, now: Long, use24h: Boolean, hideScores: Boolean, actions: SportsActions,
) {
    val tokens = MaterialTheme.nuvio
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Filled.LiveTv, null, Modifier.size(18.dp), tint = tokens.colors.accent)
            DesktopSportsSectionText("Live on your channels", "${games.size} available", Modifier.weight(1f))
        }
        LazyRow(contentPadding = PaddingValues(horizontal = 4.dp, vertical = 3.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(games, key = { it.event.id }) { item ->
                DesktopSportsGameCard(item.event, SportsFollows(), now, use24h, hideScores,
                    channels = item.channels, modifier = Modifier.width(222.dp), channelName = item.match.channel.name,
                    onOpenGame = { actions.onOpenGame(item.event) }) { actions.onPlay(item.match.channel, item.event.title) }
            }
        }
    }
}

/** Leave enough scroll range to put even the final fixture at the leading edge. */
@Composable
internal fun DesktopTimeline(row: SportsRow, card: @Composable (SportsEvent) -> Unit) {
    val index = row.startIndex.coerceIn(0, row.events.lastIndex.coerceAtLeast(0))
    val anchor = row.events.getOrNull(index)?.id
    val state = rememberLazyListState(initialFirstVisibleItemIndex = index)
    // Save the applied id alongside the scroll state: recycling a row must not undo manual browsing.
    var applied by rememberSaveable(row.key) { mutableStateOf<String?>(null) }
    LaunchedEffect(row.key, anchor) {
        if (anchor != null && applied != anchor) {
            state.scrollToItem(index)
            applied = anchor
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val trailing = (maxWidth - 16.dp - 222.dp).coerceAtLeast(16.dp)
        LazyRow(state = state, modifier = Modifier.fillMaxWidth().clipToBounds(),
            contentPadding = PaddingValues(start = 16.dp, end = trailing, top = 3.dp, bottom = 3.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(row.events, key = { it.id }) { card(it) }
        }
    }
}
