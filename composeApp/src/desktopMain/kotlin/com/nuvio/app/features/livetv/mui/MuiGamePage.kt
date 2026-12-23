// Ported from Nuvio + IPTV for Android TV: mui/MuiGamePage.kt (GPL-3.0-only).
package com.nuvio.app.features.livetv.mui

import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.input.key.*
import com.nuvio.app.core.ui.*
import com.nuvio.app.features.livetv.sports.*
import com.nuvio.app.features.livetv.ui.formatClock
import com.nuvio.app.features.livetv.ui.sports.*
import nuvio.composeapp.generated.resources.*
import org.jetbrains.compose.resources.stringResource
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal val LocalGameArtwork = staticCompositionLocalOf { true }

@Composable
internal fun MuiGamePage(page: SportsGamePageData) {
    MuiTheme {
        MuiScale {
            MuiReturnFocusOnClose()
            val ev = page.event
            val league = SportsCatalog.league(ev.leagueId)
            val sport = league?.sport ?: Sport.OTHER
            val sides = ev.ordered(sport)
            val back = remember { FocusRequester() }
            val tabFocus = remember(ev.id) { mutableMapOf<String, FocusRequester>() }
            var delayMenu by remember { mutableStateOf(false) }
            var sortMenu by remember { mutableStateOf(false) }
            val close: () -> Unit = if (delayMenu) ({ delayMenu = false }) else if (sortMenu) ({ sortMenu = false }) else page.previewClose ?: page.onBack
            PlatformBackHandler(page.active && !page.modalOpen, close)
            var tabKey by rememberSaveable(ev.id) { mutableStateOf("watch") }
            var restoreTabFocus by rememberSaveable(ev.id) { mutableStateOf(false) }
            val watchTitle = stringResource(if (ev.state == GameState.POST) Res.string.msp_tab_replays else Res.string.mpb_channels)
            val extraTabs = modernGameTabs(ev, page.extras, sides, page.table, page.hideScores, page.use24h)
            val tabKinds = modernTabKinds()
            val videoTitle = stringResource(Res.string.iptv_sports_replays_heading)
            val tabOrder = listOf("overview", "form", "table", "info", "players", "chance", "timeline", "stats", "lineups", "videos")
            val details = (page.tabs + extraTabs).distinctBy { it.title }
                .filterNot { page.hideScores && tabKinds[it.title] in setOf("timeline", "stats", "form", "chance", "table", "players") }
                .sortedBy { tab -> tabOrder.indexOf(if (tab.title == videoTitle) "videos" else tabKinds[tab.title]).let { if (it < 0) Int.MAX_VALUE else it } }
            val tabs = listOf(GameTab(watchTitle) {}) + details
            val tabIndex = if (tabKey == "watch") 0 else tabs.indexOfFirst { it.title == tabKey }.coerceAtLeast(0)
            val state = page.listState
            val preview = page.videoSlot
            val header: @Composable (Boolean) -> Unit = { compact ->
                GameHeader(ev, league, sides, sides.size == 2 && sport != Sport.TENNIS, page.use24h, page.hideScores,
                    page.onTeam, page.extras, page.table, page.now, compact)
            }
            val watchRows = SportsGameWatchRows(channel = { GameChannelRow(it) }, replay = { match, label, play -> HighlightsRow(match, label, play) },
                heading = { title, count, controls -> GameChannelHeader(title, count, page.bestFirst, sortMenu, { sortMenu = !sortMenu }, controls) })
            LaunchedEffect(page.active, page.modalOpen) {
                if (page.active && !page.modalOpen) {
                    if (!restoreTabFocus || !runCatching { tabFocus[tabs[tabIndex].title]?.requestFocus() ?: false }.getOrDefault(false)) {
                        runCatching { back.requestFocus() }
                    }
                }
            }
            var fullTable by rememberSaveable(ev.id) { mutableStateOf(false) }
            val places = if (!page.hideScores && sides.size == 2) {
                val rows = page.table?.groups.orEmpty().flatMap { it.rows }
                sides.mapNotNull { side -> rows.firstOrNull { row ->
                    row.id == side.team.id || row.name.equals(side.team.name, ignoreCase = true) ||
                        row.shortName.equals(side.team.name, ignoreCase = true)
                }?.pos }.takeIf { it.size == 2 }
            } else null
            val titleBlock: @Composable () -> Unit = {
                Column {
                    val title = if (sides.size == 2 && !page.hideScores) {
                        "${sides[0].team.name} ${if (sport.homeFirst) "vs" else "at"} ${sides[1].team.name}"
                    } else safeGameTitle(ev, page.hideScores)
                    MuiText(title, size = 26, strong = true, maxLines = 2)
                    val detail = listOfNotNull(page.extras?.venue,
                        places?.let { stringResource(Res.string.msp_in_the_table, Standings.ordinal(it[0]), Standings.ordinal(it[1])) },
                        ev.displaySubtitle().takeUnless { page.hideScores || sides.size == 2 },
                        if (sides.size != 2) startLabel(ev, page.use24h) else null).distinct().joinToString(" · ")
                    if (detail.isNotEmpty()) MuiText(detail, size = 17, color = Mui.Dim, maxLines = 1, modifier = Modifier.padding(top = 4.dp))
                    if (!page.hideScores && sides.size != 2) ev.about?.let { MuiText(it, size = 16, color = Mui.Dim, maxLines = 4) }
                }
            }
            val actionsBlock: @Composable () -> Unit = {
                val delayAction = if (page.onScoreDelay != null) listOf(SportsGameAction("delay",
                    stringResource(Res.string.livetv_sports_score_delay)) { delayMenu = true }) else emptyList()
                val order = listOf("reminder", "switch", "record", "start", "alerts", "pin", "follow", "watch", "fix", "preview", "multiview", "table", "region", "delay")
                GameActions((page.actions + delayAction).sortedBy { order.indexOf(it.kind).takeIf { i -> i >= 0 } ?: order.size })
            }
            val tabBar: @Composable () -> Unit = {
                GameHorizontalRow(Modifier.testTag("desktop-game-tabs"), 8.dp) {
                    tabs.forEachIndexed { index, tab ->
                        val focus = tabFocus.getOrPut(tab.title) { FocusRequester() }
                        val bring = remember(tab.title) { BringIntoViewRequester() }
                        LaunchedEffect(tabIndex) { if (index == tabIndex) bring.bringIntoView() }
                        val pick = { tabKey = if (index == 0) "watch" else tab.title }
                        MuiPill(tab.title, tabIndex == index, height = 42.dp, off = Color.Transparent,
                            modifier = Modifier.bringIntoViewRequester(bring).onPreviewKeyEvent { event ->
                                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                val next = when (event.key) {
                                    Key.DirectionLeft -> index - 1
                                    Key.DirectionRight -> index + 1
                                    else -> return@onPreviewKeyEvent false
                                }
                                val target = tabs.getOrNull(next) ?: return@onPreviewKeyEvent false
                                tabKey = if (next == 0) "watch" else target.title
                                tabFocus[target.title]?.requestFocus() == true
                            }, requester = focus,
                            vector = gameTabIcon(tab.title, index == 0, ev.state == GameState.POST),
                            onFocusChange = { if (it && MuiInput.keyboard) { restoreTabFocus = true; pick() } }, onClick = { focus.requestFocus(); pick() })
                    }
                }
                Box(Modifier.fillMaxWidth().padding(top = 3.dp).height(1.dp).background(Mui.Line))
            }
            val content: LazyListScope.() -> Unit = {
                if (tabIndex == 0) page.watchOn(this, watchRows)
                else {
                    val tab = tabs[tabIndex]
                    if (!modernGameDetail(tabKinds[tab.title], page, sides, fullTable) { fullTable = !fullTable }) {
                        if (tab in page.tabs) page.details(this, tab, watchRows)
                        else item("extra:" + tab.title) { tab.content() }
                    }
                }
            }
            Box(Modifier.fillMaxSize()) {
                MuiGameDrawer(page.active && !page.modalOpen, close, if (sortMenu || delayMenu) close else page.onBack) {
                    Column(Modifier.fillMaxSize()) {
                        // Keep the player outside the lazy list and at one composition site across resizes.
                        if (preview != null) BoxWithConstraints(Modifier.fillMaxWidth().padding(start = 28.dp, top = 24.dp, end = 28.dp)) {
                            val videoWidth = minOf(330.dp, (maxWidth - 14.dp) / 2f)
                            Row(Modifier.fillMaxWidth().height(videoWidth * 9f / 16f),
                                horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                preview(Modifier.width(videoWidth).fillMaxHeight().clip(RoundedCornerShape(18.dp)))
                                Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) { header(true) }
                            }
                        }
                        GameDetailList(state, Modifier.weight(1f), preview != null) {
                            if (preview == null) item("head") { header(false) }
                            item("title") { titleBlock() }
                            item("actions") { actionsBlock() }
                            item("tabs") { tabBar() }
                            content()
                            if (page.games.size >= 2) item("games") {
                                GamesStrip(page.games, ev.id, page.hideScores, page.use24h, page.onPickGame)
                            }
                        }
                    }
                    Row(Modifier.align(Alignment.TopEnd).padding(top = 5.dp, end = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                        FullscreenActionButton(buttonSize = 22.dp, iconSize = 14.dp, contentColor = Mui.Dim)
                        MuiFocusBox(Modifier.size(24.dp), requester = back, shape = CircleShape, scale = 1f,
                            onClick = if (sortMenu || delayMenu) close else page.onBack) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                androidx.compose.material3.Icon(Icons.Filled.Close, stringResource(Res.string.action_close),
                                    tint = Mui.Text, modifier = Modifier.size(15.dp))
                            }
                        }
                    }
                }
                if (delayMenu) {
                    MuiMenu(stringResource(Res.string.livetv_sports_score_delay),
                        subtitle = stringResource(Res.string.livetv_sports_score_delay_description),
                        items = SportsScoreDelay.CHOICES.map { seconds ->
                            MuiItem(scoreDelayText(seconds), selected = seconds == page.scoreDelaySeconds, onClick = {
                                page.onScoreDelay?.invoke(seconds)
                                delayMenu = false
                            })
                        }, onClose = { delayMenu = false })
                }
                page.fixMatch?.invoke { title, subtitle, options, close -> MuiFixMatchPanel(title, subtitle, options, close) }
                page.recording?.let { recording ->
                    MuiRecordGameDialog(safeGameTitle(ev, page.hideScores), recording.channels, recording.defaultMinutes,
                        recording.onClose, recording.onRecord)
                }
            }
        }
    }
}

@Composable
internal fun GameHorizontalRow(modifier: Modifier = Modifier, spacing: Dp = 10.dp, content: @Composable RowScope.() -> Unit) {
    val state = rememberScrollState()
    Row(modifier.fillMaxWidth().onDesktopHorizontalWheel { state.dispatchRawDelta(it) }
        .horizontalScroll(state).padding(vertical = 5.dp),
        horizontalArrangement = Arrangement.spacedBy(spacing), verticalAlignment = Alignment.CenterVertically, content = content)
}

@Composable
private fun GameActions(actions: List<SportsGameAction>) {
    var hoveredLabel by remember { mutableStateOf<String?>(null) }
    Column {
    GameHorizontalRow(Modifier.testTag("desktop-game-actions")) {
        actions.forEach { action ->
            val icon = when (action.kind) {
                "watch" -> Icons.Filled.PlayArrow
                "delay" -> Icons.Filled.Timer
                "preview" -> Icons.Filled.LiveTv
                "record" -> Icons.Filled.FiberManualRecord
                "reminder" -> Icons.Filled.NotificationsNone
                "switch" -> Icons.Filled.FastForward
                "follow" -> Icons.Filled.StarBorder
                "multiview" -> Icons.Filled.GridView
                "start" -> Icons.Filled.Replay
                "pin" -> Icons.Filled.PushPin
                "alerts" -> Icons.Filled.Campaign
                "fix" -> Icons.Filled.Build
                "region" -> Icons.Filled.Language
                else -> Icons.Filled.Leaderboard
            }
            val label = when (action.kind) {
                "switch" -> stringResource(if (action.selected) Res.string.msp_auto_switch_on else Res.string.msp_auto_switch)
                "alerts" -> stringResource(if (action.selected) Res.string.msp_score_alerts_on else Res.string.msp_score_alerts)
                "pin" -> stringResource(if (action.selected) Res.string.msp_pinned else Res.string.mpb_pin)
                "follow" -> stringResource(if (action.selected) Res.string.msp_following_team else Res.string.msp_follow_team, action.label)
                else -> action.label
            }
            run {
                val interaction = remember { MutableInteractionSource() }
                val hovered by interaction.collectIsHoveredAsState()
                var focused by remember { mutableStateOf(false) }
                LaunchedEffect(hovered, focused, label) {
                    // A focused button already shows its own name.
                    if (hovered && !focused) hoveredLabel = label else if (hoveredLabel == label) hoveredLabel = null
                }
                MuiActionRound(icon, label, modifier = Modifier.testTag("game-action:${action.kind}").onFocusChanged { focused = it.hasFocus }.hoverable(interaction),
                    size = 46.dp, tint = Mui.Live.takeIf { action.kind == "record" }, selected = action.selected, onClick = action.onClick)
            }
        }
    }
    if (hoveredLabel != null) MuiText(hoveredLabel.orEmpty(), size = 14, strong = true, color = Mui.Dim)
    }
}

@Composable
private fun GameCrest(team: TeamInfo, size: Dp, onTeam: (TeamInfo) -> Unit) {
    MuiFocusBox(Modifier.size(size), shape = RoundedCornerShape(14.dp), scale = 1f,
        onClick = { onTeam(team) }, onLong = { onTeam(team) }) { if (LocalGameArtwork.current) MuiTeamLogo(team, size) else MuiLogo(null, size, name = team.abbr) }
}

@Composable
private fun GameHeader(
    ev: SportsEvent, league: com.nuvio.app.features.livetv.sports.League?, sides: List<Side>, two: Boolean, use24h: Boolean, hideScores: Boolean,
    onTeam: (TeamInfo) -> Unit, x: GameExtras? = null, table: Standings? = null, now: Long = System.currentTimeMillis(),
    /** Beside the video window (board 33): as tall as the window, smaller crests. */
    compact: Boolean = false,
) {
    if (!two) {
        val art = rememberEventArt(ev, league, hideScores)
        if (league?.sport == Sport.FIGHTING) MuiUfcEventPage(ev, art)
        else if (art != null) EventHero(art)
        else Box(Modifier.fillMaxWidth().height(112.dp).clip(RoundedCornerShape(22.dp))
            .sportsGradient(officialLeagueColor(league), companion(officialLeagueColor(league))), contentAlignment = Alignment.Center) {
            LeagueDisc(league, 72.dp, label = league?.short.orEmpty())
        }
        return
    }
    val c1 = if (LocalGameArtwork.current) rememberTeamPaint(sides[0].team) else teamColor(sides[0].team)
    val c2 = if (LocalGameArtwork.current) rememberTeamPaint(sides[1].team) else teamColor(sides[1].team)
    val logo = if (LocalGameArtwork.current) rememberLeagueLogo(league) else null
    // Board 38: before kick-off, each side's place in the table, chance of winning and last five, with the start
    // time, how long until it and the last meeting in the middle.
    if (ev.state == GameState.PRE && !hideScores && !compact) {
        val pre = remember(ev.id, table, x) { preGameTeams(ev, sides, table, x) }
        if (pre.values.any { !it.isEmpty } || x?.meetings?.isNotEmpty() == true) {
            Box(Modifier.fillMaxWidth().height(150.dp).clip(RoundedCornerShape(18.dp)).sportsGradient(c1, c2)) {
                Row(Modifier.fillMaxSize().padding(horizontal = 26.dp), verticalAlignment = Alignment.CenterVertically) {
                    PreTeam(sides[0], pre[sides[0].team.id], Modifier.weight(1f), onTeam)
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (ev.hasTime) MuiText(formatClock(ev.startMs, use24h), size = 26, weight = FontWeight.Normal)
                        else MuiText(startLabel(ev, use24h), size = 20, weight = FontWeight.Normal)
                        if (ev.hasTime) MuiText(gameCountdown(ev.startMs, now), size = 14, weight = FontWeight.SemiBold, color = Color(0xFFE3E7EE))
                        Box(Modifier.clip(RoundedCornerShape(50)).background(Color(0x99000000)).padding(horizontal = 10.dp, vertical = 4.dp)) {
                            MuiText(league?.name ?: "", size = 12, weight = FontWeight.SemiBold)
                        }
                        x?.meetings?.firstOrNull()?.let { m ->
                            var text = m.text
                            sides.forEach { sd -> if (sd.team.abbr.isNotBlank()) text = text.replace(sd.team.name, sd.team.abbr) }
                            val month = m.dateMs?.let { SimpleDateFormat("MMM", Locale.getDefault()).format(Date(it)) }
                            MuiText(stringResource(Res.string.iptv_sports_last_met, text + (month?.let { " · $it" } ?: "")), size = 11, color = Color(0xFFCFD5DF))
                        }
                    }
                    PreTeam(sides[1], pre[sides[1].team.id], Modifier.weight(1f), onTeam, end = true)
                }
            }
            return
        }
    }
    Box(Modifier.fillMaxWidth().then(if (compact) Modifier.fillMaxHeight() else Modifier.height(130.dp)).clip(RoundedCornerShape(22.dp)).sportsGradient(c1, c2)) {
        Row(Modifier.fillMaxSize().padding(horizontal = if (compact) 20.dp else 32.dp), verticalAlignment = Alignment.CenterVertically) {
            GameCrest(sides[0].team, if (compact) 64.dp else 80.dp, onTeam)
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                when (ev.state) {
                    GameState.LIVE -> MuiLiveTag(text = listOf(stringResource(Res.string.mpb_live).uppercase(Locale.getDefault()), ev.displayStatus().takeUnless { hideScores }).filter { !it.isNullOrBlank() }.joinToString(" · "))
                    GameState.PRE -> MuiText(startLabel(ev, use24h), size = 17, weight = FontWeight.SemiBold, color = Color(0xFFE6E8EC))
                    GameState.POST -> MuiText((if (hideScores) stringResource(Res.string.livetv_sports_final) else cornerStatus(ev, use24h, false)).uppercase(Locale.getDefault()), size = 15, strong = true, color = Color(0xFFE6E8EC))
                    GameState.OFF -> MuiText(cornerStatus(ev, use24h, hideScores), size = 15, strong = true, color = Color(0xFFE6E8EC))
                }
                if (ev.hasScore && !hideScores) MuiText("${sides[0].score} – ${sides[1].score}", size = 46, weight = FontWeight.Normal)
                else MuiText(stringResource(Res.string.modern_game_versus), size = 30, weight = FontWeight.Normal)
                Row(
                    Modifier.clip(RoundedCornerShape(50)).background(Color(0xCC000000)).padding(horizontal = 14.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (logo != null) { com.nuvio.app.features.livetv.sports.SportsLogoImage(logo, 22.dp, null); Spacer(Modifier.width(8.dp)) }
                    MuiText(league?.name ?: "", size = 16, weight = FontWeight.SemiBold)
                }
            }
            GameCrest(sides[1].team, if (compact) 64.dp else 80.dp, onTeam)
        }
    }
}

/** One side of the pre-kick-off band: its crest, then TABLE and WIN side by side and FORM (last five) under them. */
@Composable
private fun PreTeam(side: Side, t: PreGameTeam?, modifier: Modifier, onTeam: (TeamInfo) -> Unit, end: Boolean = false) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = if (end) Arrangement.End else Arrangement.Start) {
        if (!end) { GameCrest(side.team, 72.dp, onTeam); Spacer(Modifier.width(14.dp)) }
        if (t != null && !t.isEmpty) Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                t.place?.let { Column { PreLabel(stringResource(Res.string.iptv_sports_table_fallback)); MuiText(Standings.ordinal(it), size = 17) } }
                t.win?.let { Column { PreLabel(stringResource(Res.string.iptv_sports_win_label)); MuiText("${Math.round(it)}%", size = 17, weight = FontWeight.Black) } }
            }
            t.form?.takeIf { it.isNotEmpty() }?.let { f ->
                Column {
                    PreLabel(stringResource(Res.string.iptv_sports_stat_form))
                    Spacer(Modifier.height(3.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        f.forEach { r ->
                            Box(Modifier.size(12.dp).clip(RoundedCornerShape(3.dp)).background(
                                when (r) { 'W' -> Color(0xFF2E9E5B); 'L' -> Color(0xFFC0392B); else -> Color(0xFF5A5F6E) }
                            ))
                        }
                    }
                }
            }
        }
        if (end) { Spacer(Modifier.width(14.dp)); GameCrest(side.team, 72.dp, onTeam) }
    }
}

@Composable
private fun PreLabel(text: String) = MuiText(text.uppercase(Locale.getDefault()), size = 10, weight = FontWeight.Bold, color = Color.White.copy(alpha = 0.6f))


@Composable
private fun scoreDelayText(seconds: Int): String = when {
    seconds == 0 -> stringResource(Res.string.livetv_sports_score_delay_off)
    seconds == 60 -> stringResource(Res.string.livetv_sports_score_delay_one_minute)
    seconds % 60 == 0 -> stringResource(Res.string.livetv_sports_score_delay_minutes, seconds / 60)
    else -> stringResource(Res.string.livetv_sports_score_delay_seconds, seconds)
}

@Composable
private fun GameDetailList(state: LazyListState, modifier: Modifier, hasPreview: Boolean, content: LazyListScope.() -> Unit) {
    Box(modifier.fillMaxWidth()) {
        LazyColumn(state = state, modifier = Modifier.fillMaxSize().testTag("desktop-game-content"),
            contentPadding = PaddingValues(start = 28.dp, end = 28.dp, top = if (hasPreview) 12.dp else 24.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
        NuvioDesktopVerticalScrollbar(state, Modifier.align(Alignment.CenterEnd).fillMaxHeight())
    }
}

@Composable
private fun gameTabIcon(title: String, watch: Boolean, post: Boolean): androidx.compose.ui.graphics.vector.ImageVector = when {
    watch -> if (post) Icons.Filled.History else Icons.Filled.LiveTv
    title == stringResource(Res.string.livetv_sports_match_overview) -> Icons.Filled.Dashboard
    title == stringResource(Res.string.livetv_sports_match_timeline) -> Icons.Filled.Timeline
    title == stringResource(Res.string.livetv_sports_match_stats) -> Icons.Filled.BarChart
    title == stringResource(Res.string.livetv_sports_match_lineups) -> Icons.Filled.Groups
    title == stringResource(Res.string.livetv_sports_match_table) -> Icons.Filled.Leaderboard
    title == stringResource(Res.string.sports_roster_top_players) -> Icons.Filled.EmojiEvents
    title == stringResource(Res.string.livetv_sports_match_win_chance) || title == stringResource(Res.string.livetv_sports_match_chances) -> Icons.Filled.Percent
    title == stringResource(Res.string.iptv_sports_replays_heading) -> Icons.Filled.VideoLibrary
    title == stringResource(Res.string.iptv_sports_tab_fight_card) -> Icons.Filled.SportsMma
    title == stringResource(Res.string.iptv_sports_tab_results) || title == stringResource(Res.string.iptv_sports_tab_leaderboard) -> Icons.Filled.EmojiEvents
    title == stringResource(Res.string.iptv_sports_tab_matches) -> Icons.Filled.SportsTennis
    title == stringResource(Res.string.livetv_sports_match_form) || title == stringResource(Res.string.livetv_sports_match_head_to_head) -> Icons.Filled.Timeline
    else -> Icons.Filled.Info
}

@Composable
private fun gameCountdown(start: Long, now: Long): String {
    val minutes = (start - now) / 60_000L
    return if (minutes in 60..1439 && minutes % 60 == 0L)
        stringResource(Res.string.modern_game_countdown_hours, (minutes / 60).toInt())
    else countdownLabel(start, now)
}
