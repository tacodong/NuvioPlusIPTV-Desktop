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
import com.nuvio.app.features.livetv.mui.*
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

    private val viewports = listOf(Viewport(1440, 900), Viewport(1000, 650), Viewport(900, 600))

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
                assertTrue(actions.bottom <= tabs.top, "$name: actions overlap tabs")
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
                    if (mode == "playing") assertTrue(text("Preview fixture").boundsInRoot.right < score.left)
                } else {
                    text("FORM")
                    text("Fixture Network")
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
            sendPointerEvent(PointerEventType.Move, watch, type = PointerType.Mouse)
            frame().close()
            assertFalse(MuiInput.keyboard)
            assertEquals(listOf("close preview"), log, "Hover must not activate a channel")
            assertEquals(content, nodes().tag("desktop-game-content")?.boundsInRoot)
            click(watch, PointerButton.Primary)
            click(watch, PointerButton.Secondary)
            assertEquals(listOf("close preview", "play", "why"), log)
            val overview = assertNotNull(nodes().text("Overview")).boundsInRoot.center
            click(overview, PointerButton.Primary)
            assertNotNull(nodes().text("Scoring fixture"))
            key(Key.DirectionRight)
            key(Key.DirectionRight)
            assertTrue(MuiInput.keyboard)
            assertNotNull(nodes().text("Stats fixture"))
            key(Key.Escape)
            assertEquals("back", log.last())
        }
    }

    private fun ImageComposeScene.key(key: Key) {
        sendKeyEvent(KeyEvent(key, KeyEventType.KeyDown))
        sendKeyEvent(KeyEvent(key, KeyEventType.KeyUp))
        frame().close()
    }

    private fun ImageComposeScene.click(at: Offset, button: PointerButton) {
        sendPointerEvent(PointerEventType.Move, at)
        sendPointerEvent(PointerEventType.Press, at, buttons = PointerButtons(
            isPrimaryPressed = button == PointerButton.Primary, isSecondaryPressed = button == PointerButton.Secondary), button = button)
        sendPointerEvent(PointerEventType.Release, at, buttons = PointerButtons(), button = button)
        frame().close()
    }

    private fun render(viewport: Viewport, content: @Composable () -> Unit, check: ImageComposeScene.() -> Unit) {
        val info = object : WindowInfo {
            override val isWindowFocused = true
            override val containerSize = IntSize(viewport.width, viewport.height)
            override val containerDpSize = DpSize((viewport.width / viewport.scale).dp, (viewport.height / viewport.scale).dp)
        }
        val scene = ImageComposeScene(viewport.width, viewport.height, Density(viewport.scale)) {
            CompositionLocalProvider(LocalWindowInfo provides info, LocalScreenActive provides false, LocalGameArtwork provides false) {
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
    private fun EventFixture(hide: Boolean) {
        val game = SportsEvent("fight-fixture", "mma/ufc", 1765756800000L, true, GameState.POST,
            "Fixture Fox def. Fixture Swift 3–0", null, "Final", null, null,
            standings = listOf(Standing("Featherweight", "Fixture Fox def. Fixture Swift", "Round 3")))
        MuiGamePage(SportsGamePageData(game, game.startMs, false, hide, null, null, emptyList(), {}, {},
            emptyList(), "Sports", {}, true, false, null, null, rememberLazyListState(), emptyList(),
            watchOn = {}, details = { _, _ -> }))
    }

    @Composable
    private fun Fixture(mode: String, log: MutableList<String> = mutableListOf(), onPreviewClose: (() -> Unit)? = null) {
        val now = 1765756800000L
        val league = "football/nfl"
        fun team(name: String, abbr: String, color: Long) = TeamInfo(league, abbr, name, name, abbr, null, color, null, null, "8-4")
        val away = team("Harbour Owls", "HOW", 0xFF334499)
        val home = team("Summit Bears", "SBE", 0xFFA12D48)
        val pre = mode == "pregame"
        val game = SportsEvent("fixture", league, now + 9 * 3600000L, true,
            when (mode) { "pregame" -> GameState.PRE; "final" -> GameState.POST; else -> GameState.LIVE },
            "Harbour Owls at Summit Bears", "Spoiler: 27–14", "3rd · 4:12",
            Side(away, "27".takeUnless { pre }, away.record, false, home = false),
            Side(home, "14".takeUnless { pre }, home.record, false, home = true), listOf("Fixture Network"))
        val extras = GameExtras(venue = "Fixture Grounds", homeWin = 67.0, awayWin = 33.0,
            form = listOf(FormRow(away.id, away.name, listOf("W", "L", "W"))))
        val hide = mode == "hidden"
        val tabs = buildList {
            add(GameTab("Overview") { MuiText("Scoring fixture") })
            if (!hide) add(GameTab("Stats") { MuiText("Stats fixture") })
        }
        val channel = LiveChannel("fixture", "fixture", "Fixture Source", "Fixture Sports", null, null, null, "fixture", "Fixture group", 1, "")
        val match = ChannelMatch(channel, 90, MatchReason.Video(VideoKind.FULL_GAME, "Fixture", null), null, "HD", false)
        val watchRow = SportsGameChannel(SportsChannelRowInfo(match, 1, false, null), null, null, false, hide,
            onPlay = { log += "play" }, onMenu = { log += "why" })
        MuiGamePage(SportsGamePageData(game, now, false, hide, extras, null, emptyList(), {}, {},
            listOf(SportsGameAction("watch", "Watch") { log += "watch" }, SportsGameAction("preview", "Preview") { log += "preview" }),
            "Sports", { log += "back" }, true, false, onPreviewClose.takeIf { mode == "playing" },
            if (mode == "playing") ({ modifier -> Box(modifier, contentAlignment = Alignment.Center) { MuiText("Preview fixture") } }) else null,
            rememberLazyListState(), tabs, watchOn = { row -> item("c:fixture") { row?.channel?.invoke(watchRow) } },
            details = { tab, _ -> item("detail") { tab.content() } }))
    }
}
