package com.nuvio.app.features.livetv.ui.sports

import com.nuvio.app.draw
import com.nuvio.app.UiThreadRule
import com.nuvio.app.oneThreadScene
import com.nuvio.app.pointerInput
import com.nuvio.app.keyInput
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
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerButtons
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
import com.nuvio.app.features.livetv.model.EpgProgram
import com.nuvio.app.features.livetv.mui.*
import com.nuvio.app.features.livetv.sports.*
import com.nuvio.app.features.livetv.sports.probe.SportsProbeResult
import com.nuvio.app.features.livetv.sports.probe.SportsProbeStatus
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
    @get:org.junit.Rule val uiThread = UiThreadRule()

    private data class Viewport(val width: Int, val height: Int, val scale: Float = 1f) {
        val fileSuffix = "$width-$height" + if (scale != 1f) "-${scale}x" else ""
    }

    private val viewports = listOf(Viewport(1440, 900), Viewport(1000, 650), Viewport(900, 600), Viewport(1920, 1080), Viewport(1920, 1080, 1.5f))

    @Test
    fun drawerWidthAndOutsideClick() {
        for (width in listOf(1920, 820)) {
            val log = mutableListOf<String>()
            render(Viewport(width, 1080), { Fixture("live", log = log) }) {
                frame().close()
                val sheet = assertNotNull(nodes().tag("desktop-game-drawer")).boundsInRoot
                assertTrue(kotlin.math.abs(sheet.width - if (width < 900) width.toFloat() else 803f) <= 1f, "$sheet")
                assertTrue(kotlin.math.abs(sheet.right - width) <= 1f)
                if (width >= 900) {
                    click(assertNotNull(nodes().tag("desktop-game-veil")).boundsInRoot.center, PointerButton.Primary)
                } else {
                    assertNull(nodes().tag("desktop-game-veil"))
                    key(Key.Escape)
                }
                assertTrue("back" in log)
            }
        }
    }

    @Test
    fun gameDetails() {
        for (viewport in viewports) for (mode in listOf("final", "live", "playing", "pregame", "hidden")) {
            val name = "$mode-${viewport.fileSuffix}"
            render(viewport, { Fixture(mode) }) {
                frame().use { frame ->
                    val output = System.getenv("SPORTS_RENDER_DIR") ?: System.getProperty("SPORTS_RENDER_DIR")
                        ?: System.getProperty("SPORTS_DETAILS_RENDER_DIR")
                    if (output != null) {
                        val folder = Files.createDirectories(Path.of(output))
                        assertNotNull(frame.encodeToData(EncodedImageFormat.PNG)).use { Files.write(folder.resolve("$name.png"), it.bytes) }
                    }
                }
                val nodes = nodes()
                fun text(label: String) = assertNotNull(nodes.text(label), "$name: $label")
                fun tag(label: String) = assertNotNull(nodes.tag(label), "$name: $label")
                val main = tag("desktop-game-content").boundsInRoot
                val actions = tag("desktop-game-actions").boundsInRoot
                val tabs = tag("desktop-game-tabs").boundsInRoot
                assertTrue(main.height >= viewport.height * .45f, "$name: content height ${main.height}")
                assertTrue(actions.bottom <= tabs.top || actions.right <= tabs.left, "$name: actions overlap tabs")
                assertTrue(main.left >= 0 && main.right <= viewport.width)
                val venue = assertNotNull(nodes.firstOrNull { node -> node.labels().any { it.startsWith("Fixture Grounds") } }, "$name: venue")
                assertTrue(venue.boundsInRoot.right <= viewport.width)
                if (mode == "hidden") {
                    text("Harbour Owls — Summit Bears")
                    assertNull(nodes.text("27 – 14"))
                    assertNull(nodes.text("3rd · 4:12"))
                    assertTrue(nodes.none { node -> node.labels().any { it.contains("Spoiler: 27–14") } })
                } else if (mode != "pregame") {
                    val score = text("27 – 14").boundsInRoot
                    if (mode == "playing") {
                        val preview = text("Preview fixture").boundsInRoot
                        assertTrue(preview.right < score.left || preview.top > score.bottom, "$name: preview overlaps the score")
                    }
                } else {
                    text("FORM")
                    assertNotNull(nodes.text(com.nuvio.app.features.livetv.ui.formatClock(1765756800000L + 9 * 3600000L, false)))
                }
            }
        }
    }

    @Test
    fun fightCardAndSingleEventPrivacy() {
        for (hide in listOf(false, true)) render(Viewport(1000, 650), { EventFixture(hide) }) {
            frame().close()
            click(assertNotNull(nodes().text("Fight card")).boundsInRoot.center, PointerButton.Primary)
            if (hide) {
                assertNull(nodes().text("Fixture Fox def. Fixture Swift"))
                assertNull(nodes().text("Round 3"))
                assertNull(nodes().text("Fixture Fox def. Fixture Swift 3–0"))
            } else {
                assertNotNull(nodes().text("Fixture Fox def. Fixture Swift"))
                assertNotNull(nodes().text("Round 3"))
            }
        }
    }

    @Test
    fun tabsRenderAndSwitchWithMouseAndKeyboard() {
        val expected = linkedMapOf("Channels" to "Fixture Sports", "Overview" to "Fixture Grounds",
            "Head to Head" to "Last meeting: Fixture 4–1", "Table" to "FIXTURE DIVISION", "Match Info" to "Fixture Official",
            "Top Players" to "Fixture Captain", "Win Chance" to "WIN PROBABILITY", "Events" to "Late goal · Harbour Owls",
            "Stats" to "Shots", "Line-ups" to "Fixture Keeper", "Replays & highlights" to "Spoiler Video: 4–1")
        for (size in listOf(Viewport(1440, 900), Viewport(1000, 650))) {
            render(size, { Fixture("soccer") }) {
                frame().close()
                for ((label, marker) in expected) {
                    if (size.width == 1000 && label !in listOf("Channels", "Overview")) continue
                    selectTab(label)
                    frame().close()
                    assertNotNull(nodes().text(marker), "$label ($marker)")
                    writeTab("tab-${label.lowercase().replace(Regex("[^a-z]+"), "-")}-${size.fileSuffix}")
                }
            }
            render(size, { Fixture("soccer-hidden") }) {
                frame().close()
                for (label in listOf("Channels", "Overview", "Match Info", "Line-ups", "Replays & highlights")) {
                    selectTab(label)
                    assertTrue(nodes().none { node -> node.labels().any { "4–1" in it || "Late goal" in it || "FIXTURE DIVISION" in it } }, label)
                    assertNull(nodes().text("Table"))
                }
                writeTab("tabs-hidden-${size.fileSuffix}")
            }
        }
        render(Viewport(1440, 900), { EventFixture(false) }) {
            selectTab("Fight card"); writeTab("ufc-1440-900")
        }
        render(Viewport(1440, 900), { EventFixture(false, racing = true) }) {
            selectTab("Results"); assertNotNull(nodes().text("Fixture Driver")); writeTab("racing-1440-900")
        }
        MuiInput.keyboard = true
        render(Viewport(1440, 900), { Fixture("soccer") }) {
            frame().close()
            selectTab("Channels")
            for ((label, marker) in expected.entries.drop(1)) {
                key(Key.DirectionRight)
                assertNotNull(nodes().text(marker), "Keyboard: $label")
            }
        }
    }

    @Test
    fun allActionsScrollAndExposeTheirNames() {
        for (size in listOf(Viewport(1440, 900), Viewport(1000, 650))) render(size, { Fixture("actions") }) {
            frame().close()
            val actions = assertNotNull(nodes().tag("desktop-game-actions")).boundsInRoot
            val record = assertNotNull(nodes().tag("game-action:record")).boundsInRoot
            hover(record.center)
            frame().close()
            assertNotNull(nodes().text("Record"))
            writeTab("actions-${size.fileSuffix}")
            pointerInput(PointerEventType.Scroll, actions.center, scrollDelta = Offset(20f, 0f), type = PointerType.Mouse)
            frame().close()
            // The button under the pointer widens to show its name, so measure once the pointer has left the row.
            pointerInput(PointerEventType.Move, Offset(5f, 5f), type = PointerType.Mouse)
            frame().close()
            val last = assertNotNull(nodes().tag("game-action:delay")).boundsInRoot
            assertTrue(last.width > 5f)
            hover(last.center)
            frame().close()
            assertNotNull(nodes().text("Score Delay"))
            writeTab("actions-overflow-${size.fileSuffix}")
        }
    }

    /** The panel opens on its close button, which lies on top of the scrolling page. */
    @Test
    fun arrowsGoFromTheCloseButtonThroughThePage() {
        MuiInput.keyboard = true
        render(Viewport(1440, 900), { Fixture("soccer") }) {
            repeat(3) { frame().close() }
            fun focused() = assertNotNull(nodes().firstOrNull { it.config.getOrNull(SemanticsProperties.Focused) == true }).boundsInRoot
            fun inside(tag: String) = assertNotNull(nodes().tag(tag)).boundsInRoot.contains(focused().center)
            val close = focused()
            assertTrue(close.top < 40f && close.left > 1380f, "Expected the close button, got $close")
            key(Key.DirectionDown)
            assertTrue(focused().top >= close.bottom, "Down should enter the page")
            key(Key.DirectionDown)
            assertTrue(inside("desktop-game-actions"), "then the actions")
            key(Key.DirectionDown)
            assertTrue(inside("desktop-game-tabs"), "then the tabs")
            key(Key.DirectionDown)
            assertTrue(focused().top >= assertNotNull(nodes().tag("desktop-game-tabs")).boundsInRoot.bottom, "then the channels")
            repeat(4) { key(Key.DirectionUp) }
            assertTrue(focused().bottom <= close.bottom, "Up goes back to the buttons in the corner")
        }
    }

    private fun ImageComposeScene.hover(at: Offset) {
        pointerInput(PointerEventType.Move, Offset(5f, 5f), type = PointerType.Mouse)
        frame().close()
        pointerInput(PointerEventType.Move, at, type = PointerType.Mouse)
        repeat(12) { frame().close(); Thread.sleep(4) }
    }

    private fun ImageComposeScene.selectTab(label: String) {
        frame().close()
        val rail = assertNotNull(nodes().tag("desktop-game-tabs")).boundsInRoot
        repeat(12) {
            val bounds = nodes().text(label)?.boundsInRoot
            if (bounds != null && bounds.width > 6f && bounds.center.x in rail.left..rail.right) {
                click(bounds.center, PointerButton.Primary)
                return
            }
            pointerInput(PointerEventType.Scroll, rail.center, scrollDelta = Offset(4f, 0f), type = PointerType.Mouse)
            frame().close()
        }
        error("Could not reach $label")
    }

    private fun ImageComposeScene.writeTab(name: String) {
        val output = System.getenv("SPORTS_RENDER_DIR") ?: return
        frame().use { frame ->
            val folder = Files.createDirectories(Path.of(output))
            assertNotNull(frame.encodeToData(EncodedImageFormat.PNG)).use { Files.write(folder.resolve("$name.png"), it.bytes) }
        }
    }

    @Test
    fun mouseKeyboardAndEscape() {
        val log = mutableListOf<String>()
        var preview by mutableStateOf(true)
        MuiInput.keyboard = true
        render(Viewport(1000, 650), {
            Fixture(if (preview) "playing" else "live", log, onPreviewClose = { preview = false; log += "close preview" })
        }) {
            frame().close()
            click(assertNotNull(nodes().text("Overview")).boundsInRoot.center, PointerButton.Primary)
            assertNotNull(nodes().text("Preview fixture"), "Changing tabs must keep the preview attached")
            click(assertNotNull(nodes().text("Channels")).boundsInRoot.center, PointerButton.Primary)
            key(Key.Escape)
            assertEquals(listOf("close preview"), log)
            val watch = assertNotNull(nodes().text("Fixture Sports")).boundsInRoot.center
            val content = assertNotNull(nodes().tag("desktop-game-content")).boundsInRoot
            pointerInput(PointerEventType.Move, watch, type = PointerType.Mouse)
            frame().close()
            assertFalse(MuiInput.keyboard)
            assertEquals(listOf("close preview"), log, "Hover must not activate a channel")
            assertEquals(content, nodes().tag("desktop-game-content")?.boundsInRoot)
            click(watch, PointerButton.Primary)
            click(watch, PointerButton.Secondary)
            assertEquals(listOf("close preview", "play", "why"), log)
            val overview = assertNotNull(nodes().text("Overview")).boundsInRoot.center
            click(overview, PointerButton.Primary)
            assertNotNull(nodes().text("Fixture Grounds"))
            key(Key.DirectionRight)
            assertTrue(MuiInput.keyboard)
            assertNotNull(nodes().text("Starts"), "Right from Overview selects Match Info")
            key(Key.Escape)
            assertEquals("back", log.last())
        }
    }

    private fun ImageComposeScene.key(key: Key) {
        keyInput(KeyEvent(key, KeyEventType.KeyDown))
        keyInput(KeyEvent(key, KeyEventType.KeyUp))
        frame().close()
    }

    private fun ImageComposeScene.click(at: Offset, button: PointerButton) {
        pointerInput(PointerEventType.Move, at)
        pointerInput(PointerEventType.Press, at, buttons = PointerButtons(
            isPrimaryPressed = button == PointerButton.Primary, isSecondaryPressed = button == PointerButton.Secondary), button = button)
        pointerInput(PointerEventType.Release, at, buttons = PointerButtons(), button = button)
        frame().close()
    }

    private fun render(viewport: Viewport, content: @Composable () -> Unit, check: ImageComposeScene.() -> Unit) {
        val info = object : WindowInfo {
            override val isWindowFocused = true
            override val containerSize = IntSize(viewport.width, viewport.height)
            override val containerDpSize = DpSize((viewport.width / viewport.scale).dp, (viewport.height / viewport.scale).dp)
        }
        val scene = oneThreadScene(viewport.width, viewport.height, Density(viewport.scale)) {
            CompositionLocalProvider(LocalWindowInfo provides info, LocalScreenActive provides false, LocalGameArtwork provides false) {
                NuvioTheme(darkTheme = true, appTheme = AppTheme.VIOLET) {
                    Column(Modifier.fillMaxSize().background(MaterialTheme.nuvio.colors.background)
                        .padding(start = if (viewport.scale == 1.5f) 72.dp else 0.dp)) { content() }
                }
            }
        }
        try { scene.check() } finally { scene.close() }
    }

    private fun ImageComposeScene.frame(): org.jetbrains.skia.Image {
        repeat(12) { draw(System.nanoTime()).close() }
        return draw(System.nanoTime())
    }

    private fun ImageComposeScene.nodes() = semanticsOwners.flatMap { it.getAllSemanticsNodes(mergingEnabled = false) }
    private fun SemanticsNode.labels() = config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }
    private fun List<SemanticsNode>.text(label: String) = firstOrNull { label in it.labels() }
    private fun List<SemanticsNode>.tag(label: String) = firstOrNull { it.config.getOrNull(SemanticsProperties.TestTag) == label }

    @Composable
    private fun EventFixture(hide: Boolean, racing: Boolean = false) {
        val game = if (racing) SportsEvent("race-fixture", "racing/f1", 1765756800000L, true, GameState.POST,
            "Fixture Grand Prix", "Race weekend", "Final", null, null, standings = listOf(Standing("1", "Fixture Driver", "+0.00")),
            sessions = listOf(EventSession("Qualifying", 1765756800000L, 60, false))) else SportsEvent("fight-fixture", "mma/ufc", 1765756800000L, true, GameState.POST,
            "Fixture Fox def. Fixture Swift 3–0", null, "Final", null, null,
            standings = listOf(Standing("Featherweight", "Fixture Fox def. Fixture Swift", "Round 3")))
        MuiGamePage(SportsGamePageData(game, game.startMs, false, hide, null, emptyList(), null, emptyList(), {}, {},
            emptyList(), "Sports", {}, true, false, null, null, rememberLazyListState(), emptyList(),
            watchOn = {}, details = { _, _ -> }))
    }

    @Composable
    private fun Fixture(mode: String, log: MutableList<String> = mutableListOf(), onPreviewClose: (() -> Unit)? = null) {
        val now = 1765756800000L
        val soccer = mode.startsWith("soccer") || mode == "actions"
        val league = if (soccer) "soccer/eng.1" else "football/nfl"
        fun team(name: String, abbr: String, color: Long) = TeamInfo(league, abbr, name, name, abbr, null, color, null, null, "8-4")
        val away = team("Harbour Owls", "HOW", 0xFF334499)
        val home = team("Summit Bears", "SBE", 0xFFA12D48)
        val pre = mode == "pregame"
        val game = SportsEvent("fixture", league, now + 9 * 3600000L, true,
            when (mode) { "pregame" -> GameState.PRE; "final" -> GameState.POST; else -> GameState.LIVE },
            "Harbour Owls at Summit Bears", if (soccer) "Spoiler: 4–1" else "Spoiler: 27–14", if (mode == "final") "Final" else if (pre) null else if (soccer) "67′" else "3rd · 4:12",
            Side(away, (if (soccer) "1" else "27").takeUnless { pre }, away.record, false, home = false),
            Side(home, (if (soccer) "4" else "14").takeUnless { pre }, home.record, false, home = true), listOf("Fixture Network"))
        val matchExtras = GameExtras(venue = "Fixture Grounds", referee = "Fixture Official", homeWin = 54.0, awayWin = 35.0, draw = 11.0,
            winHistory = listOf(0.22f, 0.6f, 0.35f, 0.54f),
            form = listOf(FormRow(away.id, away.name, listOf("W", "L", "D", "W", "W"))),
            meetings = listOf(Meeting(now, "Fixture 4–1")),
            stats = listOf(StatLine("Shots", "4", "12", 4.0, 12.0)),
            lineups = listOf(Lineup(home.name, home.id, "4-3-3", listOf("Fixture Keeper", "Fixture Back"))),
            performers = listOf(Performer("Shots", "Fixture Captain", "3 shots", home.id)),
            incidents = listOf(MatchIncident("1", MatchIncidentKind.YELLOW_CARD, "31'", home.id, home.abbr, "Late challenge", MatchIncidentSource.ESPN),
                MatchIncident("2", MatchIncidentKind.RED_CARD, "52'", away.id, away.abbr, "Second booking", MatchIncidentSource.ESPN),
                MatchIncident("3", MatchIncidentKind.SCORE, "67'", away.id, away.abbr, "Late goal", MatchIncidentSource.ESPN, "4", "1")))
        val extras = if (soccer) matchExtras else GameExtras(venue = "Fixture Grounds", homeWin = 67.0, awayWin = 33.0,
            form = listOf(FormRow(away.id, away.name, listOf("W", "L", "W"))))
        val hide = mode == "hidden" || mode == "soccer-hidden"
        val tabs = buildList {
            add(GameTab("Overview") { MuiText("Scoring fixture") })
            if (soccer) {
                if (!hide) add(GameTab("Events") {})
                addAll(gameExtrasTabs(game, extras, game.sides, hide))
                add(GameTab("Replays & highlights") {})
            } else if (!hide) add(GameTab("Stats") { MuiText("Stats fixture") })
        }
        val table = if (soccer) Standings(league, null, StandingsKind.TABLE, listOf("p" to "P", "w" to "W", "d" to "D", "l" to "L", "gd" to "GD", "pts" to "Pts").map { (key, label) -> StandingsColumn(key, label) },
            listOf(StandingsGroup("Fixture Division", null, listOf(StandingsRow(away.id, away.name, away.name, away.abbr, null, 2, mapOf("p" to "12", "w" to "7", "d" to "3", "l" to "2", "gd" to "+9", "pts" to "24")),
                StandingsRow(home.id, home.name, home.name, home.abbr, null, 3, mapOf("p" to "12", "w" to "6", "d" to "4", "l" to "2", "gd" to "+5", "pts" to "22"))) + (4..13).map { n ->
                StandingsRow("team$n", "Fixture Team $n", "Fixture Team $n", "F$n", null, n, mapOf("pts" to "${24-n}"))
            }), StandingsGroup("Unrelated Division", null, emptyList())), "Fixture", now) else null
        val channel = LiveChannel("fixture", "fixture", "Fixture Source", "Fixture Sports", null, null, null, "fixture", "Fixture group", 1, "")
        val programme = EpgProgram(now - 15 * 60_000L, now + 60 * 60_000L, "Fixture Sports Live")
        val match = ChannelMatch(channel, 90, MatchReason.Video(VideoKind.FULL_GAME, "Fixture", null), programme, "HD", true)
        val watchRow = SportsGameChannel(SportsChannelRowInfo(match, 1, false, measuredSportsQuality(1920, 1080, 60f)), null, null, false, hide,
            onPlay = { log += "play" }, onMenu = { log += "why" }, now = now, live = !pre)
        MuiGamePage(SportsGamePageData(game, now, false, hide, if (soccer) extras else extras.copy(homeWin = extras.homeWin), emptyList(), table, emptyList(), {}, {},
            listOf(SportsGameAction("watch", "Watch") { log += "watch" }, SportsGameAction("preview", "Preview") { log += "preview" }) +
                if (mode == "actions") listOf("record" to "Record", "reminder" to "Remind me", "follow" to "Summit Bears",
                    "switch" to "", "multiview" to "Multiview", "alerts" to "", "pin" to "", "fix" to "Fix channel",
                    "region" to "All regions", "start" to "From start").map { (kind, label) -> SportsGameAction(kind, label) {} } else emptyList(),
            "Sports", { log += "back" }, true, false, onPreviewClose.takeIf { mode == "playing" },
            if (mode == "playing") ({ modifier -> Box(modifier, contentAlignment = Alignment.Center) { MuiText("Preview fixture") } }) else null,
            rememberLazyListState(), tabs, onScoreDelay = if (mode == "actions") ({ _: Int -> }) else null, watchOn = { rows ->
                item("channels-h") { rows?.heading?.invoke("Watch on your channels", if (soccer) 6 else 1) {} }
                item("c:fixture") { rows?.channel?.invoke(watchRow) }
                if (soccer) (1..5).forEach { n -> item("c:fixture$n") {
                    val ch = channel.copy(key = "fixture$n", name = listOf("US | Fixture HD", "CA | Fixture 4K", "UK | Fixture FHD", "FR | Fixture SD", "AU | Fixture HD")[n-1])
                    val alternate = match.copy(channel = ch, score = n * 30)
                    rows?.channel?.invoke(watchRow.copy(row = SportsChannelRowInfo(alternate, n, n == 1,
                        sportsChannelQuality(ch.name, if (n == 2) "2160p50" else null)), best = n == 2,
                        probe = SportsProbeResult(listOf(SportsProbeStatus.PROTECTED, SportsProbeStatus.WORKING, SportsProbeStatus.CHECKING,
                            SportsProbeStatus.UNAVAILABLE, SportsProbeStatus.UNVERIFIED)[n-1])))
                } }
            },
            details = { tab, rows -> item("detail") {
                if (tab.title == "Replays & highlights") rows.replay(match.copy(channel = channel.copy(name = "Spoiler Video: 4–1")), if (hide) "Highlights" else null) {}
                else tab.content()
            } }))
    }
}
