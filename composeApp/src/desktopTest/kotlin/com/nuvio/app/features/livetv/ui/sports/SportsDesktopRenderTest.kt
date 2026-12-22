package com.nuvio.app.features.livetv.ui.sports

import com.nuvio.app.features.livetv.mui.GameRow
import com.nuvio.app.features.livetv.mui.LeagueBadgeWindow
import com.nuvio.app.features.livetv.mui.MuiTheme
import com.nuvio.app.features.livetv.mui.SportsCardDates
import com.nuvio.app.features.livetv.mui.SportsColumn
import com.nuvio.app.features.livetv.mui.LocalSportsArtwork
import java.util.Locale
import java.util.TimeZone
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import com.nuvio.app.UiThreadRule
import com.nuvio.app.oneThreadScene
import com.nuvio.app.pointerInput
import com.nuvio.app.keyInput
import com.nuvio.app.draw
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.nuvio.app.core.ui.LocalScreenActive
import com.nuvio.app.core.ui.NuvioTheme
import com.nuvio.app.core.ui.nuvio
import com.nuvio.app.core.ui.nuvioSafeBottomPadding
import com.nuvio.app.features.livetv.model.LiveChannel
import com.nuvio.app.features.livetv.sports.*
import org.jetbrains.skia.EncodedImageFormat
import org.junit.Assume.assumeTrue
import java.nio.file.Files
import java.nio.file.Path
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull

/** Optional visual review, not a golden-image comparison. No window, app startup, or feeds. */
@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class SportsDesktopRenderTest {
    @get:org.junit.Rule val uiThread = UiThreadRule()

    @Test
    fun renderSportsHub() {
        val output = System.getProperty("SPORTS_RENDER_DIR")?.takeIf { it.isNotBlank() }
            ?: System.getenv("SPORTS_RENDER_DIR")?.takeIf { it.isNotBlank() }
        assumeTrue("Set SPORTS_RENDER_DIR to generate Sports Hub PNGs", output != null)
        val folder = Files.createDirectories(Path.of(checkNotNull(output)))
        val data = Fixtures()
        var frame = 0L
        fun ImageComposeScene.advance() {
            repeat(8) {
                frame += 16_000_000L
                draw(frame).close()
            }
        }
        fun ImageComposeScene.pngBytes(): ByteArray = draw(frame).use { image ->
            assertNotNull(image.encodeToData(EncodedImageFormat.PNG)).use { it.bytes }
        }
        fun ImageComposeScene.png(name: String): ByteArray = pngBytes().also {
            Files.write(folder.resolve("$name.png"), it)
        }
        fun capture(width: Int = 1440, height: Int = 900, scale: Int = 1, content: @Composable () -> Unit,
                    block: ImageComposeScene.() -> Unit) {
            val windowInfo = object : WindowInfo {
                override val isWindowFocused = true
                override val containerSize = IntSize(width * scale, height * scale)
                override val containerDpSize = DpSize(width.dp, height.dp)
            }
            val scene = oneThreadScene(width * scale, height * scale, Density(scale.toFloat())) {
                CompositionLocalProvider(LocalWindowInfo provides windowInfo, LocalScreenActive provides false) {
                    NuvioTheme(darkTheme = true) {
                        Column(Modifier.fillMaxSize().background(MaterialTheme.nuvio.colors.background)) { content() }
                    }
                }
            }
            try {
                scene.advance()
                scene.block()
            } finally {
                scene.close()
            }
        }

        // A result-only rail may already be composed when the upcoming fixture arrives.
        fun neutral(event: SportsEvent): SportsEvent = event.copy(
            leagueId = "fixture/cup", title = "Competition ${event.id}", away = null, home = null,
        )
        val past = data.games.filter { it.state == GameState.POST }.take(5).map(::neutral)
        val upcoming = neutral(data.upcoming)
        var loaded by mutableStateOf(false)
        capture(width = 720, height = 210, content = {
            val games = if (loaded) past + upcoming else past
            MuiTheme {
                GameRow("Fixture Cup", games, games.lastIndex, emptyMap(), SportsCardDates(data.now, TimeZone.getDefault(), Locale.US),
                    true, true, remember { LeagueBadgeWindow<coil3.Image>() }, {}, {})
            }
        }) {
            loaded = true
            advance()
            val first = semanticsOwners.flatMap { it.getAllSemanticsNodes(mergingEnabled = false) }
                .firstOrNull { node -> node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == upcoming.title } == true }
            val left = assertNotNull(first, "Late upcoming game is missing").boundsInRoot.left
            assertFalse(left !in 4f..100f, "Expected the upcoming game at the left edge, got $left")
        }

        capture(content = {
            MuiTheme {
                CompositionLocalProvider(LocalSportsArtwork provides false) {
                    SportsColumn {
                        items((0..20).toList(), key = { it }) { index ->
                            GameRow("Fixture division ${index + 1}", past + upcoming, 0, emptyMap(),
                                SportsCardDates(data.now, TimeZone.getDefault(), Locale.US),
                                true, true, remember { LeagueBadgeWindow<coil3.Image>() }, {}, {})
                        }
                    }
                }
            }
        }) {
            fun texts() = semanticsOwners.flatMap { it.getAllSemanticsNodes(mergingEnabled = false) }
                .flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty().map { text -> text.text } }
            val before = texts()
            repeat(8) {
                pointerInput(PointerEventType.Scroll, Offset(300f, 390f), scrollDelta = Offset(0f, 8f), type = PointerType.Mouse)
                advance()
            }
            assertFalse(before == texts(), "The Modern Sports column did not scroll")
        }
        capture(width = 1000, content = { HubChrome(data, mine = true); MySports(data, false) }) { png("07-my-sports-narrow") }
        capture(width = 738, height = 172, content = { SampleRow(data, data.nflLive) }) {
            val before = pngBytes()
            pointerInput(PointerEventType.Move, Offset(126f, 70f), type = PointerType.Mouse)
            advance()
            assertFalse(before.contentEquals(png("03-card-hover")), "The offscreen pointer did not highlight the card")
        }
        capture(height = 968, content = { HubChrome(data, mine = false); AllEvents(data) }) {
            png("04-all-events")
        }
        var live by mutableStateOf(data.nflLive)
        capture(width = 738, height = 172, scale = 2, content = { SampleRow(data, live) }) {
            val before = pngBytes()
            // Keep the event ID and slot stable, as in the hub's next feed update.
            live = live.copy(home = checkNotNull(live.home).copy(score = "27"))
            advance()
            assertFalse(before.contentEquals(png("05-cards-closeup")), "The score update did not render")
        }
        var watches = 0
        var details = 0
        val playActions = SportsActions(onPlay = { _, _ -> watches++ }, onPlayCatchup = { _, _ -> },
            onOpenGame = { details++ }, onOpenLeague = {})
        capture(width = 738, height = 210, content = {
            Box(Modifier.padding(22.dp)) {
                DesktopLiveOnChannelsRow(liveOnChannels(data.today.filter { it.state == GameState.LIVE }, data.matches, data.now), data.now, true, false, playActions)
            }
        }) {
            val before = pngBytes()
            pointerInput(PointerEventType.Move, Offset(126f, 97f), type = PointerType.Mouse)
            advance()
            fun detailsChip() = semanticsOwners.flatMap { it.getAllSemanticsNodes(mergingEnabled = false) }
                .firstOrNull { node -> node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "Game details" } == true }
            val chipPosition = assertNotNull(detailsChip(), "Mouse hover should reveal Game details").boundsInRoot.center
            assertFalse(before.contentEquals(png("06-card-details-hover")), "The watch card did not highlight")
            fun click(at: Offset) {
                pointerInput(PointerEventType.Move, at, type = PointerType.Mouse)
                pointerInput(PointerEventType.Press, at, type = PointerType.Mouse,
                    button = PointerButton.Primary, buttons = PointerButtons(isPrimaryPressed = true))
                pointerInput(PointerEventType.Release, at, type = PointerType.Mouse, button = PointerButton.Primary)
                advance()
            }
            click(Offset(126f, 97f))
            assertEquals(1, watches)
            click(chipPosition)
            assertEquals(1, details)
            assertEquals(1, watches, "Clicking details also started playback")
        }
        capture(width = 400, height = 170, content = {
            DesktopSportsGameCard(data.nflLive, data.follows, data.now, true, false, 2,
                Modifier.width(222.dp), channelName = "FOX Sports", onOpenGame = { details++ }) { watches++ }
        }) {
            fun key(key: Key) {
                keyInput(KeyEvent(key, KeyEventType.KeyDown))
                keyInput(KeyEvent(key, KeyEventType.KeyUp))
                advance()
            }
            key(Key.Tab)
            key(Key.Tab)
            key(Key.Enter)
            assertEquals(2, details, "Keyboard focus should reveal and reach Game details")
            assertEquals(1, watches, "Keyboard details activation also started playback")
        }
    }

    @Composable
    private fun HubChrome(data: Fixtures, mine: Boolean) {
        val tokens = MaterialTheme.nuvio
        SportsHubHeader("Sports", sportsClock(data.now), onBack = {}) {
            IconButton(onClick = {}) { Icon(Icons.Filled.GridView, "Open Multiview", tint = tokens.colors.textPrimary) }
            IconButton(onClick = {}) { Icon(Icons.Filled.Refresh, "Refresh", tint = tokens.colors.textPrimary) }
            IconButton(onClick = {}) { Icon(Icons.Filled.Tune, "Sports settings", tint = tokens.colors.textPrimary) }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier.weight(1f).horizontalScroll(rememberScrollState()).padding(vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SportsHubTab("My Sports", selected = mine, onClick = {})
                SportsHubTab("All Events", selected = !mine, onClick = {})
                SportsHubTab("Following", selected = false, onClick = {})
                SportsHubTab("Networks", selected = false, onClick = {})
            }
            SportsSearchBar("", {}, Modifier.weight(0.65f))
            IconButton(onClick = {}) { Icon(Icons.Filled.Visibility, "Hide scores", tint = tokens.colors.textPrimary) }
        }
    }

    @Composable
    private fun MySports(data: Fixtures, scroll: Boolean) {
        // Use the same pure row preparation and deduplication as MySportsTab, without observing the repository.
        val page = remember(data) { SportsRows.build(data.games, data.follows, data.now) { isMine(it, data.follows) } }
        val rows = remember(page) { desktopSportsRows(page) }
        val state = rememberLazyListState()
        LaunchedEffect(scroll) { if (scroll) state.scrollToItem(2) }
        LazyColumn(
            modifier = Modifier.fillMaxSize(), state = state,
            contentPadding = PaddingValues(top = 8.dp, bottom = nuvioSafeBottomPadding(16.dp)),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            item(key = "hero") {
                DesktopMySportsHero(page.heroes, data.matches, data.follows, data.tables, data.now, true, false,
                    data.actions, Modifier.padding(horizontal = 16.dp))
            }
            items(rows, key = { it.key }) { row ->
                Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
                    DesktopMySportsHeader(row, data.tables, data.now, data.actions)
                    if (row.events.isNotEmpty()) {
                        DesktopTimeline(row, data.now) { game -> Card(data, game, Modifier.width(222.dp)) }
                    }
                }
            }
        }
    }

    @Composable
    private fun AllEvents(data: Fixtures) {
        // AllEventsTab observes live channels, repository settings and day-load side effects.
        // Render the live channel strip and league grids, as when scrolled past the hero.
        listOf(listOf("All", "🏈 Football", "🏀 Basketball"), listOf("Yesterday", "Today", "Tomorrow", "Tue", "Wed", "Thu", "Fri", "Sat"))
            .forEachIndexed { index, labels ->
                Row(Modifier.padding(horizontal = 12.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    labels.forEach { text -> SportsHubTab(text, selected = text == if (index == 0) "All" else "Today", onClick = {}) }
                }
            }
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val columns = ((maxWidth - 22.dp) / 342.dp).toInt().coerceIn(1, 8)
            val live = data.today.filter { it.state == GameState.LIVE }
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = nuvioSafeBottomPadding(16.dp)),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item { DesktopLiveOnChannelsRow(liveOnChannels(live, data.matches, data.now), data.now, true, false, data.actions) }
                item {
                    Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Leagues", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.nuvio.colors.textPrimary)
                            Text("Showing 2 leagues", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.nuvio.colors.textMuted)
                        }
                        TextButton(onClick = {}) { Text("Edit League List") }
                    }
                }
                data.today.groupBy { it.leagueId }.forEach { (id, games) ->
                    val league = checkNotNull(SportsCatalog.league(id))
                    item(key = "league/$id") {
                        LeagueGroupHeader(league, league.name, games.count { it.state == GameState.LIVE },
                            games.count { data.channelCount(it) > 0 }, games.size, true, {}, {}, wide = true)
                    }
                    sportsGameRows(id, games, columns) { game, modifier ->
                        SportsHubGameCard(game, data.follows, data.now, true, false, data.channelCount(game), modifier,
                            showLeague = false, onHighlights = {}) {}
                    }
                }
            }
        }
    }

    @Composable
    private fun SampleRow(data: Fixtures, live: SportsEvent) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 26.dp).padding(top = 22.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            listOf(live, data.upcoming, data.finished).forEach { Card(data, it, Modifier.width(222.dp)) }
        }
    }

    @Composable
    private fun Card(data: Fixtures, game: SportsEvent, modifier: Modifier) {
        DesktopSportsGameCard(game, data.follows, data.now, true, false, data.channelCount(game), modifier, onHighlights = {}) {}
    }

    private class Fixtures {
        val now = Instant.parse("2025-11-16T21:00:00Z").toEpochMilli()
        private val hour = 3_600_000L
        private val nfl = "football/nfl"
        private val nba = "basketball/nba"
        private fun team(league: String, city: String, name: String, abbr: String, color: Long, record: String) =
            TeamInfo(league, abbr, name, "$city $name", abbr, city, color, null, null, record)

        private val det = team(nfl, "Detroit", "Lions", "DET", 0xFF0076B6, "7-2")
        private val chi = team(nfl, "Chicago", "Bears", "CHI", 0xFFC83803, "5-4")
        private val phi = team(nfl, "Philadelphia", "Eagles", "PHI", 0xFF004C54, "7-2")
        private val gb = team(nfl, "Green Bay", "Packers", "GB", 0xFF203731, "6-3")
        private val kc = team(nfl, "Kansas City", "Chiefs", "KC", 0xFFE31837, "6-3")
        private val buf = team(nfl, "Buffalo", "Bills", "BUF", 0xFF00338D, "7-2")
        private val bal = team(nfl, "Baltimore", "Ravens", "BAL", 0xFF241773, "5-4")
        private val pit = team(nfl, "Pittsburgh", "Steelers", "PIT", 0xFFFFB612, "6-3")
        private val bos = team(nba, "Boston", "Celtics", "BOS", 0xFF007A33, "10-3")
        private val nyk = team(nba, "New York", "Knicks", "NYK", 0xFF006BB6, "8-5")
        private val den = team(nba, "Denver", "Nuggets", "DEN", 0xFF0E2240, "9-4")
        private val lal = team(nba, "Los Angeles", "Lakers", "LAL", 0xFF552583, "8-5")
        private val gsw = team(nba, "Golden State", "Warriors", "GSW", 0xFF1D428A, "7-6")
        private val phx = team(nba, "Phoenix", "Suns", "PHX", 0xFFE56020, "7-6")
        private val okc = team(nba, "Oklahoma City", "Thunder", "OKC", 0xFF007AC1, "11-2")
        private val min = team(nba, "Minnesota", "Timberwolves", "MIN", 0xFF0C2340, "8-5")

        private fun game(id: String, away: TeamInfo, home: TeamInfo, offset: Long, state: GameState = GameState.PRE,
                         a: Int? = null, h: Int? = null, status: String? = null, progress: Float? = null, situation: String? = null) =
            SportsEvent(id, home.leagueId, now + offset, true, state, "${away.fullName} at ${home.fullName}", null, status,
                Side(away, a?.toString(), away.record, state == GameState.POST && a != null && h != null && a > h, home = false),
                Side(home, h?.toString(), home.record, state == GameState.POST && a != null && h != null && h > a, home = true,
                    onOffense = state == GameState.LIVE && home.leagueId == nfl),
                broadcasts = listOf(if (home.leagueId == nfl) "FOX" else "ESPN"), situation = situation, progress = progress)

        val nflLive = game("nfl-live", chi, det, -2 * hour, GameState.LIVE, 17, 24, "3rd · 4:12", .66f, "DET ball · 2nd & 7 at CHI 38")
        private val nbaLive = game("nba-live", nyk, bos, -hour, GameState.LIVE, 82, 91, "3rd · 2:38", .70f)
        val upcoming = game("nfl-next", kc, buf, 2 * hour, status = "Scheduled")
        val finished = game("nba-final", gsw, phx, -4 * hour, GameState.POST, 108, 115, "Final")
        val today = listOf(
            nflLive, nbaLive,
            game("nfl-live-2", pit, bal, -hour, GameState.LIVE, 13, 10, "Halftime", .50f, "BAL ball · 1st & 10"),
            game("nfl-next-2", gb, phi, hour / 2), upcoming,
            game("nfl-final", buf, bal, -5 * hour, GameState.POST, 27, 20, "Final"),
            game("nfl-final-2", kc, gb, -5 * hour, GameState.POST, 21, 24, "Final (OT)"),
            game("nba-next-1", lal, den, hour), game("nba-next-2", min, okc, 2 * hour),
            game("nba-next-3", gsw, nyk, 3 * hour), finished,
            game("nba-final-2", okc, lal, -4 * hour, GameState.POST, 121, 114, "Final"),
        )
        val games = today + listOf(
            game("lions-final", det, gb, -7 * 24 * hour, GameState.POST, 31, 24, "Final"),
            game("lions-final-2", phi, det, -2 * 24 * hour, GameState.POST, 20, 28, "Final"),
            game("celtics-final", bos, den, -24 * hour, GameState.POST, 112, 105, "Final"),
            game("nba-next-4", den, bos, 26 * hour), game("nba-next-5", phx, min, 29 * hour),
            game("nfl-next-3", bal, det, 5 * 24 * hour), game("nfl-next-4", chi, pit, 7 * 24 * hour),
            game("lions-next", kc, det, 14 * 24 * hour), game("celtics-next", bos, okc, 9 * 24 * hour),
            game("nfl-next-5", gb, buf, 14 * 24 * hour), game("nfl-next-6", phi, chi, 14 * 24 * hour),
            game("lions-late", det, buf, 21 * 24 * hour), game("lions-road", det, bal, 28 * 24 * hour),
            game("lions-home", chi, det, 35 * 24 * hour), game("celtics-road", bos, lal, 12 * 24 * hour),
            game("celtics-home", den, bos, 14 * 24 * hour), game("celtics-west", bos, min, 16 * 24 * hour),
            game("celtics-east", nyk, bos, 18 * 24 * hour),
            game("nba-next-6", gsw, lal, 9 * 24 * hour), game("nba-next-7", phx, den, 9 * 24 * hour),
        )
        val follows = SportsFollows(
            teams = listOf(det, bos).map { FollowedTeam(it.leagueId, it.id, it.name, it.abbr, it.color, it.logo) },
            leagues = setOf(nfl, nba),
            reminders = listOf(SportsReminder(upcoming.id, upcoming.title, upcoming.startMs)),
        )
        val tables = mapOf(
            nfl to table(listOf(det, gb, chi, phi), "NFC North", "NFC", "WWLWW"),
            nba to table(listOf(bos, nyk, den, lal), "Atlantic", "Eastern", "WLWWW"),
        )
        private fun table(teams: List<TeamInfo>, division: String, conference: String, form: String) = Standings(
            teams.first().leagueId, "2025", StandingsKind.RECORD,
            listOf(StandingsColumn("w", "W"), StandingsColumn("l", "L"), StandingsColumn("pct", "PCT")),
            listOf(StandingsGroup(division, conference, teams.mapIndexed { i, team ->
                val (w, l) = checkNotNull(team.record).split('-').map(String::toInt)
                StandingsRow(team.id, team.name, team.name, team.abbr, null, i + 1,
                    mapOf("w" to w.toString(), "l" to l.toString(), "pct" to "0.${w * 1000 / (w + l)}"), form = form)
            })),
            "Fixture", now,
        )

        private fun match(name: String, number: Int) = ChannelMatch(
            LiveChannel("fixture-$number", "fixture", "Fixture", name, null, null, null, "sports", "Sports", number, "https://example.invalid/$number"),
            100, com.nuvio.app.features.livetv.sports.MatchReason.Legacy("Fixture"), null, "HD", false,
        )
        val matches = mapOf(
            nflLive.id to listOf(match("FOX Sports", 10), match("NFL RedZone", 11)),
            nbaLive.id to listOf(match("ESPN", 12)), upcoming.id to listOf(match("CBS Sports", 13)),
            "nfl-live-2" to listOf(match("CBS", 14)), "nba-next-4" to listOf(match("NBA TV", 15)),
        )
        fun channelCount(game: SportsEvent) = SportsMatcher.groupCopies(matches[game.id].orEmpty()).size
        val actions = SportsActions(onPlay = { _, _ -> }, onPlayCatchup = { _, _ -> }, onOpenGame = {}, onOpenLeague = {})
    }
}
