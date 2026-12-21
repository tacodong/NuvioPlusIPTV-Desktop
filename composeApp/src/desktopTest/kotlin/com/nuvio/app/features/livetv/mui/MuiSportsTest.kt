package com.nuvio.app.features.livetv.mui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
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
        val fixtures = (0..30).map { fixture(it, if (it < 5) GameState.POST else if (it == 5) GameState.LIVE else GameState.PRE) }
        for ((width, height) in listOf(1440 to 900, 1000 to 650)) {
            MuiInput.keyboard = true
            val scene = ImageComposeScene(width, height, Density(1f))
            var frame = 0L
            fun paint(): ByteArray {
                repeat(8) { frame += 40_000_000; scene.render(frame).close() }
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
                            LaunchedEffect(Unit) { initial.requestFocus() }
                            Column(Modifier.fillMaxSize().muiInput().muiScreenBackground().muiPageFrame().onPreviewKeyEvent {
                                if (it.key != Key.Escape || it.type != KeyEventType.KeyDown || selected == null) false
                                else { selected = null; log += "escape"; true }
                            }) {
                                MuiMySpotlight(fixtures[5], SportsFollows(), emptyMap(), true, true)
                                GameRow("City Cup", fixtures, 5, emptyMap(), SportsCardDates(now, TimeZone.getDefault(), Locale.US),
                                    true, true, remember { LeagueBadgeWindow<coil3.Image>() },
                                    onGame = { log += "open:${it.id}" }, onMenu = { selected = it; log += "menu:${it.id}" }, initialFocus = initial)
                                selected?.let { MuiText(it.title, size = 18) }
                            }
                        }
                    }
                }
                val before = paint()
                val point = Offset(120f, 265f)
                scene.sendPointerEvent(PointerEventType.Move, point)
                val hover = paint()
                assertFalse(before.contentEquals(hover), "Hover must visibly highlight the match card")
                click(point, PointerButton.Primary)
                click(point, PointerButton.Secondary)
                key(Key.Escape)
                assertEquals(listOf("open:fixture-5", "menu:fixture-5", "escape"), log.takeLast(3))
                key(Key.DirectionRight)
                key(Key.Enter)
                assertEquals("open:fixture-6", log.last())
                val dir = System.getProperty("SPORTS_RENDER_DIR") ?: System.getenv("SPORTS_RENDER_DIR")
                if (!dir.isNullOrBlank()) File(dir, "modern-sports-${width}x$height.png").apply { parentFile.mkdirs(); writeBytes(hover) }
            } finally { scene.close() }
        }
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
