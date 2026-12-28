package com.nuvio.app.features.livetv.mui

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import com.nuvio.app.UiThreadRule
import com.nuvio.app.oneThreadScene
import com.nuvio.app.pointerInput
import com.nuvio.app.keyInput
import com.nuvio.app.draw
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.nuvio.app.core.ui.AppTheme
import com.nuvio.app.core.ui.NuvioTheme
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The Modern kit offscreen: one highlight shared by the mouse and the keys. PNGs are written when SPORTS_RENDER_DIR is set. */
@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class MuiKitTest {
    @get:org.junit.Rule val uiThread = UiThreadRule()

    private val log = mutableStateListOf<String>()
    private var frame = 0L

    private fun scene() = oneThreadScene(1200, 675, Density(1f)).apply {
        setContent {
            NuvioTheme(appTheme = AppTheme.ARCTIC_BLUE) {
                MuiTheme {
                    MuiScale {
                        val first = remember { FocusRequester() }
                        LaunchedEffect(Unit) { first.requestFocus() }
                        Column(
                            Modifier.fillMaxSize().muiInput().muiScreenBackground().muiPageFrame(),
                            verticalArrangement = Arrangement.spacedBy(24.dp),
                        ) {
                            Row(Modifier.muiTopBarRow(), horizontalArrangement = Arrangement.spacedBy(MuiTopBarGap)) {
                                MuiPill("Channels", true, requester = first, height = MuiTopBarHeight, onClick = { log += "click channels" })
                                MuiPill("Guide", false, height = MuiTopBarHeight, onLong = { log += "long guide" }, onClick = { log += "click guide" })
                                MuiTopRound(Icons.Filled.Star, "Favorites", onClick = {})
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                                CardStyle.entries.forEachIndexed { i, style ->
                                    MuiFocusBox(shape = RoundedCornerShape(15.dp), glow = true, onFocusChange = { if (it) log += "on card $i" }, onClick = {}) {
                                        Box(Modifier.size(CARD_W, CARD_H).clip(RoundedCornerShape(15.dp))) {
                                            MatchCardArt(style, Color(0xFFC71E27), Color(0xFF193B8B), null, null, Modifier.fillMaxSize())
                                        }
                                    }
                                }
                            }
                            Column(Modifier.muiCard().padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                MuiSwitchRow("Country flags", "Beside category names", true, {})
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    MuiLiveTag(); MuiNextTag(); MuiFlag("ca", 24.dp); MuiFlagFor("UK | Sports", 24.dp); MuiGlobe(24.dp)
                                }
                                MuiProgress(0.4f)
                            }
                        }
                    }
                }
            }
        }
    }

    private fun ImageComposeScene.settle(name: String? = null) {
        repeat(20) { frame += 40_000_000L; draw(frame); Thread.sleep(4) }
        val dir = System.getProperty("SPORTS_RENDER_DIR") ?: System.getenv("SPORTS_RENDER_DIR")
        if (name != null && !dir.isNullOrBlank()) {
            File(dir).mkdirs()
            File(dir, "$name.png").writeBytes(assertNotNull(draw(frame).encodeToData(EncodedImageFormat.PNG)).bytes)
        }
    }

    private fun ImageComposeScene.key(key: Key) {
        keyInput(KeyEvent(key, KeyEventType.KeyDown)); keyInput(KeyEvent(key, KeyEventType.KeyUp)); settle()
    }

    private fun ImageComposeScene.click(at: Offset, button: PointerButton) {
        pointerInput(PointerEventType.Move, at)
        pointerInput(PointerEventType.Press, at, buttons = PointerButtons(isPrimaryPressed = button == PointerButton.Primary, isSecondaryPressed = button == PointerButton.Secondary), button = button)
        pointerInput(PointerEventType.Release, at, buttons = PointerButtons(), button = button)
        settle()
    }

    @Test
    fun mouseAndKeysShareOneHighlight() {
        MuiInput.keyboard = true
        val s = scene()
        try {
            s.settle("kit-keyboard")
            s.key(Key.Enter)
            assertEquals(listOf("click channels"), log.toList(), "Enter presses the focused pill once")
            log.clear()

            val guide = Offset(190f, 50f)
            s.click(guide, PointerButton.Primary)
            s.click(guide, PointerButton.Secondary)
            assertEquals(listOf("click guide", "long guide"), log.toList(), "a click is OK, a right click is a long press")
            log.clear()

            s.pointerInput(PointerEventType.Move, Offset(350f, 150f)); s.settle("kit-hover")
            assertEquals(listOf("on card 1"), log.toList(), "hovering highlights the card under the pointer")
            assertTrue(!MuiInput.keyboard)
            // The first arrow takes over where the pointer is, the next one moves on from there.
            s.key(Key.DirectionRight); s.key(Key.DirectionRight)
            assertTrue(MuiInput.keyboard)
            assertEquals("on card 2", log.last())
        } finally { s.close() }
    }

    @Test
    fun arrowsFromTheAppsKeyHandlerShowTheHighlightAgainAfterTheMouse() {
        MuiInput.keyboard = true
        val s = scene()
        // The app's key handler sees an arrow first and offers it to the Modern screen.
        fun arrow(key: Key) = MuiInput.arrow { s.key(key) }.also { s.settle() }
        try {
            s.settle()
            s.click(Offset(190f, 50f), PointerButton.Primary)
            s.pointerInput(PointerEventType.Move, Offset(350f, 150f)); s.settle()
            log.clear()
            arrow(Key.DirectionRight)
            assertTrue(MuiInput.keyboard, "the arrow takes the highlight over from the mouse")
            assertEquals(true, arrow(Key.DirectionRight))
            assertEquals("on card 2", log.last())
        } finally { s.close() }
        MuiInput.keyboard = true
        assertNull(MuiInput.arrow { }, "with no Modern box in use the arrow is the app's own")
    }

    @Test
    fun downAtTheEndOfAPageStaysOnIt() {
        MuiInput.keyboard = true
        val s = oneThreadScene(400, 400, Density(1f))
        val first = FocusRequester()
        var on = ""
        try {
            s.setContent {
                NuvioTheme(darkTheme = true) { MuiTheme {
                    Row {
                        Column {
                            Box(Modifier.size(50.dp).onFocusChanged { if (it.isFocused) on = "menu top" }.focusable())
                            Box(Modifier.padding(top = 200.dp).size(50.dp).onFocusChanged { if (it.isFocused) on = "menu end" }.focusable())
                        }
                        Column(Modifier.muiInput()) {
                            MuiPill("One", false, requester = first, onFocusChange = { if (it) on = "one" }, onClick = {})
                            MuiPill("Two", false, onFocusChange = { if (it) on = "two" }, onClick = {})
                        }
                    }
                } }
                LaunchedEffect(Unit) { first.requestFocus() }
            }
            s.settle()
            s.key(Key.DirectionDown)
            assertEquals("two", on)
            s.key(Key.DirectionDown)
            assertEquals("two", on, "Down has nowhere to go")
            s.key(Key.DirectionLeft)
            assertTrue(on.startsWith("menu"), "Left still opens the side menu, was $on")
        } finally { s.close() }
    }

    @Test
    fun hsvRoundTripsLikeAndroid() {
        val hsv = FloatArray(3)
        for (c in listOf(0xFFC71E27, 0xFF193B8B, 0xFF1899D2, 0xFF808080, 0xFF000000)) {
            AColor.colorToHSV(c.toInt(), hsv)
            assertEquals(c.toInt(), AColor.HSVToColor(hsv))
        }
    }
}
