package com.nuvio.app.features.livetv.mui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.*
import androidx.compose.ui.ExperimentalComposeUiApi
import com.nuvio.app.AppScreenTab
import com.nuvio.app.RootTabHost
import com.nuvio.app.UiThreadRule
import com.nuvio.app.oneThreadScene
import com.nuvio.app.pointerInput
import com.nuvio.app.keyInput
import com.nuvio.app.draw
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.unit.Density
import com.nuvio.app.core.ui.NuvioTheme
import com.nuvio.app.features.livetv.sports.*
import java.io.File
import java.util.Locale
import java.util.TimeZone
import org.jetbrains.compose.resources.stringResource
import kotlin.test.*
import org.jetbrains.skia.EncodedImageFormat

@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class MuiSportsTest {
    @get:org.junit.Rule val uiThread = UiThreadRule()

    private val now = 1_761_000_000_000L
    private fun fixture(i: Int, state: GameState = GameState.PRE) = SportsEvent(
        "fixture-$i", "fixture/indoor", now + i * 3_600_000L, true, state,
        "City Cup · Round ${i + 1}", null, null, null, null, broadcasts = emptyList(),
    )

    @Test
    fun openingCardHoverClickContextAndKeyboard() {
        val log = mutableListOf<String>()
        val table = Standings("fixture/indoor", null, StandingsKind.TABLE, listOf(StandingsColumn("pts", "PTS")),
            listOf(StandingsGroup("City Cup", null, (1..8).map { n ->
                StandingsRow("club-$n", "City Club $n", "Club $n", "C$n", null, n, mapOf("pts" to (25 - n).toString()))
            }, short = "City Cup")), "Fixture", now)
        val fixtures = (0..30).map { fixture(it, if (it < 5) GameState.POST else if (it == 5) GameState.LIVE else GameState.PRE) }
        for ((width, height) in listOf(1440 to 900, 1000 to 650)) {
            MuiInput.keyboard = true
            val scene = oneThreadScene(width, height, Density(1f))
            var frame = 0L
            fun paint(): ByteArray {
                repeat(14) { frame += 40_000_000; scene.draw(frame).close(); Thread.sleep(4) }
                return scene.draw(frame).use { image -> assertNotNull(image.encodeToData(EncodedImageFormat.PNG)).use { it.bytes } }
            }
            fun key(key: Key) {
                scene.keyInput(KeyEvent(key, KeyEventType.KeyDown))
                scene.keyInput(KeyEvent(key, KeyEventType.KeyUp))
                paint()
            }
            fun click(point: Offset, button: PointerButton) {
                scene.pointerInput(PointerEventType.Move, point)
                scene.pointerInput(PointerEventType.Press, point,
                    buttons = PointerButtons(isPrimaryPressed = button == PointerButton.Primary, isSecondaryPressed = button == PointerButton.Secondary), button = button)
                scene.pointerInput(PointerEventType.Release, point, buttons = PointerButtons(), button = button)
                paint()
            }
            try {
                scene.setContent {
                    NuvioTheme(darkTheme = true) {
                        MuiTheme {
                            var selected by remember { mutableStateOf<SportsEvent?>(null) }
                            val initial = remember { FocusRequester() }
                            LaunchedEffect(selected == null) { if (selected == null) muiTakeFocus(initial, firstDelayMs = 1) }
                            Box(Modifier.fillMaxSize().muiInput().muiScreenBackground().muiPageFrame()) {
                            Column(Modifier.fillMaxSize()) {
                                Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                                    MuiMySpotlight(fixtures[5], SportsFollows(), emptyMap(), true, true, Modifier.weight(1f))
                                    SpotlightTable(fixtures[5], table, SportsFollows(), Modifier.width(360.dp).height(SPOTLIGHT_H))
                                }
                                GameRow("City Cup", fixtures, 5, emptyMap(), SportsCardDates(now, TimeZone.getDefault(), Locale.US),
                                    true, true, remember { LeagueBadgeWindow<coil3.Image>() },
                                    onGame = { log += "open:${it.id}" }, onMenu = { selected = it; log += "menu:${it.id}" }, initialFocus = initial)
                            }
                            selected?.let { event -> SportsDrawer(event.title, { selected = null; log += "escape" }, wide = false) {
                                MuiText(event.title, size = 18)
                            } }
                            }
                        }
                    }
                }
                val before = paint()
                val point = Offset(120f, 265f)
                scene.pointerInput(PointerEventType.Move, point)
                val hover = paint()
                assertFalse(before.contentEquals(hover), "Hover must visibly highlight the match card")
                val dir = System.getProperty("SPORTS_RENDER_DIR") ?: System.getenv("SPORTS_RENDER_DIR")
                if (!dir.isNullOrBlank()) File(dir, "modern-sports-${width}x$height.png").apply { parentFile.mkdirs(); writeBytes(hover) }
                click(point, PointerButton.Primary)
                click(point, PointerButton.Secondary)
                key(Key.Escape)
                assertEquals(listOf("open:fixture-5", "menu:fixture-5", "escape"), log.takeLast(3))
                key(Key.DirectionRight)
                key(Key.Enter)
                assertEquals("open:fixture-6", log.last())
            } finally { scene.close() }
        }
    }

    @Test
    fun renderModernSportsSurfaces() {
        val dir = System.getProperty("SPORTS_RENDER_DIR") ?: System.getenv("SPORTS_RENDER_DIR") ?: return
        val ref = com.nuvio.app.features.livetv.model.LiveTvClock.nowMs()
        val day = SportsRepository.dayStart(0)
        val leagues = listOf(
            League("football/nfl", Sport.AMERICAN_FOOTBALL, "Continental Gridiron", "CGL"),
            League("football/college-football", Sport.AMERICAN_FOOTBALL, "College Gridiron", "CG"),
            League("basketball/nba", Sport.BASKETBALL, "City Basketball", "CBL"),
            League("basketball/wnba", Sport.BASKETBALL, "Valley Basketball", "VBL"),
            League("hockey/nhl", Sport.HOCKEY, "Northern Ice League", "NIL"),
            League("mma/ufc", Sport.FIGHTING, "UFC", "UFC"),
        )
        val names = listOf("Rooks", "Gales", "Atlas", "Moons", "Comets", "Fir", "Hawks", "Quarry")
        val colors = listOf(0xFF173C9C, 0xFFB62A46, 0xFF008478, 0xFF664EB1, 0xFF9B5C08, 0xFF244E8C, 0xFF9B293B, 0xFF006C77)
        val teams = leagues.flatMapIndexed { j, league -> names.mapIndexed { i, name ->
            TeamInfo(league.id, "club-$j-$i", name, "Harbour $name", name.take(3).uppercase(), null, colors[(i + j) % colors.size], null, null)
        } }
        val games = leagues.flatMapIndexed { j, league ->
            val roster = teams.filter { it.leagueId == league.id }
            (0..11).map { i ->
                val state = when (i) { 0, 1 -> GameState.POST; 2, 3 -> GameState.LIVE; else -> GameState.PRE }
                val start = when (i) { 0 -> day - 86_400_000; 1 -> day - 3_600_000; in 2..7 -> day + (8 + i) * 3_600_000; else -> day + 86_400_000 + i * 3_600_000 }
                val one = roster[if (j < 5) 0 else i % roster.size]
                val two = roster[1 + i % (roster.size - 1)]
                val noSides = j == leagues.lastIndex
                SportsEvent("fixture-$j-$i", league.id, start, true, state, if (noSides) "Fight Night ${i + 1}" else "${one.name} vs ${two.name}", null,
                    if (state == GameState.LIVE) "3rd · 7:14" else if (state == GameState.POST) "Final" else null,
                    if (noSides) null else Side(one, if (state != GameState.PRE) "${19 + i}" else null, null, false, false),
                    if (noSides) null else Side(two, if (state != GameState.PRE) "${23 + i}" else null, null, state == GameState.POST, true), broadcasts = emptyList())
            }
        }
        val channels = (1..6).map { i -> com.nuvio.app.features.livetv.model.LiveChannel("demo-$i", "fixture", "Test playlist", "Metro Sports $i", null, null, null, "demo", "Sports", i, "https://fixture.invalid/$i") }
        val matches = games.associate { event -> event.id to channels.take(3).mapIndexed { i, channel -> ChannelMatch(channel, 90 - i, MatchReason.ChannelName, null, null, false) } }
        val net = channels.mapIndexed { i, channel -> NetworkTile(LeagueNetwork("net-$i", "FOOTBALL", channel.name, "MS${i + 1}", colors[i], emptyList()), channel, emptyList(), false) }
        val follows = SportsFollows(teams = leagues.take(5).map { league -> teams.first { it.leagueId == league.id } }.map { FollowedTeam(it.leagueId, it.id, it.name, it.abbr, it.color, null) },
            pins = leagues.take(3).map { it.id })
        val standings = leagues.associate { league -> league.id to Standings(league.id, "2026", StandingsKind.TABLE,
            listOf(StandingsColumn("p", "P"), StandingsColumn("w", "W"), StandingsColumn("d", "D"), StandingsColumn("l", "L"), StandingsColumn("pts", "PTS")),
            listOf(StandingsGroup(league.name, null, teams.filter { it.leagueId == league.id }.mapIndexed { index, team ->
                StandingsRow(team.id, team.name, team.name, team.abbr, null, index + 1, mapOf("p" to "18", "w" to "${13 - index}", "d" to "3", "l" to "${2 + index}", "pts" to (42 - index * 3).toString()), athlete = true)
            })), "Fixture", ref) }
        val output = File(dir).apply { mkdirs() }
        val scenes = listOf("my-sports", "all-events", "league", "tables", "networks", "follow", "edit-league-list", "ufc", "hidden-scores")
        val routes = com.nuvio.app.features.livetv.ui.sports.SportsActions({ _, _ -> }, { _, _ -> }, {}, {})
        val crest: @Composable (TeamInfo, androidx.compose.ui.unit.Dp) -> Unit = { team, size ->
            Box(Modifier.width(size).height(size), contentAlignment = androidx.compose.ui.Alignment.Center) {
                androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
                    val w = this.size.width; val h = this.size.height
                    val shield = androidx.compose.ui.graphics.Path().apply {
                        moveTo(w * .1f, h * .12f); lineTo(w * .9f, h * .12f); lineTo(w * .83f, h * .67f)
                        lineTo(w * .5f, h * .95f); lineTo(w * .17f, h * .67f); close()
                    }
                    drawPath(shield, androidx.compose.ui.graphics.Color.White)
                    drawCircle(androidx.compose.ui.graphics.Color(team.color ?: 0xFF39723A), w * .31f, center = Offset(w / 2, h * .46f))
                }
                MuiText(team.abbr.take(2), size = (size.value / 3.6f).toInt(), strong = true)
            }
        }
        for ((width, height) in listOf(1440 to 900, 1000 to 650, 1920 to 1080)) for (name in scenes) {
            MuiInput.keyboard = name != "my-sports"
            val scene = oneThreadScene(width, height, Density(if (width == 1920) 1.5f else 1f))
            try {
                val data = SportsHubFixture(if (name == "all-events") "all" else name, day + 14 * 3_600_000, games, follows,
                    SportsSettings(videoWindow = false, hideScores = name == "hidden-scores"), matches, leagues, teams, net, standings)
                scene.setContent {
                    NuvioTheme(darkTheme = true, appTheme = com.nuvio.app.core.ui.AppTheme.VIOLET) {
                        CompositionLocalProvider(LocalSportsArtwork provides false, LocalSportsHubFixture provides data, LocalSportsCrest provides crest) {
                            if (name == "league") MuiSportsLeague(leagues.first().id, {}, routes, Modifier.fillMaxSize())
                            else Box(Modifier.fillMaxSize().padding(start = if (width == 1920) 72.dp else 0.dp)) { MuiSportsScreen({}, routes) }
                        }
                    }
                }
                var frame = 0L
                repeat(32) { frame += 30_000_000; scene.draw(frame).close(); Thread.sleep(5) }
                if (name == "my-sports" && width != 1920) {
                    scene.pointerInput(PointerEventType.Move, Offset(width * .12f, if (width == 1440) 392f else 307f))
                    repeat(8) { frame += 30_000_000; scene.draw(frame).close(); Thread.sleep(4) }
                }
                scene.draw(frame).use { image ->
                    assertNotNull(image.encodeToData(EncodedImageFormat.PNG)).use { encoded ->
                        File(output, "modern-$name-${width}x$height.png").writeBytes(encoded.bytes)
                    }
                }
            } finally { scene.close() }
        }
    }

    /** In the app's own tab host: what a page inherits from there decides whether its lists let the highlight through. */
    @Test
    fun arrowKeysStepThroughTheItemsOfScrollingRows() {
        val leagues = listOf(
            League("fixture/gridiron", Sport.AMERICAN_FOOTBALL, "Fixture Gridiron", "FG"),
            League("fixture/court", Sport.BASKETBALL, "Fixture Court", "FC"),
            League("fixture/ice", Sport.HOCKEY, "Fixture Ice", "FI"),
        )
        val ref = com.nuvio.app.features.livetv.model.LiveTvClock.nowMs()
        val games = (0..5).map { fixture(it).copy(leagueId = leagues.first().id, startMs = ref + 60_000L * it) }
        val data = SportsHubFixture("all", ref, games, SportsFollows(), SportsSettings(videoWindow = false),
            emptyMap(), leagues, emptyList(), emptyList(), emptyMap())
        val routes = com.nuvio.app.features.livetv.ui.sports.SportsActions({ _, _ -> }, { _, _ -> }, {}, {})
        var sportNames = emptyList<String>()
        MuiInput.keyboard = true
        val scene = oneThreadScene(1440, 900, Density(1f))
        var frame = 0L
        fun paint() = repeat(10) { frame += 40_000_000; scene.draw(frame).close(); Thread.sleep(4) }
        /** Null when nothing that can be seen has the focus. */
        fun focused() = scene.semanticsOwners.flatMap { it.getAllSemanticsNodes(mergingEnabled = true) }
            .firstOrNull { it.config.getOrNull(SemanticsProperties.Focused) == true }
        fun name() = focused()?.config?.let { c ->
            (c.getOrNull(SemanticsProperties.ContentDescription).orEmpty() + c.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }).joinToString(" ")
        }
        fun press(key: Key) {
            scene.keyInput(KeyEvent(key, KeyEventType.KeyDown))
            scene.keyInput(KeyEvent(key, KeyEventType.KeyUp))
            paint()
        }
        try {
            scene.setContent {
                sportNames = leagues.map { stringResource(it.sport.labelRes) }
                NuvioTheme(darkTheme = true) {
                    CompositionLocalProvider(LocalSportsArtwork provides false, LocalSportsHubFixture provides data) {
                        RootTabHost(AppScreenTab.Sports) { MuiSportsScreen({}, routes) }
                    }
                }
            }
            repeat(4) { paint() }
            assertNotNull(focused(), "The page opens with the highlight on All Events")
            press(Key.DirectionRight)
            val seen = sportNames.map { press(Key.DirectionRight); name() }
            sportNames.zip(seen).forEach { (sport, at) -> assertTrue(at.orEmpty().contains(sport), "Right should reach $sport, was on $at") }
            val back = sportNames.dropLast(1).reversed().map { press(Key.DirectionLeft); name() }
            sportNames.dropLast(1).reversed().zip(back).forEach { (sport, at) -> assertTrue(at.orEmpty().contains(sport), "Left should reach $sport, was on $at") }

            val bar = assertNotNull(focused()).boundsInRoot
            press(Key.DirectionDown)
            val day = assertNotNull(focused(), "Down should reach the day pills").boundsInRoot
            assertTrue(day.top >= bar.bottom && day.height < 80f, "Expected a day pill, got $day")
            press(Key.DirectionRight)
            val nextDay = assertNotNull(focused(), "Right should reach the next day").boundsInRoot
            assertEquals(day.top, nextDay.top, 6f)
            assertTrue(nextDay.left > day.left)
            press(Key.DirectionLeft)
            press(Key.DirectionDown)
            val card = assertNotNull(focused(), "Down should reach the games").boundsInRoot
            assertTrue(card.top >= day.bottom && card.height > 80f, "Expected a game card, got $card")
            press(if (card.left < 300f) Key.DirectionRight else Key.DirectionLeft)
            val nextCard = assertNotNull(focused(), "The next game").boundsInRoot
            assertEquals(card.top, nextCard.top, 6f)
            assertTrue(nextCard.left != card.left)
        } finally { scene.close() }
    }

    @Test
    fun dayGroupsFollowTheTvOrderAndLeaveOutOldUnstartedGames() {
        val hour = 3_600_000L
        fun game(id: String, state: GameState, start: Long, timed: Boolean = true) =
            fixture(0, state).copy(id = id, startMs = start, hasTime = timed)
        val sections = SportsDaySections(
            weekLong = listOf(game("open", GameState.LIVE, now - 48 * hour, timed = false)),
            live = listOf(game("live", GameState.LIVE, now - hour)),
            upcoming = listOf(
                game("date-only", GameState.PRE, now - 5 * hour, timed = false), game("stale", GameState.PRE, now - 4 * hour),
                game("later", GameState.PRE, now + 2 * hour), game("late", GameState.PRE, now - 2 * hour),
            ),
            finished = listOf(game("done", GameState.POST, now - 6 * hour)),
        )
        val groups = sportsDayGroups(sections, now)
        assertEquals(listOf(SportsDayGroup.LIVE, SportsDayGroup.WEEK, SportsDayGroup.UPCOMING, SportsDayGroup.FINISHED), groups.map { it.first })
        assertEquals(listOf("date-only", "late", "later"), groups[2].second.map { it.id })
        assertEquals(listOf(SportsDayGroup.FINISHED), sportsDayGroups(SportsDaySections(finished = sections.finished), now).map { it.first })
        assertEquals(emptyList(), sportsDayGroups(SportsDaySections(upcoming = listOf(game("stale", GameState.PRE, now - 4 * hour))), now))
    }

    @Test
    fun rowAtItsStartShowsGamesThatArriveInFront() {
        var games by mutableStateOf((5..14).map { fixture(it) })
        val scene = oneThreadScene(720, 260, Density(1f))
        var frame = 0L
        fun paint() = repeat(6) { frame += 40_000_000; scene.draw(frame).close() }
        fun left(round: Int) = scene.semanticsOwners.flatMap { it.getAllSemanticsNodes(mergingEnabled = false) }
            .firstOrNull { node -> node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "City Cup · Round $round" } == true }?.boundsInRoot?.left
        try {
            scene.setContent {
                NuvioTheme(darkTheme = true) {
                    CompositionLocalProvider(LocalSportsArtwork provides false) {
                        MuiTheme {
                            GameRow("Fixture League", games, 0, emptyMap(), SportsCardDates(now, TimeZone.getDefault(), Locale.US),
                                true, true, remember { LeagueBadgeWindow<coil3.Image>() }, {}, {})
                        }
                    }
                }
            }
            paint()
            val start = assertNotNull(left(6))
            games = (0..14).map { fixture(it) }
            paint()
            assertEquals(start, left(1), "An untouched row stays at its first game")
            // Once it has been scrolled, new games in front must not move it.
            repeat(4) { scene.pointerInput(PointerEventType.Scroll, Offset(300f, 120f), scrollDelta = Offset(3f, 0f)); paint() }
            val seen = (1..15).first { (left(it) ?: -1f) >= 0f }
            assertTrue(seen > 1, "The wheel scrolls the row")
            val place = left(seen)
            games = (-3..14).map { fixture(it) }
            paint()
            assertEquals(place, left(seen))
        } finally { scene.close() }
    }

    @Test
    fun compactTableShowsFiveConsecutivePlacesAroundTheHigherRank() {
        val table = (1..30).toList()
        val rows = spotlightWindow(table, listOf(8, 27))
        assertEquals((8..12).toList(), rows)
        assertEquals((26..30).toList(), spotlightWindow(table, listOf(29)))
    }

    @Test
    fun hidingScoresRemovesTheFinalBadgeAndLeavesTeamAbbreviations() {
        val home = TeamInfo("fixture/indoor", "h", "Rooks", "Rooks", "ROK", null, null, null, null)
        val away = TeamInfo("fixture/indoor", "a", "Gales", "Gales", "GAL", null, null, null, null)
        val result = fixture(0, GameState.POST).copy(away = Side(away, "37", null, true, false), home = Side(home, "19", null, false, true))
        val scene = oneThreadScene(720, 260, Density(1f))
        var hide by mutableStateOf(false)
        try {
            scene.setContent {
                NuvioTheme(darkTheme = true) {
                    CompositionLocalProvider(LocalSportsArtwork provides false) {
                        MuiTheme {
                            GameRow("Fixture League", listOf(result), 0, emptyMap(), SportsCardDates(now, TimeZone.getDefault(), Locale.US),
                                true, hide, remember { LeagueBadgeWindow<coil3.Image>() }, {}, {}, last = result)
                        }
                    }
                }
            }
            fun text() = scene.semanticsOwners.flatMap { it.getAllSemanticsNodes(mergingEnabled = false) }
                .flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty() }.map { it.text }
            scene.draw(50_000_000).close()
            assertTrue(text().any { it == "37 – 19" })
            assertTrue(text().any { it == "GAL 37 – 19 ROK" })
            hide = true
            scene.draw(100_000_000).close()
            assertFalse(text().any { it == "37 – 19" || it == "GAL 37 – 19 ROK" })
            assertTrue(text().any { it == "GAL – ROK" })
        } finally { scene.close() }
    }

    @Test
    fun hiddenScoresNeverEnterFinishedBadge() {
        val home = TeamInfo("fixture/indoor", "h", "Rooks", "Rooks", "ROK", null, null, null, null)
        val away = TeamInfo("fixture/indoor", "a", "Gales", "Gales", "GAL", null, null, null, null)
        val sides = listOf(Side(away, "3", null, true, false), Side(home, "2", null, false, true))
        assertEquals("3 – 2", finishedCardScore(GameState.POST, sides, false))
        assertNull(finishedCardScore(GameState.POST, sides, true))
    }
}
