package com.nuvio.app.features.livetv.ui.sports

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.*
import com.nuvio.app.core.ui.*
import com.nuvio.app.features.livetv.model.LiveChannel
import com.nuvio.app.features.livetv.sports.*
import org.jetbrains.skia.EncodedImageFormat
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Exercise the real page slots without starting the repository, player or a window. */
@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class SportsDesktopGameRenderTest {
    private data class Viewport(val width: Int, val height: Int, val scale: Float = 1f) {
        val fileSuffix = "$width-$height" + if (scale == 2f) "-2x" else ""
    }

    private val LOCALIZED_SUBTITLE = "Vierzehnter Spieltag der regulären Saison · Sonderübertragung aus dem Levi’s Stadium in Santa Clara · Ausschließlich im regionalen Fernsehprogramm verfügbar"

    private val viewports = listOf(Viewport(1600, 1000), Viewport(800, 1000), Viewport(1440, 900, 2f),
        Viewport(1280, 720), Viewport(2560, 1080))

    @Test
    fun gameDetails() {
        for (viewport in viewports) for (mode in listOf("final", "live", "playing", "pregame")) {
            checkRender(viewport, mode)
        }
        checkRender(Viewport(1440, 900, 2f), "playing", localized = true)
    }

    private fun checkRender(viewport: Viewport, mode: String, localized: Boolean = false) {
        val name = "$mode-${viewport.fileSuffix}" + if (localized) "-localized" else ""
        val live = mode in setOf("live", "playing")
        val folder = Files.createDirectories(Path.of(System.getProperty("SPORTS_DETAILS_RENDER_DIR") ?: "build/renders-details"))
        render(viewport, {
            if (mode == "pregame") PreGameFixture() else Fixture(live, mode == "playing", localized)
        }) {
            frame().use { frame ->
                assertNotNull(frame.encodeToData(EncodedImageFormat.PNG)).use { Files.write(folder.resolve("$name.png"), it.bytes) }
            }
            val nodes = nodes()
            fun text(label: String) = assertNotNull(nodes.text(label), "$name: $label")
            fun tag(label: String) = assertNotNull(nodes.tag(label), "$name: $label")
            val main = tag("desktop-game-content").boundsInRoot
            val actions = tag("desktop-game-actions").boundsInRoot
            val tabs = tag("desktop-game-tabs").boundsInRoot
            assertTrue(main.height >= viewport.height * .45f, "$name: content height ${main.height} / ${viewport.height}")
            assertTrue(tabs.bottom <= main.top && actions.bottom <= tabs.top, "$name: header overlaps content")
            val rail = nodes.tag("desktop-game-watch-rail")?.boundsInRoot
            if (viewport.width / viewport.scale >= 922) {
                assertNotNull(rail, name)
                assertTrue(rail.width >= GAME_WATCH_MIN_WIDTH.value * viewport.scale, "$name: thin watch rail: $rail")
                assertTrue(main.width >= 520 * viewport.scale && rail.left >= main.right, "$name: squeezed or overlapping main: $main, $rail")
            } else assertNull(rail, "$name: watch belongs below details")
            for (node in listOfNotNull(nodes.text("‹  Sports"), nodes.text("Overview"), nodes.text("Stats"),
                nodes.text("Preview fixture"), nodes.text("Quarters"), nodes.text("On TV: CBS, Paramount+"),
                nodes.tag("desktop-game-actions"), nodes.tag("desktop-game-tabs"), nodes.tag("desktop-game-content"),
                nodes.tag("desktop-game-watch-rail"))) {
                val bounds = node.boundsInRoot
                assertTrue(bounds.left >= 0 && bounds.right <= viewport.width && bounds.width == node.size.width.toFloat(),
                    "$name: horizontally clipped ${node.config}: $bounds compared with ${node.size}")
            }
            if (mode == "playing") assertTrue(text("Preview fixture").boundsInRoot.right < text("27").boundsInRoot.left, name)
            if (mode == "pregame") {
                val day = text("On TV: CBS, Paramount+").boundsInRoot
                val form = text("FORM").boundsInRoot
                val table = nodes.text("AFC SOUTH / NORTH")?.boundsInRoot
                assertTrue(form.top >= day.bottom, name)
                if (main.width / viewport.scale >= 640) {
                    assertNotNull(table, name)
                    assertTrue(table.left > form.right && kotlin.math.abs(table.top - form.top) < 1f, name)
                } else if (table != null) assertTrue(table.top >= form.bottom, name)
            }
            if (localized) {
                val label = assertNotNull(nodes.firstOrNull { it.labels().any { it.contains(LOCALIZED_SUBTITLE) } }, name)
                val layouts = mutableListOf<TextLayoutResult>()
                assertTrue(label.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(layouts) == true)
                assertEquals(1, layouts.single().lineCount)
                assertTrue(layouts.single().isLineEllipsized(0), "Long subtitle must ellipsize without moving the full-screen control")
                assertTrue(label.boundsInRoot.right <= viewport.width - (16 + 28) * viewport.scale, name)
            }
        }
    }

    @Test
    fun keyboardOverflowAndFocusOnReturn() {
        var mounted by mutableStateOf(true)
        val tabs = listOf(GameTab("Overview") {}, GameTab("Statistics and analysis") {}, GameTab("Broadcast and venue information") {})
        var selected by mutableStateOf(tabs.first())
        render(Viewport(320, 450), {
            val holder = rememberSaveableStateHolder()
            if (mounted) holder.SaveableStateProvider("game") {
                GamePageFocus(active = true) {
                    Column {
                        GameActions { repeat(5) { SportsAction("Action number $it", false) {} } }
                        GameTabs(tabs, selected) { title -> selected = tabs.single { it.title == title } }
                        SportsAction("Watch row", false) {}
                    }
                }
            }
        }) {
            fun key(key: Key, shift: Boolean = false) {
                sendKeyEvent(KeyEvent(key, KeyEventType.KeyDown, isShiftPressed = shift))
                sendKeyEvent(KeyEvent(key, KeyEventType.KeyUp, isShiftPressed = shift))
                frame().close()
            }
            fun focused(label: String): Boolean = nodes().any { node ->
                node.config.getOrNull(SemanticsProperties.Focused) == true && node.children.any { label in it.labels() }
            }
            frame().close()
            val actions = assertNotNull(nodes().tag("desktop-game-actions")).boundsInRoot
            sendPointerEvent(PointerEventType.Move, actions.center, type = PointerType.Mouse)
            frame().close()
            assertTrue(nodes().any { it.config.getOrNull(SemanticsActions.OnClick)?.label == "Scroll forward" })
            sendPointerEvent(PointerEventType.Move, Offset(2f, 320f), type = PointerType.Mouse)
            repeat(5) { key(Key.Tab); assertTrue(focused("Action number $it"), "Tab should reach action $it") }
            key(Key.Tab)
            assertTrue(focused("Overview"))
            key(Key.DirectionRight)
            assertEquals(tabs[1], selected)
            key(Key.DirectionRight)
            assertEquals(tabs[2], selected)
            assertTrue(focused(tabs[2].title))
            key(Key.Tab)
            assertTrue(focused("Watch row"))
            key(Key.Tab, shift = true)
            assertTrue(focused(tabs[2].title))
            mounted = false
            frame().close()
            assertFalse(focused(tabs[2].title))
            mounted = true
            repeat(3) { frame().close() }
            assertTrue(focused(tabs[2].title), "Returning to the entry restores its focused tab")
        }
    }

    private fun render(viewport: Viewport, content: @Composable () -> Unit, check: ImageComposeScene.() -> Unit) {
        val info = object : WindowInfo {
            override val isWindowFocused = true
            override val containerSize = IntSize(viewport.width, viewport.height)
            override val containerDpSize = DpSize((viewport.width / viewport.scale).dp, (viewport.height / viewport.scale).dp)
        }
        val scene = ImageComposeScene(viewport.width, viewport.height, Density(viewport.scale)) {
            CompositionLocalProvider(LocalWindowInfo provides info, LocalScreenActive provides false) {
                NuvioTheme(darkTheme = true) {
                    Column(Modifier.fillMaxSize().background(MaterialTheme.nuvio.colors.background)) { content() }
                }
            }
        }
        try { scene.check() } finally { scene.close() }
    }

    private fun ImageComposeScene.frame(): org.jetbrains.skia.Image {
        repeat(12) { render(System.nanoTime()).close() }
        return render(System.nanoTime())
    }

    private fun ImageComposeScene.nodes() = semanticsOwners.flatMap { it.getAllSemanticsNodes(mergingEnabled = false) }
    private fun SemanticsNode.labels() = config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }
    private fun List<SemanticsNode>.text(label: String) = firstOrNull { label in it.labels() }
    private fun List<SemanticsNode>.tag(label: String) = firstOrNull { it.config.getOrNull(SemanticsProperties.TestTag) == label }

    @Composable
    private fun PreGameFixture() {
        val now = 1765756800000L
        val nfl = "football/nfl"
        fun team(name: String, abbr: String, color: Long, record: String) = TeamInfo(nfl, abbr, name, name, abbr, null, color, null, null, record)
        val away = team("Steelers", "PIT", 0xFF101820, "8-4")
        val home = team("Jaguars", "JAX", 0xFF006778, "8-4")
        val game = SportsEvent("pre", nfl, now + 9 * 3600000L, true, GameState.PRE,
            "Steelers at Jaguars", "Week 14 · EverBank Stadium", "5:15 PM",
            Side(away, null, away.record, false, home = false), Side(home, null, home.record, false, home = true),
            listOf("CBS", "Paramount+"))
        val extras = GameExtras(
            form = listOf(FormRow("PIT", "Steelers", listOf("W", "W", "L", "L", "W")), FormRow("JAX", "Jaguars", listOf("L", "W", "L", "W", "W"))),
            meetings = listOf(Meeting(now - 400L * 86400000L, "Steelers 20–10 Jaguars"), Meeting(now - 1200L * 86400000L, "Jaguars 17–24 Steelers")),
            tableTitle = "AFC South / North", tableHead = listOf("W", "L", "PCT"),
            table = listOf(TableRow("1", "Jaguars", "8", "4", ".667", true), TableRow("2", "Texans", "7", "5", ".583", false),
                TableRow("1", "Ravens", "9", "3", ".750", false, group = "AFC North"), TableRow("2", "Steelers", "8", "4", ".667", true)),
            venue = "EverBank Stadium", city = "Jacksonville", tempF = 68, conditions = "Clear", referee = "Shawn Hochuli",
            homeWin = 67.0, awayWin = 33.0)
        val tabs = gameExtrasTabs(game, extras, game.sides, false)
        val overview = GameTab("Overview") { DesktopPreGameOverview(game, false, tabs) }
        GamePage(game, game.sides, now, false, false, {}, rememberLazyListState(), listOf(overview) + tabs, overview, {},
            strip = null,
            scoreboard = { ScoreboardStrip(game, game.sides, SportsFollows(), null, extras, emptyList(), now, false, false) {} },
            actions = {
                GameActions {
                    SportsAction("Preview on this page", false) {}
                    SportsAction("Remind me", false) {}
                    SportsAction("Fix channel", false) {}
                    SportsAction("Table", false) {}
                }
            }, videoSlot = null, windowInUse = false, watchOn = {
                item { YourChannels({}) { SportsAction("Sort sources", false) {} } }
            }, tabContent = { item { overview.content() } })
    }

    @Composable
    private fun Fixture(live: Boolean, playing: Boolean, localized: Boolean) {
        val now = 1765756800000L
        val nfl = "football/nfl"
        fun team(name: String, abbr: String, color: Long) = TeamInfo(nfl, abbr, name, name, abbr, null, color, null, null, "7-6")
        val away = team("Rams", "LAR", 0xFF0066CA)
        val home = team("49ers", "SF", 0xFFD32137)
        val game = SportsEvent("game", nfl, now - 7200000L, true, if (live) GameState.LIVE else GameState.POST,
            "Rams at 49ers", if (localized) LOCALIZED_SUBTITLE else "Week 14 · Levi's Stadium", if (live) "3rd · 4:12" else "Final",
            Side(away, "12", away.record, false, home = false, periods = listOf("3", "6", "3", "0").take(if (live) 3 else 4)), Side(home, "27", home.record, !live, home = true, onOffense = live, periods = listOf("7", "10", "10", "0").take(if (live) 3 else 4)),
            listOf("FOX"), situation = if (live) "SF ball · 2nd & 7" else null, progress = .66f)
        val games = listOf(game) + listOf("BUF" to "KC", "DET" to "CHI", "PIT" to "BAL", "GB" to "PHI").mapIndexed { i, (a, h) ->
            game.copy(id = "$i", away = game.away?.copy(team = away.copy(name = a, abbr = a), score = "${14+i}"),
                home = game.home?.copy(team = home.copy(name = h, abbr = h), score = "${21+i}"))
        }
        val extras = GameExtras(stats = listOf("Total yards", "Passing yards", "Rushing yards", "First downs", "Passing attempts", "Sacks", "Penalties", "Turnovers").mapIndexed { i, label ->
            val a = listOf(268, 191, 77, 15, 37, 3, 4, 2)[i]
            val h = listOf(392, 254, 138, 22, 31, 1, 7, 1)[i]
            StatLine(label, "$a", "$h", a.toDouble(), h.toDouble())
        }, venue = "Levi's Stadium", homeWin = 82.0, awayWin = 18.0)
        val overview = GameTab("Overview") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                PeriodTable(game.sides, Sport.AMERICAN_FOOTBALL)
                DesktopLine("Latest scoring", 14)
                PlayRow(ScoringPlay("3rd 4:28", "SF", "Field goal, 38 yards", "12", "27"))
                PlayRow(ScoringPlay("3rd 8:02", "LAR", "Field goal, 44 yards", "12", "24"))
                PlayRow(ScoringPlay("3rd 11:17", "SF", "Touchdown, 16-yard pass", "9", "24"))
            }
        }
        val tabs = listOf(overview) + gameExtrasTabs(game, extras, game.sides, false)
        val names = if (live) listOf("FOX Sports", "NFL Network", "FOX Sports West") else listOf(
            "Rams vs. 49ers | Game Highlights", "Every touchdown from Week 14", "San Francisco's best plays", "Rams at 49ers | Condensed game")
        val matches = names.mapIndexed { i, name -> ChannelMatch(
            LiveChannel("fixture-$i", "fixture", "Fixture", name, null, null, null, "sports", "Sports", i, "https://example.invalid/$i"),
            100, com.nuvio.app.features.livetv.sports.MatchReason.Legacy(if (live) "FOX" else "Highlights · ${12-i}:30"), null, "HD", false) }
        GamePage(game, game.sides, now, true, false, {}, rememberLazyListState(), tabs, overview, {},
            strip = { DesktopGamesStrip(games, game.id, true, false) {} },
            scoreboard = { ScoreboardStrip(game, game.sides, SportsFollows(), null, extras, matches, now, true, false) {} },
            actions = {
                GameActions {
                    SportsAction(if (live) "Preview" else "Watch live channel", playing) {}
                    SportsAction("⏮  From start", false) {}
                    if (live) SportsAction("Record", false) {}
                    SportsAction("Fix channel", false) {}
                    SportsAction("Table", false) {}
                }
            }, videoSlot = if (!playing) null else ({ modifier ->
                Box(modifier.background(androidx.compose.ui.graphics.Color(0xFF101923)), contentAlignment = Alignment.Center) {
                    DesktopLine("Preview fixture", 14)
                }
            }), windowInUse = playing, watchOn = {
                if (live) {
                    item { YourChannels({}) { SportsAction("Sort sources", false) {} } }
                    items(matches) { match ->
                        SportsChannelRow(SportsChannelRowInfo(match, 1, false, null),
                            guide = GuideLine(GuideKind.NOW, "Showing it now", game.title), onPlay = {}, onLongPress = {}, ev = game)
                    }
                } else {
                    item { SectionHeading("REPLAYS & HIGHLIGHTS", matches.size.toString()) }
                    item { ReplaysBlock(matches, game.sides) {} }
                }
            }, tabContent = { item { overview.content() } })
    }
}
