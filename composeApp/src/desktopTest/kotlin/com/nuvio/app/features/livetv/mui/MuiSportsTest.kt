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
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.unit.Density
import com.nuvio.app.core.ui.NuvioTheme
import com.nuvio.app.features.livetv.sports.*
import java.io.File
import java.util.Locale
import java.util.TimeZone
import kotlin.test.*
import org.jetbrains.skia.EncodedImageFormat

@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class MuiSportsTest {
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
            val scene = ImageComposeScene(width, height, Density(1f))
            var frame = 0L
            fun paint(): ByteArray {
                repeat(14) { frame += 40_000_000; scene.render(frame).close(); Thread.sleep(4) }
                return scene.render(frame).use { image -> assertNotNull(image.encodeToData(EncodedImageFormat.PNG)).use { it.bytes } }
            }
            fun key(key: Key) {
                scene.sendKeyEvent(KeyEvent(key, KeyEventType.KeyDown))
                scene.sendKeyEvent(KeyEvent(key, KeyEventType.KeyUp))
                paint()
            }
            fun click(point: Offset, button: PointerButton) {
                scene.sendPointerEvent(PointerEventType.Move, point)
                scene.sendPointerEvent(PointerEventType.Press, point,
                    buttons = PointerButtons(isPrimaryPressed = button == PointerButton.Primary, isSecondaryPressed = button == PointerButton.Secondary), button = button)
                scene.sendPointerEvent(PointerEventType.Release, point, buttons = PointerButtons(), button = button)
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
                scene.sendPointerEvent(PointerEventType.Move, point)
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
        val league = League("fixture/cup", Sport.FOOTBALL, "City Cup", "CUP")
        val rivals = League("fixture/league", Sport.FOOTBALL, "Valley League", "VLY")
        val teams = (1..9).map { i -> TeamInfo(league.id, "t$i", "City Club $i", "City Club $i", "C$i", null, null, null, null) }
        val games = (0..8).map { i -> fixture(i, if (i == 2) GameState.LIVE else GameState.PRE) }
        val net = (1..5).map { i -> NetworkTile(LeagueNetwork("net-$i", "FOOTBALL", "City Sports $i", "CS$i", 0xFF465887, emptyList()), null, emptyList(), false) }
        val standings = Standings(league.id, "2026", StandingsKind.TABLE, listOf(StandingsColumn("pts", "PTS")),
            listOf(StandingsGroup(league.name, null, teams.mapIndexed { index, team ->
                StandingsRow(team.id, team.name, team.name, team.abbr, null, index + 1, mapOf("pts" to (25 - index).toString()), athlete = true)
            })), "Fixture", now)
        val output = File(dir).apply { mkdirs() }
        val scenes = listOf("all-events", "league", "tables", "networks", "follow", "edit-league-list", "ufc", "hidden-scores")
        for ((width, height) in listOf(1440 to 900, 1000 to 650)) for (name in scenes) {
            val scene = ImageComposeScene(width, height, Density(1f))
            try {
                scene.setContent {
                    NuvioTheme(darkTheme = true) {
                        CompositionLocalProvider(LocalSportsArtwork provides false) {
                            MuiTheme { MuiScale {
                                Column(Modifier.fillMaxSize().muiInput().muiScreenBackground().muiPageFrame(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    val badges = remember { LeagueBadgeWindow<coil3.Image>() }
                                    val dates = SportsCardDates(now, TimeZone.getDefault(), Locale.US)
                                    val fixture = FollowFixture(listOf(league, rivals), teams)
                                    when (name) {
                                        "follow" -> MuiFollowPage(MuiFollowTab.TEAMS, fixture) {}
                                        "edit-league-list" -> MuiFollowPage(MuiFollowTab.LEAGUES, fixture) {}
                                        "tables" -> com.nuvio.app.features.livetv.ui.sports.TableView(standings, StandingsView.LEAGUE, null, emptySet()) {}
                                        "networks" -> MuiLeagueNetworks(SportsSettings(videoWindow = false), now, true, {}, {}, {}, fixtureTiles = net)
                                        "all-events" -> {
                                            DayPills(0) {}
                                            Row(horizontalArrangement = Arrangement.spacedBy(15.dp)) {
                                                Column(Modifier.weight(1f)) { GameRow(league.name, games, 0, emptyMap(), dates, true, false, badges, {}, {}) }
                                                MuiSportsSidePanel(games[2], now, true, true, SportsFollows(), emptyList(), Modifier.width(350.dp)) {}
                                            }
                                        }
                                        "league" -> {
                                            MuiText(league.name, size = 28, strong = true)
                                            GameRow(league.name, games, 2, emptyMap(), dates, true, false, badges, {}, {})
                                        }
                                        "ufc" -> {
                                            DayPills(0) {}
                                            GameRow("UFC", games.mapIndexed { index, game -> game.copy(title = "Fight Night ${index + 1}") },
                                                0, emptyMap(), dates, true, true, badges, {}, {})
                                        }
                                        else -> {
                                            val finished = games[0].copy(state = GameState.POST, away = Side(teams[0], "12", null, true, false),
                                                home = Side(teams[1], "9", null, false, true))
                                            GameRow(league.name, listOf(finished) + games.drop(1), 0, emptyMap(), dates, true, true, badges, {}, {}, last = finished)
                                        }
                                    }
                                }
                            } }
                        }
                    }
                }
                var frame = 0L
                repeat(14) { frame += 30_000_000; scene.render(frame).close(); Thread.sleep(4) }
                scene.render(frame).use { image ->
                    assertNotNull(image.encodeToData(EncodedImageFormat.PNG)).use { encoded ->
                        File(output, "modern-$name-${width}x$height.png").writeBytes(encoded.bytes)
                    }
                }
            } finally { scene.close() }
        }
    }

    @Test
    fun compactTableKeepsBothOpponentsWhenTheyAreFarApart() {
        val table = (1..30).toList()
        val rows = spotlightWindow(table, listOf(8, 27))
        assertEquals(5, rows.size)
        assertTrue(9 in rows && 28 in rows)
        assertEquals(rows.sorted(), rows)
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
