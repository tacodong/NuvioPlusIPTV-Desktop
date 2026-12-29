// Ported from Nuvio + IPTV for Android TV: livetv/mui/MuiSports.kt (GPL-3.0-only).
@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class, androidx.compose.ui.ExperimentalComposeUiApi::class)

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
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.snapshots.Snapshot
import com.nuvio.app.core.storage.DesktopStorage
import com.nuvio.app.features.profiles.ProfileRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.collectLatest
import androidx.compose.ui.platform.LocalDensity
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
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

import java.util.*
import java.text.SimpleDateFormat
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import com.nuvio.app.features.livetv.multiview.isMultiviewSupported
import com.nuvio.app.features.livetv.data.LiveTvPreferences
import com.nuvio.app.features.livetv.parental.ParentalControls
import com.nuvio.app.features.livetv.sports.probe.SportsChannelChecks
import com.nuvio.app.features.livetv.modern.ModernPrefs

internal val LocalSportsArtwork = staticCompositionLocalOf { true }
internal val LocalSportsCrest = staticCompositionLocalOf<(@Composable (TeamInfo, Dp) -> Unit)?> { null }
internal data class SportsHubFixture(
    val page: String, val now: Long, val events: List<SportsEvent>, val follows: SportsFollows, val settings: SportsSettings,
    val matches: Map<String, List<ChannelMatch>>, val leagues: List<League>, val teams: List<TeamInfo>,
    val networks: List<NetworkTile>, val standings: Map<String, Standings>,
)
internal val LocalSportsHubFixture = staticCompositionLocalOf<SportsHubFixture?> { null }

/** The sections of All Events and the sport pages, in the order they are shown. */
internal enum class SportsDayGroup(val title: StringResource) {
    LIVE(Res.string.mui_live_matches),
    WEEK(Res.string.livetv_sports_this_week),
    UPCOMING(Res.string.mui_upcoming_events),
    FINISHED(Res.string.livetv_sports_finished),
}

private data class SportsDay(val groups: List<Pair<SportsDayGroup, List<SportsEvent>>>, val nextDay: Int?)

/** Only sections with games. A timed game that never went live three hours after its start is old, not upcoming. */
internal fun sportsDayGroups(sections: SportsDaySections, now: Long): List<Pair<SportsDayGroup, List<SportsEvent>>> = listOf(
    SportsDayGroup.LIVE to sections.live,
    SportsDayGroup.WEEK to sections.weekLong,
    SportsDayGroup.UPCOMING to sections.upcoming.filter { !it.hasTime || it.startMs >= now - 3 * 3_600_000L }.sortedBy { it.startMs },
    SportsDayGroup.FINISHED to sections.finished,
).filter { it.second.isNotEmpty() }

private val gameCardShape = RoundedCornerShape(15.dp)

@Composable
internal fun MuiSportsScreen(onBack: () -> Unit, externalActions: SportsActions, modifier: Modifier = Modifier) {
    val repo = SportsRepository
    val fixture = LocalSportsHubFixture.current
    val settings = fixture?.settings ?: repo.settings.collectAsStateWithLifecycle().value
    val follows = fixture?.follows ?: repo.follows.collectAsStateWithLifecycle().value
    val known = fixture?.events ?: repo.listingKnown.collectAsStateWithLifecycle().value
    val events = fixture?.events ?: repo.events.collectAsStateWithLifecycle().value
    val matches = fixture?.matches ?: repo.matches.collectAsStateWithLifecycle().value
    val loading = fixture == null && repo.loading.collectAsStateWithLifecycle().value
    val problem = if (fixture == null) repo.problem.collectAsStateWithLifecycle().value else null
    val screenActive = LocalScreenActive.current
    var gameId by rememberSaveable { mutableStateOf<String?>(null) }
    val actions = externalActions.copy(onOpenGame = { gameId = it.id })
    val hubActive = screenActive && gameId == null
    val use24h = use24h()
    val now = fixture?.now ?: produceState(com.nuvio.app.features.livetv.model.LiveTvClock.nowMs(), screenActive) {
        while (screenActive) {
            value = com.nuvio.app.features.livetv.model.LiveTvClock.nowMs()
            kotlinx.coroutines.delay(15_000)
        }
    }.value
    val sports = remember(settings, follows, fixture) {
        if (fixture != null) return@remember fixture.leagues.map { it.sport }.distinct()
        val active = repo.activeLeagues(settings, follows).filterNot { it.guideOnly }.mapTo(HashSet()) { it.sport }
        SportsCatalog.sportsOrder(settings).filter { it in active }
    }
    val profile = ProfileRepository.activeProfileId
    val store = remember(profile) { DesktopStorage.store("modern-sports-$profile") }
    var sportOrder by remember(profile) { mutableStateOf(emptyList<String>()) }
    var hiddenSports by remember(profile) { mutableStateOf(emptyList<String>()) }
    LaunchedEffect(store, fixture) {
        if (fixture != null) return@LaunchedEffect
        val (order, hidden) = withContext(Dispatchers.IO) {
            store.getString("order").orEmpty().split(',').filter(String::isNotEmpty) to
                store.getString("hidden").orEmpty().split(',').filter(String::isNotEmpty)
        }
        sportOrder = order
        hiddenSports = hidden
    }
    val visibleSports = remember(sports, sportOrder, hiddenSports) {
        sports.filterNot { it.name in hiddenSports }.sortedBy { sportOrder.indexOf(it.name).takeIf { i -> i >= 0 } ?: Int.MAX_VALUE }
    }
    var manageBar by remember { mutableStateOf(false) }
    var movingSport by remember { mutableStateOf<Sport?>(null) }
    var networksOpen by rememberSaveable { mutableStateOf(fixture?.page == "networks") }
    val pageStates = rememberSaveableStateHolder()
    var selectedCard by rememberSaveable { mutableStateOf<String?>(null) }
    var restoreFocus by remember(screenActive) { mutableStateOf(screenActive) }
    val restored = remember { FocusRequester() }
    var page by rememberSaveable { mutableStateOf(fixture?.page?.takeIf { it in listOf("all", "tables", "ufc") } ?: if (follows.isEmpty) "all" else "mine") }
    var sportName by rememberSaveable { mutableStateOf<String?>(null) }
    var follow by remember { mutableStateOf(when (fixture?.page) {
        "follow" -> MuiFollowTab.TEAMS
        "edit-league-list" -> MuiFollowTab.LEAGUES
        else -> null
    }) }
    var settingsOpen by remember { mutableStateOf(false) }
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var leagueMenu by remember { mutableStateOf<League?>(null) }
    var networkMenu by remember { mutableStateOf<NetworkTile?>(null) }
    var networkPick by remember { mutableStateOf<LeagueNetwork?>(null) }
    var preview by remember { mutableStateOf<Pair<SportsEvent, ChannelMatch>?>(null) }
    val user by LiveTvPreferences.userState.collectAsStateWithLifecycle()
    val liveSettings by LiveTvPreferences.settings.collectAsStateWithLifecycle()
    val unlocked by ParentalControls.unlocked.collectAsStateWithLifecycle()
    val rules = remember(user, liveSettings, settings, unlocked) { SportsWatchRules(user, liveSettings, settings, emptySet(), unlocked) }
    var channelMenu by remember { mutableStateOf<Pair<SportsEvent, ChannelMatch>?>(null) }
    var gameMenu by remember { mutableStateOf<SportsEvent?>(null) }
    var editMenu by remember { mutableStateOf(false) }
    val close = {
        when {
            networkPick != null -> networkPick = null
            networkMenu != null -> networkMenu = null
            settingsOpen -> settingsOpen = false
            movingSport != null -> movingSport = null
            manageBar -> manageBar = false
            editMenu -> editMenu = false
            channelMenu != null -> channelMenu = null
            gameMenu != null -> gameMenu = null
            leagueMenu != null -> leagueMenu = null
            follow != null -> follow = null
            networksOpen -> networksOpen = false
            preview != null -> preview = null
            searchOpen -> { searchOpen = false; searchQuery = "" }
            else -> onBack()
        }
    }
    PlatformBackHandler(enabled = hubActive, onBack = close)
    // Taken out of the side menu, Sports opens as a page of its own with no menu beside it: the mouse needs a way back.
    val ownPage = rememberSaveable { !settings.showInSidebar }
    fun show(next: String, sport: String? = null) {
        page = next; sportName = sport; selectedCard = null
        searchOpen = false; searchQuery = ""
    }
    val openGame: (SportsEvent) -> Unit = { preview = null; SportsAutoplay.selectGame(it, actions) }
    val openLeague = actions.onOpenLeague
    LaunchedEffect(hubActive) {
        if (hubActive && selectedCard != null) restoreFocus = true
    }
    val opener = remember { FocusRequester() }
    LaunchedEffect(hubActive, page, sportName) {
        if (hubActive && selectedCard == null && !networksOpen && MuiInput.keyboard) muiTakeFocus(opener)
    }
    val scope = rememberCoroutineScope()
    fun setHidden(name: String) {
        val next = if (name in hiddenSports) hiddenSports - name else hiddenSports + name
        hiddenSports = next
        if (name == sportName && name in next) sportName = null
        scope.launch(Dispatchers.IO) { store.putString("hidden", next.joinToString(",")) }
    }
    val highlight: (String) -> Unit = { selectedCard = it; restoreFocus = false }
    val rememberFocus = RowFocus(selectedCard.takeIf { restoreFocus }, restored, highlight)
    fun playChannel(event: SportsEvent, match: ChannelMatch) {
        if (!rules.permits(match.channel)) return
        preview = null
        scope.launch {
            SportsChannelChecks.stopAndJoin(event.id)
            stopSportsChannelPreview()
            if (!screenActive || ProfileRepository.activeProfileId != profile) return@launch
            val target = if (SportsVideos.needsResolving(match.channel)) repo.playableVideo(match.channel) else match.channel
            if (target != null) {
                SportsLive.picked.value = if (event.state == GameState.POST) null else target.key to event.id
                actions.onPlay(target, event.title.takeUnless { event.state == GameState.POST })
            }
        }
    }
    val finding = stringResource(Res.string.livetv_sports_finding_highlights)
    val noHighlights = stringResource(Res.string.livetv_sports_no_highlights_yet)
    val cantPlay = stringResource(Res.string.livetv_sports_video_cant_play_now)
    MuiTheme {
        MuiScale {
            Box(Modifier.fillMaxSize()) {
            Column(modifier.fillMaxSize().muiScreenBackground().muiInput().muiPageFrame()) {
                val toolbar = rememberLazyListState()
                Row(Modifier.fillMaxWidth().height(MuiTopBarRowHeight), verticalAlignment = Alignment.CenterVertically) {
                    // The names stay put. Only the sports after them scroll.
                    Row(Modifier.padding(start = 8.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                        if (ownPage) MuiTopRound(Icons.Filled.ArrowBack, stringResource(Res.string.action_close), onClick = close)
                        MuiPill(stringResource(Res.string.mui_my_sports), page == "mine", height = MuiTopBarHeight, vector = Icons.Filled.Star, requester = opener.takeIf { page == "mine" },
                            onLong = { manageBar = true }, onClick = { show("mine") })
                        MuiPill(stringResource(Res.string.mui_all_events), page == "all" && sportName == null, height = MuiTopBarHeight, vector = Icons.Filled.Schedule,
                            requester = opener.takeIf { (page == "all" && sportName == null) || page == "leagues" }, onClick = { show("all") }, onLong = { editMenu = true })
                        MuiPill(stringResource(Res.string.iptv_sports_league_networks), networksOpen, height = MuiTopBarHeight, vector = Icons.Outlined.SettingsInputAntenna,
                            onClick = { networksOpen = true })
                    }
                    LazyRow(Modifier.weight(1f).onDesktopHorizontalWheel { toolbar.dispatchRawDelta(it) }
                        .muiEdgeFade(start = if (toolbar.canScrollBackward) 40.dp else 0.dp, end = if (toolbar.canScrollForward) 56.dp else 0.dp), state = toolbar,
                        contentPadding = PaddingValues(start = 9.dp, end = 48.dp, top = 6.dp, bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) {
                        items(visibleSports, key = { it.name }) { sport ->
                            val selected = page == "all" && sportName == sport.name
                            MuiTopRound(sportVector(sport), stringResource(sport.labelRes), selected = selected, showName = selected, requester = opener.takeIf { selected },
                                onLong = { movingSport = sport }, onClick = { show("all", sport.name) })
                        }
                        if ("@ufc" !in hiddenSports) item("ufc") {
                            MuiTopRound(Icons.Filled.SportsMma, "UFC", selected = page == "ufc", showName = page == "ufc", requester = opener.takeIf { page == "ufc" },
                                onLong = { manageBar = true }) { show("ufc") }
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(MuiTopBarGap)) {
                        MuiTopRound(Icons.Filled.EmojiEvents, stringResource(Res.string.mui_tables), selected = page == "tables", requester = opener.takeIf { page == "tables" }) { show("tables") }
                        MuiTopRound(if (settings.hideScores) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                            stringResource(if (settings.hideScores) Res.string.livetv_sports_show_scores else Res.string.livetv_sports_hide_scores),
                            selected = settings.hideScores) { repo.updateSettings { it.copy(hideScores = !it.hideScores) } }
                        if (isMultiviewSupported) MuiTopRound(Icons.Outlined.GridView, stringResource(Res.string.mui_multiview)) { preview = null; actions.onOpenMultiview() }
                        MuiTopRound(Icons.Filled.StarBorder, stringResource(Res.string.mui_follow)) { follow = MuiFollowTab.TEAMS }
                        MuiTopRound(Icons.Filled.Settings, stringResource(Res.string.livetv_sports_settings), onLong = { editMenu = true }) { settingsOpen = true }
                        MuiBarClock(sportsClock(now), Modifier.padding(start = MuiTopBarClockGap - MuiTopBarGap))
                    }
                }
                Spacer(Modifier.height(when (page) { "mine" -> 19.dp; "all", "ufc" -> 24.dp; else -> 12.dp }))
                problem?.let { MuiText(it, size = 14, color = Mui.Dim, maxLines = 2) }
                if (searchOpen) {
                    SportsSearchBar(searchQuery, { searchQuery = it }, Modifier.fillMaxWidth().padding(bottom = 10.dp))
                }
                val playing = preview
                if (playing != null && page == "mine") {
                    val (game, match) = playing
                    val channel = match.channel
                    val allowed = rules.permits(channel) && SportsChannelChecks.mayPreview(game.id, profile, channel)
                    LaunchedEffect(allowed) { if (!allowed) preview = null }
                    if (allowed) MuiMyNowPlaying(game, channel, now, use24h, settings.hideScores,
                        mayPlay = { rules.permits(it) && SportsChannelChecks.mayPreview(game.id, profile, it) },
                        onFullScreen = { preview = null; actions.onPlay(channel, game.title) },
                        onGamePage = { preview = null; actions.onOpenGame(game) }, onStop = { preview = null })
                }
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    if (searchOpen && searchQuery.isNotBlank()) SportsSearchTab(known, follows, actions, searchQuery)
                    else pageStates.SaveableStateProvider(page) { when (page) {
                        "mine" -> {
                            SideEffect { SportsWatchSelection.select(mine = true) }
                            MyRows(known, follows, settings, matches, now, use24h, openGame, openLeague, { gameMenu = it }, { follow = MuiFollowTab.TEAMS }, rememberFocus, playing != null)
                        }
                        "ufc" -> Sections(events, known, follows, settings, matches, now, use24h, Sport.FIGHTING.name, loading,
                            openGame, openLeague, { gameMenu = it }, { leagueMenu = it }, rememberFocus, fixedLeague = "mma/ufc", onChannel = ::playChannel, onChannelMenu = { event, channel -> channelMenu = event to channel })
                        "leagues" -> {
                            val leagues = remember(settings, follows) { repo.activeLeagues(settings, follows).groupBy { it.sport }.toList() }
                            MuiLeagues(leagues, { leagueMenu = it }, openLeague)
                        }
                        "tables" -> {
                            if (settings.hideScores) MuiPill(stringResource(Res.string.livetv_sports_show_scores), false, onClick = { repo.updateSettings { it.copy(hideScores = false) } })
                            else {
                                val leagues = remember(settings, follows) { (fixture?.leagues ?: repo.activeLeagues(settings, follows).filter(repo::mayHaveTable)).groupBy { it.sport }.toList() }
                                MuiTables(leagues, { leagueMenu = it }, openLeague)
                            }
                        }
                        else -> Sections(events, known, follows, settings, matches, now, use24h, sportName, loading, openGame, openLeague, { gameMenu = it }, { leagueMenu = it }, rememberFocus,
                            onChannel = ::playChannel, onChannelMenu = { event, channel -> channelMenu = event to channel })
                    } }
                }
            }
            if (screenActive && networksOpen) {
                SportsDrawer(stringResource(Res.string.iptv_sports_league_networks), { networksOpen = false }, wide = true) {
                    MuiLeagueNetworks(settings, now, use24h, { actions.onPlay(it, null) }, { networkMenu = it }, { networkPick = it }, fixtureTiles = fixture?.networks)
                }
            }
            if (screenActive) follow?.let { start ->
                SportsDrawer(null, { follow = null }, wide = true) { MuiFollowPage(start, fixture?.let { FollowFixture(it.leagues, it.teams) }) { follow = null } }
            }
            gameId?.let { id ->
                SportsGameScreen(id, { gameId = null }, externalActions, active = screenActive, embeddedInSportsHub = true)
            }
            }
        }
        if (!hubActive) return@MuiTheme
        if (settingsOpen) {
            SportsSettingsSheet(settings) { settingsOpen = false }
        }
        if (fixture == null) GameAlertsOffer()
        movingSport?.let { sport ->
            val ids = visibleSports.map { it.name }
            val index = ids.indexOf(sport.name)
            MuiReorderMenu(stringResource(sport.labelRes), stringResource(Res.string.mui_order_in_the_top_bar),
                stringResource(Res.string.mui_move_left), stringResource(Res.string.mui_move_right),
                index > 0, index in 0 until ids.lastIndex,
                onMove = { delta ->
                    val next = ids.toMutableList()
                    if (index in next.indices && index + delta in next.indices) {
                        java.util.Collections.swap(next, index, index + delta)
                        val order = next + sportOrder.filter { it !in next } + sports.map { it.name }.filter { it !in next && it !in sportOrder }
                        sportOrder = order
                        scope.launch(Dispatchers.IO) { store.putString("order", order.joinToString(",")) }
                    }
                }, onClose = { movingSport = null }, extra = listOf(
                    MuiItem(stringResource(Res.string.mui_remove_sport), hint = stringResource(Res.string.mui_remove_sport_hint), icon = Icons.Filled.VisibilityOff) {
                        setHidden(sport.name); movingSport = null
                    },
                ))
        }
        if (manageBar) MuiMenu(stringResource(Res.string.mui_top_bar), subtitle = stringResource(Res.string.modern_sports_top_bar_hint), onClose = { manageBar = false },
            items = listOf(MuiItem("UFC", selected = "@ufc" !in hiddenSports, icon = Icons.Filled.SportsMma) {
                setHidden("@ufc"); if ("@ufc" in hiddenSports && page == "ufc") page = "mine"
            }) + sports.map { sport ->
                MuiItem(stringResource(sport.labelRes), selected = sport.name !in hiddenSports, icon = sportVector(sport)) { setHidden(sport.name) }
            })
        if (editMenu) MuiMenu(stringResource(Res.string.livetv_sports_settings), onClose = { editMenu = false }, items = buildList {
            add(MuiItem(stringResource(Res.string.mfo_edit_league_list)) { editMenu = false; follow = MuiFollowTab.LEAGUES })
            add(MuiItem(stringResource(Res.string.livetv_sports_leagues)) { editMenu = false; page = "leagues" })
            add(MuiItem(stringResource(Res.string.livetv_sports_search), icon = Icons.Filled.Search) { editMenu = false; searchOpen = true })
            add(MuiItem(stringResource(Res.string.livetv_sports_refresh)) { editMenu = false; repo.refreshNow() })
            add(MuiItem(stringResource(if (settings.hideScores) Res.string.livetv_sports_show_scores else Res.string.livetv_sports_hide_scores)) {
                repo.updateSettings { it.copy(hideScores = !it.hideScores) }; editMenu = false
            })
            if (isMultiviewSupported) add(MuiItem(stringResource(Res.string.livetv_sports_open_multiview)) { editMenu = false; actions.onOpenMultiview() })
        })
        channelMenu?.let { (event, match) ->
            MuiMenu(match.channel.name, subtitle = event.title, onClose = { channelMenu = null }, items = buildList {
                add(MuiItem(stringResource(Res.string.iptv_guide_watch_full_screen)) { channelMenu = null; playChannel(event, match) })
                if (settings.videoWindow && isMultiviewSupported && rules.permits(match.channel) && SportsChannelChecks.mayPreview(event.id, profile, match.channel)) {
                    add(MuiItem(stringResource(Res.string.modern_sports_preview_game)) { channelMenu = null; page = "mine"; preview = event to match })
                }
                add(MuiItem(stringResource(Res.string.home_view_details)) { channelMenu = null; actions.onOpenGame(event) })
            })
        }
        gameMenu?.let { game -> MuiMenu(game.title, onClose = { gameMenu = null }, items = buildList {
            add(MuiItem(stringResource(Res.string.home_view_details)) { gameMenu = null; actions.onOpenGame(game) })
            if (game.state == GameState.LIVE && matches[game.id].orEmpty().isNotEmpty()) {
                val candidate = matches[game.id].orEmpty().firstOrNull { rules.permits(it.channel) && SportsChannelChecks.mayPreview(game.id, profile, it.channel) }
                if (candidate != null && settings.videoWindow && isMultiviewSupported) {
                    add(MuiItem(stringResource(Res.string.modern_sports_preview_game)) { gameMenu = null; page = "mine"; preview = game to candidate })
                }
                add(MuiItem(stringResource(Res.string.iptv_guide_watch_full_screen)) { gameMenu = null; SportsAutoplay.watch(game, actions, matches[game.id].orEmpty()) })
            }
            if (game.state == GameState.POST && settings.showHighlights) add(MuiItem(stringResource(Res.string.modern_sports_watch_highlights)) {
                gameMenu = null; playGameHighlights(game, actions, scope, finding, noHighlights, cantPlay)
            })
            if (game.state != GameState.POST && game.hasTime) {
                val reminded = follows.reminders.any { it.eventId == game.id }
                add(MuiItem(stringResource(if (reminded) Res.string.livetv_sports_reminded else Res.string.livetv_sports_remind), selected = reminded) {
                    repo.toggleReminder(game); gameMenu = null
                })
            }
        }) }
        leagueMenu?.let { league -> MuiMenu(league.name, onClose = { leagueMenu = null }, items = listOf(
            MuiItem(stringResource(Res.string.livetv_sports_follow)) { repo.togglePin(league.id); leagueMenu = null },
            MuiItem(stringResource(Res.string.mfo_edit_league_list)) { leagueMenu = null; follow = MuiFollowTab.LEAGUES },
        )) }
        networkMenu?.let { tile -> MuiNetworkMenu(tile, { actions.onPlay(it, null) }, { networkMenu = null; networkPick = tile.network }, { networkMenu = null }) }
        networkPick?.let { net -> MuiNetworkPicker(net) { networkPick = null } }
    }
}

@Composable
private fun MyRows(
    known: List<SportsEvent>, follows: SportsFollows, settings: SportsSettings, matches: Map<String, List<ChannelMatch>>,
    now: Long, use24h: Boolean, onGame: (SportsEvent) -> Unit, onLeague: (League) -> Unit, onMenu: (SportsEvent) -> Unit, onPick: () -> Unit,
    focus: RowFocus, showingPreview: Boolean,
) {
    val input = remember(known, follows, now / 60_000) { MySportsInputs(known, follows, now) }
    val current by rememberUpdatedState(input)
    var prepared by remember { mutableStateOf<PreparedSportsPage<SportsFollows, MyTeamsPage>?>(null) }
    LaunchedEffect(Unit) { snapshotFlow { current }.prepareSportsPages({ it.follows }) { buildMySportsPage(it, ::isMine) }.collect { prepared = it } }
    // Following a team in the game drawer keeps this page, and its place, until the new one is ready.
    val page = prepared?.page ?: return
    val dates = rememberCardDates(now)
    val badges = remember { LeagueBadgeWindow<coil3.Image>() }
    var highlightCandidate by remember { mutableStateOf<SportsEvent?>(null) }
    var highlighted by remember { mutableStateOf<SportsEvent?>(null) }
    val scroll = rememberLazyListState()
    LaunchedEffect(highlightCandidate, scroll.isScrollInProgress) {
        if (!scroll.isScrollInProgress && highlightCandidate != null) {
            kotlinx.coroutines.delay(450)
            highlighted = highlightCandidate
        }
    }
    val hero = highlighted?.let { ev -> known.firstOrNull { it.id == ev.id } } ?: page.heroes.firstOrNull()
        ?: page.rows.firstNotNullOfOrNull { row -> row.events.getOrNull(row.startAt(now)) }
    val combined = remember(page) { page.rows.firstOrNull { it.kind == SportsRow.Kind.UPCOMING } }
    val upcoming = remember(page, dates) {
        page.rows.asSequence().flatMap { it.events.asSequence() }
            .filter { it.state == GameState.PRE && it.startMs >= dates.tomorrow }
            .distinctBy { it.id }.sortedBy { it.startMs }.take(24).toList()
    }
    SportsColumn(spacing = 12.dp, state = scroll) {
        if (hero != null && !showingPreview) item("spotlight") {
            MuiFocusBox(shape = RoundedCornerShape(20.dp), scale = 1f, onLong = { onMenu(hero) }, onClick = { onGame(hero) }) {
                MuiMySpotlight(hero, follows, matches, use24h, settings.hideScores, Modifier.padding(end = 8.dp))
            }
        }
        if (follows.isEmpty) item("pick") { MuiPill(stringResource(Res.string.mfo_pick_your_teams), false, onClick = onPick) }
        if (combined != null) {
            val live = combined.events.filter { it.state == GameState.LIVE || it.startMs < dates.tomorrow }
            if (live.isNotEmpty()) item("today") { LiveTodayRow(live, matches, dates, use24h, settings.hideScores, badges, onGame, onMenu, { highlightCandidate = it }, focus) }

        }
        if (upcoming.isNotEmpty()) item("upcoming") { GameRow(stringResource(Res.string.livetv_sports_upcoming), upcoming, 0, matches, dates, use24h, settings.hideScores, badges, onGame, onMenu, onHighlight = { highlightCandidate = it }, focus = focus, rowKey = "upcoming", mySportsHeading = true) }
        items(page.rows.filter { it.kind != SportsRow.Kind.UPCOMING }, key = { it.key }) { row ->
            val start = row.startAt(now)
            val last = row.events.take(start).lastOrNull { it.state == GameState.POST }
            GameRow(row.title, row.events, start, matches, dates, use24h, settings.hideScores, badges, onGame, onMenu, last,
                row.league?.let { league -> { onLeague(league) } }, onHighlight = { highlightCandidate = it }, focus = focus, rowKey = row.key, mySportsHeading = true)
        }
    }
}

@Composable
private fun Sections(
    events: List<SportsEvent>, known: List<SportsEvent>, follows: SportsFollows, settings: SportsSettings, matches: Map<String, List<ChannelMatch>>,
    now: Long, use24h: Boolean, sport: String?, loading: Boolean, onGame: (SportsEvent) -> Unit,
    onLeague: (League) -> Unit, onMenu: (SportsEvent) -> Unit, onLeagueMenu: (League) -> Unit,
    focus: RowFocus, fixedLeague: String? = null,
    onChannel: (SportsEvent, ChannelMatch) -> Unit, onChannelMenu: (SportsEvent, ChannelMatch) -> Unit,
) {
    val repo = SportsRepository
    var day by rememberSaveable { mutableIntStateOf(0) }
    var leaguePick by rememberSaveable(sport, fixedLeague) { mutableStateOf(fixedLeague) }
    val fixture = LocalSportsHubFixture.current
    val active = remember(settings, follows, fixture) { (fixture?.leagues ?: repo.activeLeagues(settings, follows)).mapTo(HashSet()) { it.id } }
    val queryActive = if (fixedLeague == null) active else active + fixedLeague
    val query = remember(day, sport, queryActive, follows, settings, leaguePick, now / 60_000) {
        SportsDayQuery(day, sport, repo.dayStart(day), repo.dayStart(day + 1), queryActive, settings.onlyOnMyChannels && matches.isNotEmpty(), follows, leaguePick)
    }
    SideEffect { SportsWatchSelection.select(mine = false, day = day, sport = sport) }
    val inputs = remember(query, events, settings, matches, known) { SportsDayInputs(query, events, settings, matches, now, known) }
    val current by rememberUpdatedState(inputs)
    var prepared by remember { mutableStateOf<PreparedSportsPage<SportsDayQuery, SportsDay>?>(null) }
    LaunchedEffect(Unit) {
        snapshotFlow { current }.prepareSportsPages({ it.query }) { input ->
            val data = buildSportsDayPage(input, ::isMine)
            SportsDay(sportsDayGroups(data.sections, input.now), data.nextDay)
        }.collect { prepared = it }
    }
    // Following a team in the game drawer keeps the list, and its place, until the new one is ready.
    val shown = prepared?.takeIf { it.query.copy(active = query.active, follows = query.follows) == query }?.page
    val dates = rememberCardDates(now)
    val badges = remember { LeagueBadgeWindow<coil3.Image>() }
    var highlighted by rememberSaveable(sport) { mutableStateOf<String?>(null) }
    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
    Column(Modifier.weight(1f)) {
        DayPills(day) { day = it }
        if (sport != null && fixedLeague == null) {
            val leagues = remember(sport, settings, follows) { repo.activeLeagues(settings, follows).filter { it.sport.name == sport } }
            val state = rememberLazyListState()
            LazyRow(Modifier.fillMaxWidth().padding(top = 8.dp).onDesktopHorizontalWheel { state.dispatchRawDelta(it) }, state = state,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item { MuiPill(stringResource(Res.string.livetv_ui_all), leaguePick == null, onClick = { leaguePick = null }) }
                items(leagues, key = { it.id }) { league -> LeagueBubble(league, leaguePick == league.id, { onLeagueMenu(league) }) { leaguePick = league.id } }
            }
        }
        val data = shown
        val groups = data?.groups
        val league = leaguePick?.let { id -> fixture?.leagues?.firstOrNull { it.id == id } ?: SportsCatalog.league(id) }
        val column = rememberLazyListState()
        StayAtStart(column, groups?.firstOrNull()?.first)
        SportsColumn(spacing = 18.dp, state = column) {
            if (league != null) item("league") { LeagueHeader(league) { onLeague(league) } }
            data?.nextDay?.let { next ->
                item("next-match-day") {
                    NextMatchDayNote(stringResource(Res.string.livetv_sports_next_match_day, SportsDates.dayLabel(repo.dayStart(next) + 12 * 3_600_000L)), "")
                }
            }
            if (!loading && groups?.isEmpty() == true) item { Note(stringResource(Res.string.livetv_sports_no_games_ahead)) }
            groups.orEmpty().forEach { (group, games) ->
                item(group.name) {
                    // One row key for the day: a game that goes live moves to another section and keeps its place.
                    Column {
                        MuiText(stringResource(group.title), size = 24, strong = true, modifier = Modifier.padding(start = 4.dp, bottom = 10.dp))
                        GameRow(stringResource(group.title), games, 0, matches, dates, use24h, settings.hideScores, badges, onGame, onMenu,
                            onHighlight = { highlighted = it.id }, focus = focus, rowKey = "day", showHeader = false, gutter = 0.dp)
                    }
                }
            }
        }
    }
    val groups = shown?.groups.orEmpty()
    val featured = highlighted?.let { id -> groups.firstNotNullOfOrNull { (_, games) -> games.firstOrNull { it.id == id } } }
        ?: groups.firstOrNull()?.second?.firstOrNull()
    if (featured != null) MuiSportsSidePanel(featured, now, use24h, settings.hideScores, follows, matches[featured.id].orEmpty(),
        Modifier.width(350.dp).padding(top = DAY_ROW_H + 10.dp), onChannel = { onChannel(featured, it) }, onChannelMenu = { onChannelMenu(featured, it) }) { onGame(featured) }
    }
}

@Composable
internal fun SportsColumn(spacing: Dp = 14.dp, state: LazyListState = rememberLazyListState(), content: LazyListScope.() -> Unit) {
    Box(Modifier.fillMaxSize()) {
        LazyColumn(state = state, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 6.dp, bottom = 24.dp, end = 12.dp),
            verticalArrangement = Arrangement.spacedBy(spacing), content = content)
        NuvioDesktopVerticalScrollbar(state, Modifier.align(Alignment.CenterEnd).fillMaxHeight())
    }
}

/**
 * Scores arrive league by league. A list keeps its place when something joins in front of the first item it shows, so
 * one still at its start would hide the new first game or section.
 */
@Composable
private fun StayAtStart(state: LazyListState, first: Any?) {
    remember(first) {
        Snapshot.withoutReadObservation {
            if (state.firstVisibleItemIndex == 0 && state.firstVisibleItemScrollOffset == 0) state.requestScrollToItem(0)
        }
    }
}

internal class RowFocus(val key: String?, val requester: FocusRequester, val save: (String) -> Unit)

@Composable
internal fun GameRow(
    title: String, events: List<SportsEvent>, start: Int, matches: Map<String, List<ChannelMatch>>, dates: SportsCardDates,
    use24h: Boolean, hideScores: Boolean, badges: LeagueBadgeWindow<coil3.Image>, onGame: (SportsEvent) -> Unit,
    onMenu: (SportsEvent) -> Unit, last: SportsEvent? = null, onTitle: (() -> Unit)? = null,
    onHighlight: (SportsEvent) -> Unit = {},
    initialFocus: FocusRequester? = null,
    focus: RowFocus? = null,
    rowKey: String = title,
    showHeader: Boolean = true,
    mySportsHeading: Boolean = false,
    gutter: Dp = 8.dp,
) {
    Column {
        if (showHeader) Row(verticalAlignment = Alignment.CenterVertically) {
            if (mySportsHeading) {
                MuiText(title, size = 20, strong = true, modifier = Modifier.padding(start = 4.dp).then(
                    if (onTitle == null) Modifier else Modifier.clickable(onClick = onTitle)))
            } else if (onTitle != null) MuiPill(title, false, onClick = onTitle) else if (last != null) MuiText(title, size = 20, strong = true) else SectionTitle(title)
            if (last != null) LastResultPill(last, hideScores)
        }
        if (events.isEmpty()) return@Column
        val initialIndex = start.coerceIn(events.indices)
        val state = rememberLazyListState(initialIndex)
        if (start == 0) StayAtStart(state, events.first().id)
        if (ModernPrefs.animationsOn && LocalSportsArtwork.current) ReadAheadSportsArtwork(state, events)
        val opening = events[initialIndex]
        var awaitingCurrent by remember { mutableStateOf(opening.state == GameState.POST) }
        LaunchedEffect(opening.id, opening.state) {
            if (awaitingCurrent && opening.state != GameState.POST) {
                if (!state.isScrollInProgress) state.scrollToItem(initialIndex)
                awaitingCurrent = false
            }
        }
        val hover = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
        val hovered by hover.collectIsHoveredAsState()
        BoxWithConstraints(Modifier.fillMaxWidth().hoverable(hover)) {
            val tail = (maxWidth - CARD_W - 34.dp).coerceAtLeast(0.dp)
            LazyRow(Modifier.fillMaxWidth().onDesktopHorizontalWheel { state.dispatchRawDelta(it) }
                .muiEdgeFade(start = if (state.canScrollBackward && !hovered) 18.dp else 0.dp,
                    end = if (state.canScrollForward && !hovered) 18.dp else 0.dp), state = state,
                contentPadding = if (mySportsHeading) PaddingValues(top = 12.dp, bottom = 8.dp) else PaddingValues(horizontal = gutter, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                items(events, key = { it.id }) { ev ->
                    val channels = matches[ev.id].orEmpty()
                    val lead = remember(channels) { channels.maxByOrNull { it.score } }
                    val cardKey = "$rowKey:${ev.id}"
                    val returnHere = focus?.key == cardKey
                    if (returnHere) LaunchedEffect(cardKey) { muiTakeFocus(focus?.requester) }
                    val select = { focus?.save?.invoke(cardKey) }
                    MuiMatchCard(ev, dates, use24h, hideScores, lead?.channel?.name, badges, Modifier.width(CARD_W),
                        requester = if (returnHere) focus?.requester else initialFocus.takeIf { ev.id == events.getOrNull(start)?.id },
                        moreChannels = (channels.size - 1).coerceAtLeast(0), onHighlight = { onHighlight(ev) }, onLong = { select(); onMenu(ev) }, onClick = { select(); onGame(ev) })
                }
                if (start > 0 && tail > 0.dp) item("timeline-end") { Spacer(Modifier.width(tail)) }
            }
            if (hovered) EarlierGamesArrows(state, events.lastIndex)

        }
    }
}

private val channelRegionWrapper = Regex("^[A-Z]{2,3}\\s*\\((.+)\\)\\s*$")
private val channelRegionPrefix = Regex("^(?:[A-Z]{2,3}|VIP)\\s*[:|]\\s*")
private val channelQualitySuffix = Regex("\\s+(?:SD|HD|FHD|UHD|4K|HEVC|H265|50FPS|60FPS)$", RegexOption.IGNORE_CASE)

/**
 * A playlist channel's name as a short tag under a card: "US (ESPN+ 066) | NHL" -> "ESPN+ 066", "CA: TSN 3" -> "TSN 3",
 * "VIP: PREMIER SPORT 2 SD" -> "PREMIER SPORT 2". Falls back to the full name if trimming would leave nothing.
 */
internal fun shortChannelName(name: String): String {
    var n = name.substringBefore(" | ").trim()
    channelRegionWrapper.find(n)?.let { n = it.groupValues[1].trim() }
    n = n.replace(channelRegionPrefix, "")
    n = n.replace(channelQualitySuffix, "").trim()
    return n.ifBlank { name.trim() }
}

@Composable
internal fun rememberCardDates(now: Long): SportsCardDates {
    val zone = TimeZone.getDefault()
    val locale = Locale.getDefault()
    val localDay = (now + zone.getOffset(now)) / 86_400_000L
    return remember(localDay, zone.id, locale) { SportsCardDates(now, zone, locale) }
}

internal class SportsCardDates(now: Long, zone: TimeZone, locale: Locale) {
    private val today = Calendar.getInstance(zone, locale).run {
        timeInMillis = now
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
        val start = timeInMillis
        add(Calendar.DAY_OF_MONTH, 1)
        start until timeInMillis
    }
    val tomorrow: Long get() = today.last + 1
    private val format = SimpleDateFormat("EEE d MMM", locale).apply { timeZone = zone }

    fun label(start: Long, always: Boolean): String? =
        if (always || start !in today) format.format(Date(start)) else null
}

private fun isMidnight(ms: Long): Boolean {
    val c = java.util.Calendar.getInstance().apply { timeInMillis = ms }
    return c.get(java.util.Calendar.HOUR_OF_DAY) == 0 && c.get(java.util.Calendar.MINUTE) == 0
}

@Composable
private fun LastResultPill(ev: SportsEvent, hideScores: Boolean) {
    val sides = ev.ordered(SportsCatalog.league(ev.leagueId)?.sport ?: Sport.OTHER)
    if (sides.size != 2) return
    val (a, h) = sides
    val text = if (hideScores || a.score == null || h.score == null) "${a.team.abbr} – ${h.team.abbr}"
        else "${a.team.abbr} ${a.score} – ${h.score} ${h.team.abbr}"
    Row(
        Modifier.padding(start = 14.dp).clip(RoundedCornerShape(50)).background(Mui.Raised).padding(start = 6.dp, end = 12.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.ChevronLeft, null, tint = Mui.Dim, modifier = Modifier.size(16.dp))
        MuiText(text, size = 15, color = Mui.Dim, modifier = Modifier.padding(start = 2.dp))
    }
}

/** Use the same order as the two crests, including home-first sports. */
internal fun finishedCardScore(state: GameState, sides: List<Side>, hideScores: Boolean): String? {
    if (hideScores || state != GameState.POST || sides.size != 2) return null
    val left = sides[0].score
    val right = sides[1].score
    if (left.isNullOrBlank() || right.isNullOrBlank()) return null
    return "$left – $right"
}

/**
 * A game as the design's card: both team colours blended across (taken from the crests), the white
 * league mark on top, both crests, a LIVE tag while it is on; the name and the time and channel sit
 * under the card. The card in focus gets an accent outline and a glow.
 */
@Composable
internal fun MuiMatchCard(
    ev: SportsEvent,
    dates: SportsCardDates,
    use24h: Boolean,
    hideScores: Boolean,
    channelName: String?,
    badges: LeagueBadgeWindow<coil3.Image>,
    modifier: Modifier = Modifier,
    /** Other channels of yours showing the game ("+2" beside the channel tag). */
    moreChannels: Int = 0,
    /** This game plays in the Sports video window: the card says PLAYING (theme colour) where the time or LIVE goes. */
    playing: Boolean = false,
    reminded: Boolean = false,
    fitPair: Boolean = false,
    requester: FocusRequester? = null,
    onHighlight: () -> Unit = {},
    onLong: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    val league = SportsCatalog.league(ev.leagueId)
    val sport = league?.sport ?: Sport.OTHER
    val sides = ev.ordered(sport)
    val two = sides.size == 2
    val official = officialLeagueColor(league)
    // Tennis players have no crests (the feed gives a flag at best): the card is drawn as the tournament's, with both names.
    val crests = two && sport != Sport.TENNIS
    val c1 = if (crests) { if (LocalSportsArtwork.current) rememberTeamPaint(sides[0].team) else teamColor(sides[0].team) } else official
    val c2 = if (crests) { if (LocalSportsArtwork.current) rememberTeamPaint(sides[1].team) else teamColor(sides[1].team) } else companion(official)
    val caption = if (two) "${sides[0].team.name} ${if (sport.homeFirst) "vs" else "at"} ${sides[1].team.name}" else ev.title
    // Games on another day than today say which day ("Sat 6 Dec · 8:00 PM"), so a card is never just a bare time
    // that could belong to any date. Fight cards at midnight have no real time: they show the date alone.
    // The start time sits on the card (top left, where LIVE goes while the game is on); under the card only the day
    // (games on another day) and a short channel tag with how many more of your channels show it.
    val midnightFight = ev.hasTime && sport == Sport.FIGHTING && isMidnight(ev.startMs)
    val badge = finishedCardScore(ev.state, sides, hideScores)
        ?: if (ev.state != GameState.LIVE && !midnightFight) startLabel(ev, use24h) else null
    val day = remember(ev.startMs, midnightFight, dates) { dates.label(ev.startMs, midnightFight) }
    val tag = remember(channelName) { channelName?.let { shortChannelName(it) } }
    // The design picked in Sports settings. Gradient (the default) is the original card; the others draw their own
    // background and place the crests by their own values (MuiCardMath.kt). Games without two crests keep the gradient.
    val style = CardStyles.current
    val look = CardLook.cfg(style)
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        // Measure the caption and badges first. Only the artwork gives up space.
        val artwork = if (fitPair) Modifier.weight(1f, fill = false) else Modifier
        MuiFocusBox(artwork.fillMaxWidth().height(CARD_H), shape = gameCardShape, scale = 1f, glow = true, requester = requester, onFocusChange = { if (it) onHighlight() }, onLong = onLong, onClick = onClick) { focused ->
            LookAheadWhilePointed(ev, focused)
            BoxWithConstraints(Modifier.fillMaxSize().clip(gameCardShape).background(Mui.Raised)
                .let { if (!crests) it.matchGradient(c1, c2) else it }) {
                if (crests) MatchCardArt(style, c1, c2, sides[0].team.takeIf { LocalSportsArtwork.current }, sides[1].team.takeIf { LocalSportsArtwork.current }, Modifier.fillMaxSize())
                val cw = maxWidth
                val ch = maxHeight
                if (playing) MuiText(stringResource(Res.string.iptv_sports_playing_badge), size = 12, weight = FontWeight.Black, color = Mui.onAccent, maxLines = 1,
                    modifier = Modifier.align(Alignment.TopStart).padding(ch * 0.07f).clip(RoundedCornerShape(50)).background(Mui.accent).padding(horizontal = 8.dp, vertical = 2.dp))
                else if (ev.state == GameState.LIVE) {
                    MuiLiveTag(Modifier.align(Alignment.TopStart).padding(ch * 0.07f), pill = true)
                }
                else if (badge != null) MuiText(badge, size = 12, weight = FontWeight.Bold, color = Color.White, maxLines = 1,
                    modifier = Modifier.align(Alignment.TopStart).padding(ch * 0.07f).clip(RoundedCornerShape(50)).background(Color(0xAD000000)).padding(horizontal = 8.dp, vertical = 2.dp))
                if (reminded) Icon(Icons.Filled.NotificationsActive, null, tint = Color.White, modifier = Modifier.align(Alignment.TopEnd).padding(ch * 0.07f).size(ch * 0.14f))
                if (league != null) MatchCardLeagueMark(league, badges, ch, Alignment.TopCenter)
                if (crests) {
                    // Both crests: centres at 25% and 75% of the width, 54% down, 52% of the height (over the darker half).
                    // The design's own placement: centres at 50% -/+ (crest spread x 50%) of the width (24% and 76%), 55.5% down.
                    val crest = ch * look.crest.toFloat()
                    val spread = look.cgap.toFloat() * 0.5f
                    val shade = look.halo.toFloat()
                    val movement = if (ModernPrefs.animationsOn) {
                        androidx.compose.animation.core.animateDpAsState(if (focused) 3.dp else 0.dp, label = "crest spread").value
                    } else 0.dp
                    MovingCrests(sides, cw, ch, crest, spread, shade, movement)
                } else {
                    Column(Modifier.fillMaxSize().padding(horizontal = 14.dp).padding(top = 28.dp), verticalArrangement = Arrangement.Center) {
                        if (two) {
                            MuiText(sides[0].team.name, size = 16, weight = FontWeight.Bold, maxLines = 1)
                            MuiText("vs", size = 12, color = Color(0xFFE6E8EC))
                            MuiText(sides[1].team.name, size = 16, weight = FontWeight.Bold, maxLines = 1)
                        } else {
                            MuiText(ev.title, size = 17, weight = FontWeight.Bold, maxLines = 2)
                            if (!ev.subtitle.isNullOrBlank()) MuiText(ev.subtitle, size = 13, color = Color(0xFFE6E8EC), maxLines = 1)
                        }
                    }
                }
            }
        }
        if (two) MuiText(caption, size = 16, strong = true, modifier = Modifier.padding(top = 8.dp), maxLines = 1)
        Row(Modifier.padding(top = 4.dp).heightIn(min = 20.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (day != null) MuiText(day, size = 13, color = Mui.Dim, maxLines = 1)
            if (tag != null) MuiText(tag, size = 12, weight = FontWeight.SemiBold, color = Mui.Text, maxLines = 1,
                modifier = Modifier.weight(1f, fill = false).clip(RoundedCornerShape(5.dp)).background(Mui.Raised).padding(horizontal = 6.dp, vertical = 1.dp))
            if (tag != null && moreChannels > 0) MuiText("+$moreChannels", size = 13, color = Mui.Dim, maxLines = 1)
        }
    }
}

@Composable
private fun BoxScope.EarlierGamesArrows(state: LazyListState, lastIndex: Int) {
    val scope = rememberCoroutineScope()
    if (state.canScrollBackward) MuiRoundButton(Icons.Filled.ChevronLeft, stringResource(Res.string.modern_sports_previous),
        Modifier.align(Alignment.TopStart).offset(y = (CARD_H - 30.dp) / 2 + 8.dp), size = 30.dp) {
        scope.launch { state.animateScrollToItem((state.firstVisibleItemIndex - 1).coerceAtLeast(0)) }
    }
    if (state.canScrollForward) MuiRoundButton(Icons.Filled.ChevronRight, stringResource(Res.string.modern_sports_next),
        Modifier.align(Alignment.TopEnd).offset(y = (CARD_H - 30.dp) / 2 + 8.dp), size = 30.dp) {
        scope.launch { state.animateScrollToItem((state.firstVisibleItemIndex + 1).coerceAtMost(lastIndex)) }
    }
}

@Composable
private fun BoxScope.MatchCardLeagueMark(league: League, badges: LeagueBadgeWindow<coil3.Image>, height: Dp, placement: Alignment) {
    if (LocalSportsArtwork.current) GameLeagueBadge(league, badges, height, true, placement)
    else MuiText(league.short.take(5), size = 12, strong = true, modifier = Modifier.align(placement).padding(horizontal = 9.dp, vertical = 8.dp))
}

@Composable
internal fun SportsLeagueDisc(league: League, size: Dp) {
    if (LocalSportsArtwork.current && rememberLeagueLogo(league) != null) LeagueDisc(league, size)
    else Box(Modifier.size(size).clip(RoundedCornerShape(50)).background(officialLeagueColor(league)), contentAlignment = Alignment.Center) {
        val code = league.short.filter(Char::isLetterOrDigit).take(3).ifEmpty { league.name.take(3) }
        MuiText(code, size = (size.value * 0.25f).toInt(), strong = true, maxLines = 1)
    }
}

/** The day row: a 40 dp pill, 6 above and below it, and 4 more. [SportsColumn] adds the last 6 before the games. */
private val DAY_ROW_H = 56.dp

@Composable
internal fun DayPills(day: Int, onDay: (Int) -> Unit) {
        val days = rememberLazyListState(SportsRepository.DAYS_BACK)
        LazyRow(Modifier.fillMaxWidth().padding(bottom = 4.dp).onDesktopHorizontalWheel { days.dispatchRawDelta(it) }
            .muiEdgeFade(start = if (days.canScrollBackward) 40.dp else 0.dp, end = if (days.canScrollForward) 56.dp else 0.dp), state = days,
            contentPadding = PaddingValues(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            items((-SportsRepository.DAYS_BACK..SportsRepository.DAYS_AHEAD).toList(), key = { it }) { offset ->
                val label = when (offset) {
                    -1 -> stringResource(Res.string.livetv_sports_yesterday)
                    0 -> stringResource(Res.string.livetv_sports_today)
                    1 -> stringResource(Res.string.livetv_sports_tomorrow)
                    else -> SportsDates.shortDayLabel(SportsRepository.dayStart(offset) + 12 * 3_600_000L)
                }
                MuiPill(label, day == offset, height = 40.dp, onClick = { onDay(offset) })
            }
        }
}

@Composable
private fun SectionTitle(text: String) {
    MuiText(text, size = 24, strong = true)
}

@Composable
private fun Note(text: String) {
    MuiText(text, size = 17, color = Mui.Dim, modifier = Modifier.padding(vertical = 8.dp))
}

@Composable
private fun LeagueBubble(league: League, selected: Boolean, onMenu: () -> Unit, onClick: () -> Unit) {
    MuiFocusBox(shape = RoundedCornerShape(18.dp), scale = 1f, onLong = onMenu, onClick = onClick) { focused ->
        Column(Modifier.width(104.dp).clip(RoundedCornerShape(18.dp))
            .background(if (selected) Mui.accent.copy(alpha = 0.24f) else if (focused) Mui.Focus else Mui.Card).padding(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            SportsLeagueDisc(league, 49.dp)
            MuiText(league.short, size = 13, strong = selected, maxLines = 1)
        }
    }
}

@Composable
private fun LeagueHeader(league: League, onOpen: () -> Unit) {
    MuiFocusBox(scale = 1f, onClick = onOpen) {
        Row(Modifier.padding(6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            SportsLeagueDisc(league, 33.dp)
            SectionTitle(league.name)
        }
    }
}

@Composable
private fun MuiTables(leagues: List<Pair<Sport, List<League>>>, onMenu: (League) -> Unit, onOpen: (League) -> Unit) {
    var picked by rememberSaveable { mutableStateOf<String?>(null) }
    val league = leagues.asSequence().flatMap { it.second.asSequence() }.firstOrNull { it.id == picked }
        ?: leagues.firstOrNull()?.second?.firstOrNull()
    val table = rememberSpotlightTable(league, false)
    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
        Box(Modifier.weight(0.8f).fillMaxHeight()) {
            SportsColumn(spacing = 6.dp) {
                leagues.forEach { (sport, entries) ->
                    item("sport:${sport.name}") { MuiText(stringResource(sport.labelRes), size = 22, strong = true, maxLines = 2) }
                    items(entries, key = { it.id }) { entry ->
                        MuiFocusBox(Modifier.fillMaxWidth(), scale = 1f, onLong = { onMenu(entry) }, onClick = { picked = entry.id }) { focused ->
                            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (focused || entry.id == league?.id) Mui.Focus else Mui.Card)
                                .padding(horizontal = 11.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                SportsLeagueDisc(entry, 32.dp)
                                MuiText(entry.name, size = 16, strong = true, maxLines = 2, modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
                item("hint") { MuiText(stringResource(Res.string.modern_sports_league_context), size = 13, color = Mui.Dim, maxLines = 2) }
            }
        }
        if (league != null) Column(Modifier.weight(1.2f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            MuiPill(league.name, false, onClick = { onOpen(league) })
            if (table != null) MuiStandingsTable(table, StandingsView.LEAGUE, null, emptySet()) { onOpen(league) }
            else Note(stringResource(Res.string.livetv_sports_no_table))
        }
    }
}

@Composable
private fun MuiLeagues(leagues: List<Pair<Sport, List<League>>>, onMenu: (League) -> Unit, onOpen: (League) -> Unit) {
    MuiLeagueList(leagues, false, onMenu, onOpen)
}

@Composable
private fun LiveTodayRow(
    events: List<SportsEvent>, matches: Map<String, List<ChannelMatch>>, dates: SportsCardDates, use24h: Boolean,
    hideScores: Boolean, badges: LeagueBadgeWindow<coil3.Image>, onGame: (SportsEvent) -> Unit,
    onMenu: (SportsEvent) -> Unit, onHighlight: (SportsEvent) -> Unit, focus: RowFocus,
) {
    GameRow(stringResource(Res.string.msp_your_teams_live_today), events, 0, matches, dates, use24h,
        hideScores, badges, onGame, onMenu, onHighlight = onHighlight, focus = focus, rowKey = "today", mySportsHeading = true)
}

@Composable
private fun ReadAheadSportsArtwork(state: LazyListState, games: List<SportsEvent>) {
    val context = coil3.compose.LocalPlatformContext.current
    val crestPx = with(LocalDensity.current) { (CARD_H * 0.54f).roundToPx().coerceAtLeast(1) }
    LaunchedEffect(state, games, crestPx) {
        snapshotFlow { state.layoutInfo.visibleItemsInfo.lastOrNull()?.index }.collectLatest { last ->
            if (last == null) return@collectLatest
            kotlinx.coroutines.delay(90)
            val loader = coil3.SingletonImageLoader.get(context)
            for (index in last + 1..minOf(last + 3, games.lastIndex)) {
                for (side in games[index].sides) {
                    val url = SportsLogoResolver.peek(side.team) ?: side.team.logo ?: continue
                    val data = SportsImages.sized(url, crestPx) ?: SportsImages.secure(url)
                    loader.execute(SportsImages.request(context, data, crestPx))
                }
            }
        }
    }
}

@Composable
private fun BoxScope.MovingCrests(sides: List<Side>, width: Dp, height: Dp, crest: Dp, spread: Float, shade: Float, movement: Dp) {
    for (index in 0..1) {
        val direction = if (index == 0) -1 else 1
        val team = sides[index].team
        Box(Modifier.align(Alignment.TopStart).offset(x = width * (0.5f + direction * spread) - crest / 2f + movement * direction.toFloat(),
            y = height * 0.555f - crest / 2f)) {
            if (LocalSportsArtwork.current) MuiTeamLogo(team, crest, halo = true, haloAlpha = shade)
            else LocalSportsCrest.current?.invoke(team, crest) ?: MuiText(team.abbr, size = 18, strong = true)
        }
    }
}
