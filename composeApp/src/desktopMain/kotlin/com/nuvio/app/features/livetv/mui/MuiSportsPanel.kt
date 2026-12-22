// Ported from Nuvio + IPTV for Android TV: livetv/mui/MuiSportsPanel.kt (GPL-3.0-only).
package com.nuvio.app.features.livetv.mui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nuvio.app.core.ui.*
import com.nuvio.app.features.livetv.sports.*
import com.nuvio.app.features.livetv.ui.sports.*
import kotlinx.coroutines.launch
import nuvio.composeapp.generated.resources.*
import org.jetbrains.compose.resources.stringResource

import java.util.*
import com.nuvio.app.features.livetv.ui.formatClock

@Composable
internal fun PanelScoreBand(ev: SportsEvent, now: Long, use24h: Boolean, hideScores: Boolean) {
    val league = SportsCatalog.league(ev.leagueId)
    val sport = league?.sport ?: Sport.OTHER
    val sides = ev.ordered(sport)
    val two = sides.size == 2 && sport != Sport.TENNIS
    val c1 = if (two) { if (LocalSportsArtwork.current) rememberTeamPaint(sides[0].team) else teamColor(sides[0].team) } else officialLeagueColor(league)
    val c2 = if (two) { if (LocalSportsArtwork.current) rememberTeamPaint(sides[1].team) else teamColor(sides[1].team) } else companion(officialLeagueColor(league))
    Row(
        Modifier.fillMaxWidth().height(104.dp).clip(RoundedCornerShape(16.dp)).matchGradient(c1, c2).padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (two) { if (LocalSportsArtwork.current) MuiTeamLogo(sides[0].team, 56.dp) else LocalSportsCrest.current?.invoke(sides[0].team, 56.dp) }
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            val status = when (ev.state) {
                GameState.LIVE -> listOf(stringResource(Res.string.mpb_live).uppercase(Locale.getDefault()), ev.status.takeUnless { hideScores }).filter { !it.isNullOrBlank() }.joinToString(" · ")
                GameState.PRE -> listOfNotNull(
                    startLabel(ev, use24h).takeIf { !ev.hasTime || !sameDay(ev.startMs, now) },
                    countdownLabel( ev.startMs, now).takeIf { ev.hasTime && ev.startMs - now < 24 * 3_600_000L },
                ).joinToString(" · ").uppercase(Locale.getDefault())
                else -> cornerStatus(ev, use24h, hideScores).uppercase(Locale.getDefault())
            }
            if (status.isNotBlank()) MuiText(status, size = 12, weight = FontWeight.Bold, color = if (ev.state == GameState.LIVE) Color(0xFFFFB3B5) else Color(0xFFCFD5DF))
            when {
                !two -> MuiText(ev.title, size = 18, strong = true, maxLines = 2)
                ev.hasScore && !hideScores -> MuiText("${sides[0].score} – ${sides[1].score}", size = 32, weight = FontWeight.Black)
                ev.state == GameState.PRE && ev.hasTime -> MuiText(formatClock(ev.startMs, use24h), size = 28, weight = FontWeight.Black)
                else -> MuiText("vs", size = 24, weight = FontWeight.Black)
            }
            league?.let { SpotlightChip(it.name) }
        }
        if (two) { if (LocalSportsArtwork.current) MuiTeamLogo(sides[1].team, 56.dp) else LocalSportsCrest.current?.invoke(sides[1].team, 56.dp) }
    }
}

private fun sameDay(a: Long, b: Long): Boolean {
    val ca = java.util.Calendar.getInstance().apply { timeInMillis = a }
    val cb = java.util.Calendar.getInstance().apply { timeInMillis = b }
    return ca.get(java.util.Calendar.YEAR) == cb.get(java.util.Calendar.YEAR) && ca.get(java.util.Calendar.DAY_OF_YEAR) == cb.get(java.util.Calendar.DAY_OF_YEAR)
}

/**
 * Board 36: a game with no table (a cup tie, a fight): your channels that have it, each saying whether it shows the
 * game at its time or has something else on now, with its quality.
 */

@Composable
internal fun MuiSportsLeague(leagueId: String, onBack: () -> Unit, actions: SportsActions, modifier: Modifier) {
    val repo = SportsRepository
    val fixture = LocalSportsHubFixture.current
    val league = fixture?.leagues?.firstOrNull { it.id == leagueId } ?: SportsCatalog.league(leagueId)
    if (fixture == null) SportsViewingEffect(repo::setViewing)
    val follows = fixture?.follows ?: repo.follows.collectAsStateWithLifecycle().value
    val settings = fixture?.settings ?: repo.settings.collectAsStateWithLifecycle().value
    val known = fixture?.events ?: repo.listingKnown.collectAsStateWithLifecycle().value
    val scheduled by repo.scheduledGuideLeagues.collectAsStateWithLifecycle()
    val matches = fixture?.matches ?: repo.matches.collectAsStateWithLifecycle().value
    val tables = fixture?.standings ?: repo.standings.collectAsStateWithLifecycle().value
    val screenActive = LocalScreenActive.current
    val use24h = use24h()
    val now = fixture?.now ?: produceState(com.nuvio.app.features.livetv.model.LiveTvClock.nowMs()) {
        while (true) { value = com.nuvio.app.features.livetv.model.LiveTvClock.nowMs(); kotlinx.coroutines.delay(30_000) }
    }.value
    val dates = rememberCardDates(now)
    val badges = remember { LeagueBadgeWindow<coil3.Image>() }
    val showTable = !settings.hideScores && league != null && (fixture?.standings?.containsKey(leagueId) ?: repo.mayHaveTable(league))
    var tableMode by rememberSaveable(leagueId) { mutableStateOf(true) }
    var view by rememberSaveable(leagueId) { mutableStateOf(StandingsView.DIVISION) }
    var conference by rememberSaveable(leagueId) { mutableStateOf<String?>(null) }
    var team by remember { mutableStateOf<TeamInfo?>(null) }
    var menu by remember { mutableStateOf<SportsEvent?>(null) }
    var loading by remember(leagueId) { mutableStateOf(true) }
    LaunchedEffect(leagueId, showTable) {
        if (showTable && fixture == null) {
            loading = true
            repo.standings(leagueId)
            loading = false
        } else team = null
    }
    val table = tables[leagueId]
    LaunchedEffect(table) {
        if (table?.groupTabs == true && conference !in table.tabs) {
            conference = follows.teams.firstNotNullOfOrNull { t -> table.find(t.teamId)?.first?.let(table::tabOf) } ?: table.tabs.firstOrNull()
        }
    }
    val games by produceState(emptyList<SportsEvent>(), known, leagueId, follows, now / 60_000) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            SportsEventListings.visibleKnown(known.filter { it.leagueId == leagueId && it.startMs > now - 3 * 86_400_000L }, follows, now).sortedBy { it.startMs }.take(80)
        }
    }
    val close = { when { team != null -> team = null; menu != null -> menu = null; else -> onBack() } }
    PlatformBackHandler(enabled = screenActive, onBack = close)
    MuiTheme {
        MuiScale {
            Column(modifier.fillMaxSize().muiScreenBackground().muiInput().muiPageFrame(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    MuiRoundButton(Icons.Filled.ArrowBack, stringResource(Res.string.action_close), onClick = close)
                    if (league != null) SportsLeagueDisc(league, 42.dp)
                    MuiText(league?.name ?: leagueId, size = 28, strong = true, modifier = Modifier.weight(1f), maxLines = 1)
                    val followed = leagueId in follows.pins || leagueId in follows.leagues
                    MuiPill(stringResource(if (followed) Res.string.livetv_sports_following else Res.string.livetv_sports_follow), followed, onClick = {
                        repo.updateFollows { f -> if (followed) f.copy(pins = f.pins - leagueId, leagues = f.leagues - leagueId) else f.copy(pins = f.pins + leagueId) }
                    } )
                    MuiBarClock(sportsClock(now))
                }
                if (league != null && ((league.guideOnly && (SportsEventListings.hasSourceChoice(league) || leagueId in scheduled)) || leagueId in follows.listingSources)) {
                    SportsListingSourceChoices(follows.listingSource(leagueId), { source -> repo.updateFollows { it.withListingSource(leagueId, source) } })
                }
                val tabs = rememberLazyListState()
                LazyRow(Modifier.fillMaxWidth().onDesktopHorizontalWheel { tabs.dispatchRawDelta(it) }, state = tabs, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (showTable) item { MuiPill(stringResource(Res.string.livetv_sports_table), tableMode, onClick = { tableMode = true }) }
                    item { MuiPill(stringResource(Res.string.livetv_sports_games), !tableMode || !showTable, onClick = { tableMode = false }) }
                    if (showTable && tableMode && table?.hasDivisions == true) {
                        items(StandingsView.entries) { mode ->
                            val label = when (mode) {
                                StandingsView.DIVISION -> Res.string.livetv_sports_view_division
                                StandingsView.CONFERENCE -> Res.string.livetv_sports_view_conference
                                StandingsView.LEAGUE -> Res.string.livetv_sports_view_league
                            }
                            MuiPill(stringResource(label), view == mode, onClick = { view = mode })
                        }
                        if (view != StandingsView.LEAGUE) items(table.conferences) { tab ->
                            MuiPill(Standings.shortGroupName(tab), (conference ?: table.conferences.firstOrNull()) == tab, onClick = { conference = tab })
                        }
                    }
                    if (showTable && tableMode && table?.groupTabs == true) items(table.tabs) { tab ->
                        MuiPill(table.tabLabel(tab), table.tabName(conference) == tab, onClick = { conference = tab })
                    }
                }
                if (showTable && tableMode) {
                    when {
                        table != null -> MuiStandingsTable(table, view, conference, follows.teams.map { it.teamId }.toSet()) { team = repo.teamFor(leagueId, it) }
                        loading -> androidx.compose.material3.CircularProgressIndicator()
                        else -> MuiText(stringResource(Res.string.livetv_sports_no_table), size = 18)
                    }
                } else SportsColumn {
                    if (games.isEmpty()) item { MuiText(stringResource(Res.string.livetv_sports_no_games_ahead), size = 18) }
                    else item {
                        val start = games.indexOfFirst { it.state != GameState.POST }.takeIf { it >= 0 } ?: games.lastIndex
                        GameRow(stringResource(Res.string.livetv_sports_games), games, start, matches, dates, use24h, settings.hideScores, badges,
                            { SportsAutoplay.selectGame(it, actions) }, { menu = it }, showHeader = false)
                    }
                }
            }
        }
        if (!screenActive) return@MuiTheme
        if (showTable) team?.let { TeamSheet(it, actions) { team = null } }
        menu?.let { game -> MuiMenu(game.title, onClose = { menu = null }, items = listOf(
            MuiItem(stringResource(Res.string.livetv_sports_games)) { menu = null; actions.onOpenGame(game) },
        )) }
    }
    if (screenActive && fixture == null) GameAlertsOffer()
}

@Composable
internal fun SportsDrawer(title: String?, onClose: () -> Unit, wide: Boolean, content: @Composable () -> Unit) {
    val opener = remember { FocusRequester() }
    if (title != null) LaunchedEffect(Unit) { muiTakeFocus(opener, firstDelayMs = 1) }
    MuiReturnFocusOnClose()
    BoxWithConstraints(Modifier.fillMaxSize().background(Mui.Scrim).muiClickOutside(onClose), contentAlignment = Alignment.CenterEnd) {
        val drawerWidth = if (wide) (maxWidth - 44.dp).coerceAtMost(1050.dp) else 370.dp
        Column(Modifier.width(drawerWidth).fillMaxHeight().background(Mui.Panel).muiSolid().muiInput().muiOwnsRemote(onClose)) {
            if (title != null) Row(Modifier.fillMaxWidth().padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
                MuiText(title, size = 27, strong = true, modifier = Modifier.weight(1f))
                MuiTopRound(Icons.Filled.Close, stringResource(Res.string.action_close), requester = opener, onClick = onClose)
            }
            Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 12.dp)) { content() }
        }
    }
}

@Composable
internal fun MuiSportsSidePanel(
    event: SportsEvent, now: Long, use24h: Boolean, hideScores: Boolean, follows: SportsFollows, channels: List<ChannelMatch>,
    modifier: Modifier = Modifier, onChannel: (ChannelMatch) -> Unit = {}, onChannelMenu: (ChannelMatch) -> Unit = {},
    onOpen: () -> Unit,
) {
    val league = remember(event.leagueId) { SportsCatalog.league(event.leagueId) }
    val table = if (LocalSportsArtwork.current || LocalSportsHubFixture.current != null) rememberSpotlightTable(league, hideScores) else null
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        MuiFocusBox(shape = RoundedCornerShape(16.dp), scale = 1f, onClick = onOpen) {
            PanelScoreBand(event, now, use24h, hideScores)
        }
        table?.let { SpotlightTable(event, it, follows, Modifier.fillMaxWidth().height(SPOTLIGHT_H)) }
        if (event.state != GameState.POST) ChannelsCard(channels, onChannel, onChannelMenu)
        MuiPill(stringResource(Res.string.home_view_details), false, onClick = onOpen)
    }
}

@Composable
private fun PanelHeading(text: String) {
    MuiText(text, size = 16, strong = true, color = Mui.Dim)
}

@Composable
private fun ChannelsCard(channels: List<ChannelMatch>, onPlay: (ChannelMatch) -> Unit, onMenu: (ChannelMatch) -> Unit) {
    if (channels.isEmpty()) return
    Column(Modifier.fillMaxWidth().muiCard(16.dp).padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        PanelHeading(stringResource(Res.string.livetv_sports_watch_on))
        ChannelsList(channels, onPlay, onMenu)
    }
}

@Composable
internal fun MuiStandingsTable(table: Standings, view: StandingsView, conference: String?, mine: Set<String>, onTeam: (StandingsRow) -> Unit) {
    val leagueLabel = stringResource(Res.string.livetv_sports_view_league)
    val groups = remember(table, view, conference, leagueLabel) { table.view(view, conference, leagueLabel) }
    val lines = table.playoffLines(view, stringResource(Res.string.livetv_sports_playoff_line),
        stringResource(Res.string.livetv_sports_playoffs), stringResource(Res.string.livetv_sports_play_in))
    fun width(key: String) = if (key in setOf("streak", "gamesBehind", "winPercent", "pointDifferential")) 53.dp else 40.dp
    SportsColumn(spacing = 4.dp) {
        groups.forEachIndexed { index, group ->
            item("header:$index") {
                Row(Modifier.fillMaxWidth().muiCard(12.dp).padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    MuiText(group.name, size = 17, strong = true, modifier = Modifier.weight(1f), maxLines = 1)
                    table.columns.forEach { c -> Box(Modifier.width(width(c.key)), contentAlignment = Alignment.CenterEnd) { MuiText(c.label, size = 13, color = Mui.Dim, maxLines = 1) } }
                }
            }
            items(group.rows, key = { "row:$index:${it.id}" }) { row ->
                MuiFocusBox(Modifier.fillMaxWidth(), scale = 1f, onClick = { onTeam(row) }) { focused ->
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(when {
                        focused -> Mui.Focus
                        row.id in mine -> Mui.accent.copy(alpha = 0.18f)
                        else -> Mui.Card
                    }).padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        MuiText(row.pos.toString(), size = 14, color = Mui.Dim, modifier = Modifier.width(32.dp))
                        MuiText(row.shortName.ifBlank { row.name }, size = 15, strong = row.id in mine, modifier = Modifier.weight(1f), maxLines = 1)
                        table.columns.forEach { c -> Box(Modifier.width(width(c.key)), contentAlignment = Alignment.CenterEnd) {
                            MuiText(row.values[c.key].orEmpty(), size = 14, strong = c == table.columns.lastOrNull(), maxLines = 1)
                        } }
                    }
                }
                lines.firstOrNull { it.first == row.pos }?.let { (_, label) -> MuiText(label, size = 12, color = Mui.Dim) }
            }
        }
        item("source") { MuiText(listOfNotNull(table.season, table.source).joinToString(" · "), size = 13, color = Mui.Dim) }
    }
}
