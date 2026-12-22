// Ported from Nuvio + IPTV for Android TV: livetv/mui/MuiFollowPage.kt (GPL-3.0-only).
@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class, androidx.compose.ui.ExperimentalComposeUiApi::class)

package com.nuvio.app.features.livetv.mui

import nuvio.composeapp.generated.resources.*
import nuvio.composeapp.generated.resources.action_close
import nuvio.composeapp.generated.resources.mfo_edit_league_list
import nuvio.composeapp.generated.resources.mfo_follow_every_game
import nuvio.composeapp.generated.resources.mfo_follow_hint
import nuvio.composeapp.generated.resources.mfo_following
import nuvio.composeapp.generated.resources.mfo_following_every_game
import nuvio.composeapp.generated.resources.mfo_from_your_guide
import nuvio.composeapp.generated.resources.mfo_leagues_n
import nuvio.composeapp.generated.resources.modern_sports_edit_hint
import nuvio.composeapp.generated.resources.mfo_loading_teams
import nuvio.composeapp.generated.resources.mfo_move_down
import nuvio.composeapp.generated.resources.mfo_move_up
import nuvio.composeapp.generated.resources.mfo_names_n
import nuvio.composeapp.generated.resources.mfo_no_teams
import nuvio.composeapp.generated.resources.mfo_nothing_yet
import nuvio.composeapp.generated.resources.modern_sports_unfollow_hint
import nuvio.composeapp.generated.resources.mfo_on_of
import nuvio.composeapp.generated.resources.mfo_order_in_sports
import nuvio.composeapp.generated.resources.mfo_pick_your_teams
import nuvio.composeapp.generated.resources.mfo_suggested
import nuvio.composeapp.generated.resources.mfo_teams_n
import nuvio.composeapp.generated.resources.mfo_turn_all_off
import nuvio.composeapp.generated.resources.mfo_turn_all_on
import com.nuvio.app.core.ui.PlatformBackHandler
import com.nuvio.app.core.ui.onDesktopHorizontalWheel
import com.nuvio.app.features.livetv.sports.SportsRows
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nuvio.app.features.livetv.sports.FollowedTeam
import com.nuvio.app.features.livetv.sports.League
import com.nuvio.app.features.livetv.sports.Sport
import com.nuvio.app.features.livetv.sports.SportsCatalog
import com.nuvio.app.features.livetv.sports.SportsFollows
import com.nuvio.app.features.livetv.sports.SportsRepository
import com.nuvio.app.features.livetv.sports.SportsSettings
import com.nuvio.app.features.livetv.sports.TeamInfo
import kotlinx.coroutines.delay

/*
 * Pick Your Teams and Edit League List (board 17): one full page with the two side by side as tabs.
 *   - Pick Your Teams: the sports on the left, the chosen sport's leagues across the top, the league's teams below.
 *     OK on a team follows it (or stops). "Following" at the top of the left side lists everything you follow,
 *     plus teams suggested from the leagues you follow. Not a search screen: everything is reached by moving.
 *   - Edit League List: the same sports on the left, the sport's leagues as rows with a switch (on = shown in
 *     Sports). Hold OK on a league to move it up or down (its place in Sports).
 */

internal enum class MuiFollowTab { TEAMS, LEAGUES }

private const val FOLLOWING_KEY = "following"
private const val TEAM_COLUMNS = 4

internal class FollowFixture(val leagues: List<League>, val teams: List<TeamInfo>)

@Composable
internal fun MuiFollowPage(start: MuiFollowTab, fixture: FollowFixture? = null, onClose: () -> Unit) {
    val follows by SportsRepository.follows.collectAsStateWithLifecycle()
    val settings by SportsRepository.settings.collectAsStateWithLifecycle()
    var query by remember { mutableStateOf("") }
    var namePrompt by remember { mutableStateOf<Boolean?>(null) }
    var orderPrompt by remember { mutableStateOf(false) }
    var tab by remember { mutableStateOf(start) }
    PlatformBackHandler(enabled = true, onBack = onClose)

    // The sports on the left: those with leagues to pick teams from (Pick Your Teams), or every sport with a league (the list).
    val order = remember(settings) { SportsCatalog.sportsOrder(settings) }
    val teamLeagues = remember(settings, follows, fixture) { fixture?.leagues?.groupBy { it.sport }?.toList() ?: teamLeaguesBySport(settings, follows, order) }
    val listLeagues = remember(settings) {
        (fixture?.leagues ?: SportsCatalog.ordered(settings)).groupBy { it.sport }.toList()
            .sortedBy { order.indexOf(it.first).let { i -> if (i < 0) 99 else i } }
    }
    val startSport = remember { if (start == MuiFollowTab.TEAMS && !follows.isEmpty) FOLLOWING_KEY else (teamLeagues.firstOrNull()?.first?.name ?: FOLLOWING_KEY) }
    var railKey by remember { mutableStateOf(startSport) }
    // The list has no "Following" entry: it starts on the first sport.
    val listKey = railKey.takeIf { k -> listLeagues.any { it.first.name == k } } ?: listLeagues.firstOrNull()?.first?.name
    val entry = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(60); runCatching { entry.requestFocus() } }

    MuiTheme { MuiScale {
        Column(
            // Level with the floating navigation pill, and starting after it, like the Sports top bar.
            Modifier.fillMaxSize().muiScreenBackground().muiSideKeysInside().muiInput()
                .muiPageFrame()
                .focusProperties { exit = { FocusRequester.Cancel } }
                .focusGroup(),
        ) {
            // ---- the title, the two tabs and Close
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    MuiText(
                        if (tab == MuiFollowTab.TEAMS) stringResource(Res.string.mfo_pick_your_teams) else stringResource(Res.string.mfo_edit_league_list),
                        size = 28, strong = true,
                    )
                    MuiText(
                        if (tab == MuiFollowTab.TEAMS) stringResource(Res.string.mfo_follow_hint) else stringResource(Res.string.modern_sports_edit_hint),
                        size = 16, color = Mui.Dim, modifier = Modifier.padding(top = 2.dp),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) {
                    MuiPill(stringResource(Res.string.mfo_pick_your_teams), tab == MuiFollowTab.TEAMS, height = 44.dp, vector = Icons.Filled.StarBorder,
                        onClick = { tab = MuiFollowTab.TEAMS })
                    MuiPill(stringResource(Res.string.mfo_edit_league_list), tab == MuiFollowTab.LEAGUES, height = 44.dp, vector = Icons.Filled.Check,
                        onClick = { tab = MuiFollowTab.LEAGUES })
                    MuiRoundButton(Icons.Filled.Close, stringResource(Res.string.action_close), size = 44.dp, onClick = onClose)
                }
            }
            if (tab == MuiFollowTab.TEAMS) com.nuvio.app.features.livetv.ui.sports.SportsSearchBar(query, { query = it }, Modifier.fillMaxWidth().padding(top = 8.dp))
            Spacer(Modifier.height(22.dp))
            Row(Modifier.fillMaxSize()) {
                // ---- the sports
                val railState = rememberLazyListState()
                LazyColumn(
                    // Coming back from the right side lands on the sport that's shown, never on its neighbour.
                    Modifier.width(250.dp).fillMaxHeight().focusProperties { enter = { entry } }.focusGroup(),
                    state = railState,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    contentPadding = PaddingValues(top = 4.dp, bottom = 40.dp, start = 4.dp, end = 4.dp),
                ) {
                    if (tab == MuiFollowTab.TEAMS) {
                        item(key = "r:$FOLLOWING_KEY") {
                            val n = follows.teams.size + (follows.pins + follows.leagues).distinct().size + follows.words.size
                            RailItem(Icons.Filled.Star, stringResource(Res.string.mfo_following), n.takeIf { it > 0 }?.toString(), railKey == FOLLOWING_KEY,
                                requester = if (railKey == FOLLOWING_KEY) entry else null) { railKey = FOLLOWING_KEY }
                        }
                        items(teamLeagues, key = { "r:${it.first.name}" }) { (sport, leagues) ->
                            val ids = leagues.mapTo(HashSet()) { it.id }
                            val n = follows.teams.count { it.leagueId in ids } + (follows.pins + follows.leagues).distinct().count { it in ids }
                            RailItem(sportVector(sport), stringResource(sport.labelRes), n.takeIf { it > 0 }?.toString(), railKey == sport.name,
                                requester = if (railKey == sport.name) entry else null) { railKey = sport.name }
                        }
                    } else {
                        items(listLeagues, key = { "l:${it.first.name}" }) { (sport, leagues) ->
                            val mine = SportsRepository.followedLeagueIds(follows)
                            val on = leagues.count { it.id in mine || SportsCatalog.shown(it, settings) }
                            RailItem(sportVector(sport), stringResource(sport.labelRes), "$on/${leagues.size}", listKey == sport.name,
                                requester = if (listKey == sport.name) entry else null) { railKey = sport.name }
                        }
                    }
                }
                Spacer(Modifier.width(26.dp))
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    when {
                        tab == MuiFollowTab.TEAMS && query.isNotBlank() -> SportsPicker(query, teamLeagues.flatMap { it.second }, follows)
                        tab == MuiFollowTab.LEAGUES -> {
                            val pair = listLeagues.firstOrNull { it.first.name == listKey }
                            if (pair != null) LeagueListPane(pair.first, pair.second, settings, follows)
                        }
                        railKey == FOLLOWING_KEY -> FollowingPane(follows, { namePrompt = it }, { orderPrompt = true })
                        else -> {
                            val pair = teamLeagues.firstOrNull { it.first.name == railKey }
                            if (pair != null) TeamsPane(pair.first, pair.second, follows, fixture?.teams)
                        }
                    }
                }
            }
        }
    }
    namePrompt?.let { exclude ->
        MuiTextPrompt(
            title = stringResource(if (exclude) Res.string.livetv_sports_exclude_title else Res.string.livetv_sports_add_name),
            initial = "",
            hint = stringResource(if (exclude) Res.string.livetv_sports_exclude_title_hint else Res.string.livetv_sports_add_name_hint),
            onClose = { namePrompt = null },
            onDone = { name ->
                if (exclude) SportsRepository.addExcludedGuideTitle(name) else SportsRepository.addWord(name)
                namePrompt = null
            },
        )
    }
    if (orderPrompt) {
        val keys = remember(follows) { SportsRows.rowKeys(follows) }
        var moving by remember { mutableStateOf<String?>(null) }
        val selected = moving
        if (selected == null) MuiMenu(stringResource(Res.string.modern_sports_arrange), onClose = { orderPrompt = false }, items = keys.map { row ->
            MuiItem(followRowTitle(row, follows)) { moving = row }
        })
        else {
            val index = keys.indexOf(selected)
            MuiReorderMenu(followRowTitle(selected, follows), stringResource(Res.string.modern_sports_arrange),
                stringResource(Res.string.mfo_move_up), stringResource(Res.string.mfo_move_down), index > 0, index in 0 until keys.lastIndex,
                onMove = { by -> SportsRepository.moveRow(index, index + by) }, onClose = { moving = null })
        }
    }
    }
}

private fun followRowTitle(row: String, follows: SportsFollows): String = when {
    row.startsWith("t:") -> follows.teams.firstOrNull { "t:${it.key}" == row }?.name ?: row.removePrefix("t:")
    row.startsWith("l:") -> SportsCatalog.league(row.removePrefix("l:"))?.name ?: row.removePrefix("l:")
    else -> row.removePrefix("w:")
}

/** Each sport's leagues that have teams to follow: the ones on in Sports first, women's after men's; football's big ones first. */
private fun teamLeaguesBySport(settings: SportsSettings, follows: SportsFollows, order: List<Sport>): List<Pair<Sport, List<League>>> {
    val onNow = SportsRepository.activeLeagues(settings, follows).mapTo(HashSet()) { it.id }
    val ordered = SportsCatalog.ordered(settings)
    val rank = ordered.withIndex().associate { (i, l) -> l.id to i }
    val custom = settings.leagueOrder.toSet()
    return SportsRepository.allEspnLeagues().filter { !it.guideOnly }.groupBy { it.sport }.toList()
        .sortedBy { order.indexOf(it.first).let { i -> if (i < 0) 99 else i } }
        .map { (sport, list) ->
            sport to list.sortedWith(compareBy(
                { l: League -> if (l.women) 1 else 0 },
                { l: League -> if (l.id in onNow || l.id in custom) 0 else 1 },
                { l: League -> if (sport == Sport.FOOTBALL && l.id !in custom) MuiTopFootball.indexOf(l.id).let { if (it < 0) 99 else it } else 0 },
                { l: League -> rank[l.id] ?: 9_999 },
            ))
        }
}

// ------------------------------------------------------------------ the left side

@Composable
private fun RailItem(icon: ImageVector, label: String, count: String?, selected: Boolean, requester: FocusRequester?, onPick: () -> Unit) {
    MuiFocusBox(
        Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), scale = 1f, requester = requester,
        // Moving onto a sport shows it (the tabs of the game page work the same way).
        onFocusChange = { if (it) onPick() }, onClick = onPick,
    ) { focused ->
        Row(
            Modifier.fillMaxWidth().height(54.dp).clip(RoundedCornerShape(16.dp))
                .background(if (focused) Mui.Focus else if (selected) Mui.Raised else Color.Transparent)
                .drawBehind { if (selected) drawRect(Mui.accent, Offset(0f, size.height * 0.22f), Size(4.dp.toPx(), size.height * 0.56f)) }
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, null, tint = if (selected) Mui.accent else Mui.Dim, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(14.dp))
            MuiText(label, size = 18, strong = selected, color = if (selected || focused) Mui.Text else Color(0xFFCFD5DF), modifier = Modifier.weight(1f))
            if (count != null) MuiText(count, size = 14, color = Mui.Dim)
        }
    }
}

// ------------------------------------------------------------------ Pick Your Teams

@Composable
private fun TeamsPane(sport: Sport, leagues: List<League>, follows: SportsFollows, fixtureTeams: List<TeamInfo>?) {
    var leagueId by remember(sport) { mutableStateOf(leagues.firstOrNull()?.id) }
    val league = leagues.firstOrNull { it.id == leagueId } ?: leagues.firstOrNull() ?: return
    val pillReq = remember(sport) { FocusRequester() }
    Column(Modifier.fillMaxSize()) {
        // ---- the leagues across the top (a league is shown as soon as it's highlighted)
        val leaguesScroll = rememberLazyListState()
        LazyRow(
            Modifier.fillMaxWidth().onDesktopHorizontalWheel { leaguesScroll.dispatchRawDelta(it) }.muiEdgeFade(start = 0.dp, end = 48.dp).focusProperties { enter = { pillReq } }.focusGroup(),
            state = leaguesScroll,
            horizontalArrangement = Arrangement.spacedBy(9.dp),
            contentPadding = PaddingValues(start = 4.dp, end = 60.dp, top = 6.dp, bottom = 6.dp),
        ) {
            items(leagues, key = { it.id }) { l ->
                val has = l.id in follows.pins || l.id in follows.leagues || follows.teams.any { it.leagueId == l.id }
                LeaguePill(l, l.id == league.id, has, if (l.id == league.id) pillReq else null) { leagueId = l.id }
            }
        }
        Spacer(Modifier.height(14.dp))
        // ---- the league: follow every game
        val every = league.id in follows.pins || league.id in follows.leagues
        Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            val origin = remember(league.id) { leagueOrigin(league) }
            if (origin.label.isNotEmpty()) {
                if (origin.flag != null) MuiFlag(origin.flag, 26.dp) else MuiGlobe(26.dp)
                Spacer(Modifier.width(12.dp))
            }
            MuiText(league.name, size = 22, strong = true, modifier = Modifier.weight(1f))
            MuiPill(
                if (every) stringResource(Res.string.mfo_following_every_game) else stringResource(Res.string.mfo_follow_every_game), every,
                height = 40.dp, vector = if (every) Icons.Filled.Check else Icons.Filled.Add,
                onClick = {
                    // Followed with the old "every game" (league) switch: turned off there; otherwise the pin.
                    if (league.id in follows.leagues) SportsRepository.toggleLeague(league.id)
                    if (league.id in follows.pins || league.id !in follows.leagues) SportsRepository.togglePin(league.id)
                },
            )
        }
        Spacer(Modifier.height(12.dp))
        // ---- its teams
        val teams by produceState<List<TeamInfo>?>(fixtureTeams, league.id) {
            if (fixtureTeams != null) return@produceState
            value = null
            // A short wait, so moving along the leagues doesn't fetch every one passed.
            delay(300)
            value = runCatching { SportsRepository.teams(league) }.getOrDefault(emptyList()).sortedBy { it.name.lowercase() }
        }
        val list = teams
        when {
            list == null -> MuiText(stringResource(Res.string.mfo_loading_teams), size = 16, color = Mui.Dim, modifier = Modifier.padding(4.dp))
            list.isEmpty() -> MuiText(stringResource(Res.string.mfo_no_teams), size = 16, color = Mui.Dim, maxLines = 2, modifier = Modifier.padding(4.dp))
            else -> SportsColumn(spacing = 10.dp) {
                teamGrid("t:${league.id}", list, follows) { SportsRepository.toggleTeam(it) }
            }
        }
    }
}

private fun LazyListScope.teamGrid(prefix: String, list: List<TeamInfo>, follows: SportsFollows, outlined: Boolean = false, onClick: (TeamInfo) -> Unit) {
    list.chunked(TEAM_COLUMNS).forEach { row ->
        item(key = "$prefix:${row.first().key}") {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { t -> TeamCard(t, follows.followedTeam(t) != null, outlined, Modifier.weight(1f)) { onClick(t) } }
                repeat(TEAM_COLUMNS - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun TeamCard(team: TeamInfo, followed: Boolean, outlined: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    MuiFocusBox(modifier, shape = shape, scale = 1f, onClick = onClick) { focused ->
        Row(
            Modifier.fillMaxWidth().height(64.dp).clip(shape)
                .background(
                    when {
                        focused -> Mui.Focus
                        followed -> Mui.accent.copy(alpha = 0.16f)
                        outlined -> Color.Transparent
                        else -> Mui.Card
                    }
                )
                .then(if (outlined && !focused && !followed) Modifier.border(1.dp, Mui.Track, shape) else Modifier)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (LocalSportsArtwork.current) MuiTeamLogo(team, 40.dp)
            else Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) { MuiText(team.abbr, size = 14, strong = true) }
            Spacer(Modifier.width(12.dp))
            MuiText(team.name, size = 16, weight = FontWeight.SemiBold, maxLines = 2, modifier = Modifier.weight(1f))
            when {
                followed -> Icon(Icons.Filled.Star, null, tint = Mui.accent, modifier = Modifier.size(20.dp))
                outlined -> Icon(Icons.Filled.Add, null, tint = Mui.Dim, modifier = Modifier.size(20.dp))
            }
        }
    }
}

@Composable
private fun LeaguePill(league: League, selected: Boolean, followed: Boolean, requester: FocusRequester?, onPick: () -> Unit) {
    MuiFocusBox(
        shape = RoundedCornerShape(50), scale = 1.04f, ringGap = if (selected) 2.dp else 0.dp, requester = requester,
        onFocusChange = { if (it) onPick() }, onClick = onPick,
    ) { _ ->
        val fg = if (selected) Mui.onAccent else Mui.Text
        Row(
            Modifier.height(44.dp).clip(RoundedCornerShape(50)).background(if (selected) Mui.accent else Mui.Card).padding(start = 8.dp, end = 15.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val logo = if (LocalSportsArtwork.current) rememberLeagueLogo(league) else null
            Box(Modifier.size(28.dp), contentAlignment = Alignment.Center) {
                if (logo != null) MuiLeagueMark(logo, 24.dp, tint = fg, fallbackText = league.short)
                else MuiText(league.short.take(3), size = 11, weight = FontWeight.Black, color = fg)
            }
            Spacer(Modifier.width(8.dp))
            MuiText(league.name, size = 16, strong = selected, color = fg)
            if (followed) {
                Spacer(Modifier.width(8.dp))
                Box(Modifier.size(7.dp).clip(CircleShape).background(if (selected) Mui.onAccent else Mui.accent))
            }
        }
    }
}

// ------------------------------------------------------------------ Following

@Composable
private fun FollowingPane(follows: SportsFollows, addName: (Boolean) -> Unit, arrange: () -> Unit) {
    val teams = remember(follows.teams) { follows.teams.map { it.asTeam() } }
    val leagueIds = remember(follows) { (follows.pins + follows.leagues).distinct() }
    val leagues = remember(leagueIds) { leagueIds.mapNotNull { SportsCatalog.league(it) } }
    // Suggestions: teams of the leagues you follow (your teams' leagues first) that you don't follow yet.
    val suggested by produceState<List<TeamInfo>>(emptyList(), follows.teams.size, leagueIds) {
        delay(400)
        val from = (follows.teams.map { it.leagueId } + leagueIds).distinct().mapNotNull { SportsCatalog.league(it) }.filter { it.kind == com.nuvio.app.features.livetv.sports.LeagueKind.TEAMS }.take(3)
        val out = ArrayList<TeamInfo>()
        for (l in from) {
            val list = runCatching { SportsRepository.teams(l) }.getOrDefault(emptyList())
            list.filter { follows.followedTeam(it) == null }.take(4).forEach { if (out.none { o -> o.id == it.id }) out.add(it) }
            if (out.size >= 8) break
        }
        value = out.take(8)
    }
    SportsColumn(spacing = 10.dp) {
        item("manage") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MuiPill(stringResource(Res.string.livetv_sports_add_name), false, height = 40.dp, onClick = { addName(false) })
                MuiPill(stringResource(Res.string.livetv_sports_exclude_title), false, height = 40.dp, onClick = { addName(true) })
                if (SportsRows.rowKeys(follows).size > 1) MuiPill(stringResource(Res.string.modern_sports_arrange), false, height = 40.dp, onClick = arrange)
            }
        }
        if (follows.isEmpty) item("empty") {
            MuiText(stringResource(Res.string.mfo_nothing_yet), size = 18, color = Mui.Dim, maxLines = 3)
        }
        items(follows.excludedGuideTitles, key = { "excluded:$it" }) { phrase ->
            WordCard(phrase, Modifier.fillMaxWidth()) { SportsRepository.removeExcludedGuideTitle(phrase) }
        }
        if (teams.isNotEmpty()) {
            item(key = "h:teams") { PaneHeading(stringResource(Res.string.mfo_teams_n, teams.size), stringResource(Res.string.modern_sports_unfollow_hint)) }
            teamGrid("f", teams, follows) { SportsRepository.toggleTeam(it) }
        }
        if (leagues.isNotEmpty()) {
            item(key = "h:leagues") { PaneHeading(stringResource(Res.string.mfo_leagues_n, leagues.size), if (teams.isEmpty()) stringResource(Res.string.modern_sports_unfollow_hint) else null) }
            leagues.chunked(TEAM_COLUMNS).forEach { row ->
                item(key = "fl:${row.first().id}") {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        row.forEach { l ->
                            FollowedLeagueCard(l, Modifier.weight(1f)) {
                                if (l.id in follows.leagues) SportsRepository.toggleLeague(l.id)
                                if (l.id in follows.pins) SportsRepository.togglePin(l.id)
                            }
                        }
                        repeat(TEAM_COLUMNS - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
        if (follows.words.isNotEmpty()) {
            item(key = "h:words") { PaneHeading(stringResource(Res.string.mfo_names_n, follows.words.size), null) }
            follows.words.chunked(TEAM_COLUMNS).forEach { row ->
                item(key = "fw:${row.first()}") {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        row.forEach { w -> WordCard(w, Modifier.weight(1f)) { SportsRepository.removeWord(w) } }
                        repeat(TEAM_COLUMNS - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
        if (suggested.isNotEmpty()) {
            item(key = "h:sug") { PaneHeading(stringResource(Res.string.mfo_suggested), null) }
            teamGrid("s", suggested, follows, outlined = true) { SportsRepository.toggleTeam(it) }
        }
    }
}

private fun FollowedTeam.asTeam(): TeamInfo = TeamInfo(leagueId, teamId, name, name, abbr, null, color, null, logo)

@Composable
private fun PaneHeading(text: String, hint: String?) {
    Row(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        MuiText(text.uppercase(), size = 14, weight = FontWeight.Bold, color = Color(0xFF8F98A8), modifier = Modifier.weight(1f))
        if (hint != null) MuiText(hint, size = 14, color = Mui.Dim)
    }
}

@Composable
private fun FollowedLeagueCard(league: League, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    MuiFocusBox(modifier, shape = shape, scale = 1f, onClick = onClick) { focused ->
        Row(
            Modifier.fillMaxWidth().height(64.dp).clip(shape).background(if (focused) Mui.Focus else Mui.accent.copy(alpha = 0.16f)).padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val logo = if (LocalSportsArtwork.current) rememberLeagueLogo(league) else null
            Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                if (logo != null) MuiLeagueMark(logo, 34.dp, fallbackText = league.short)
                else MuiText(league.short.take(4), size = 13, weight = FontWeight.Black)
            }
            Spacer(Modifier.width(12.dp))
            MuiText(league.name, size = 16, weight = FontWeight.SemiBold, maxLines = 2, modifier = Modifier.weight(1f))
            Icon(Icons.Filled.Star, null, tint = Mui.accent, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
private fun WordCard(word: String, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    MuiFocusBox(modifier, shape = shape, scale = 1f, onClick = onClick) { focused ->
        Row(
            Modifier.fillMaxWidth().height(64.dp).clip(shape).background(if (focused) Mui.Focus else Mui.accent.copy(alpha = 0.16f)).padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MuiText(word, size = 16, weight = FontWeight.SemiBold, maxLines = 2, modifier = Modifier.weight(1f))
            Icon(Icons.Filled.Star, null, tint = Mui.accent, modifier = Modifier.size(20.dp))
        }
    }
}

// ------------------------------------------------------------------ Edit League List

@Composable
private fun LeagueListPane(sport: Sport, leagues: List<League>, settings: SportsSettings, follows: SportsFollows) {
    val mine = remember(follows) { SportsRepository.followedLeagueIds(follows) }
    var moving by remember { mutableStateOf<League?>(null) }
    val on = leagues.count { it.id in mine || SportsCatalog.shown(it, settings) }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                MuiText(stringResource(sport.labelRes), size = 22, strong = true)
                MuiText(stringResource(Res.string.mfo_on_of, on, leagues.size), size = 15, color = Mui.Dim)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                MuiPill(stringResource(Res.string.mfo_turn_all_on), false, height = 40.dp,
                    onClick = { SportsRepository.updateSettings { SportsCatalog.setShown(leagues, true, mine, it) } })
                MuiPill(stringResource(Res.string.mfo_turn_all_off), false, height = 40.dp,
                    onClick = { SportsRepository.updateSettings { SportsCatalog.setShown(leagues, false, mine, it) } })
            }
        }
        Spacer(Modifier.height(12.dp))
        SportsColumn(spacing = 4.dp) {
            itemsIndexed(leagues, key = { _, l -> l.id }) { _, l ->
                val following = l.id in mine
                LeagueSwitchRow(
                    l, on = following || SportsCatalog.shown(l, settings), following = following,
                    onLong = { moving = l },
                    onClick = { if (!following) SportsRepository.updateSettings { SportsCatalog.toggleShown(l, it) } },
                )
            }
        }
    }
    moving?.let { l ->
        val i = leagues.indexOfFirst { it.id == l.id }
        MuiReorderMenu(
            title = l.name, subtitle = stringResource(Res.string.mfo_order_in_sports),
            backLabel = stringResource(Res.string.mfo_move_up), forwardLabel = stringResource(Res.string.mfo_move_down),
            canBack = i > 0, canForward = i in 0 until leagues.lastIndex,
            onMove = { by -> SportsRepository.updateSettings { SportsCatalog.moveLeague(l, by, it) } },
            onClose = { moving = null },
        )
    }
}

@Composable
private fun LeagueSwitchRow(league: League, on: Boolean, following: Boolean, onLong: () -> Unit, onClick: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    MuiFocusBox(Modifier.fillMaxWidth(), shape = shape, scale = 1f, onLong = onLong, onClick = onClick) { focused ->
        Row(
            Modifier.fillMaxWidth().height(58.dp).clip(shape).background(if (focused) Mui.Focus else Color.Transparent).padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val logo = if (LocalSportsArtwork.current) rememberLeagueLogo(league) else null
            Box(
                Modifier.size(34.dp).clip(CircleShape).background(if (on) Color(0xFFE6E8EC) else Mui.Raised),
                contentAlignment = Alignment.Center,
            ) {
                if (logo != null) MuiLeagueMark(logo, 24.dp, tint = if (on) Color(0xFF16243F) else Mui.Dim, fallbackText = league.short)
                else MuiText(league.short.take(3), size = 10, weight = FontWeight.Black, color = if (on) Color(0xFF16243F) else Mui.Dim)
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                MuiText(league.name, size = 18, weight = FontWeight.SemiBold, color = if (on) Mui.Text else Mui.Dim)
                val detail = when {
                    following -> stringResource(Res.string.mfo_following)
                    league.guideOnly -> stringResource(Res.string.mfo_from_your_guide)
                    else -> null
                }
                if (detail != null) MuiText(detail, size = 13, color = Mui.Dim)
            }
            MuiSwitch(on)
        }
    }
}

/** The design's small switch: the accent colour with the knob on the right when on, grey with it on the left when off. */
@Composable
private fun MuiSwitch(on: Boolean) {
    Box(
        Modifier.width(44.dp).height(24.dp).clip(RoundedCornerShape(50)).background(if (on) Mui.accent else Mui.Track),
    ) {
        Box(
            Modifier.padding(3.dp).size(18.dp).offset(x = if (on) 20.dp else 0.dp)
                .clip(CircleShape).background(if (on) Mui.onAccent else Color(0xFF8F98A8)),
        )
    }
}
