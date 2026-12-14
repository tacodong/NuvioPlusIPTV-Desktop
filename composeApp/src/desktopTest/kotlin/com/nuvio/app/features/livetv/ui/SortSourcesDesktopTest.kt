package com.nuvio.app.features.livetv.ui

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import com.nuvio.app.core.ui.NuvioTheme
import com.nuvio.app.features.livetv.model.BackupOrder
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.jetbrains.skia.EncodedImageFormat

@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class SortSourcesDesktopTest {
    @Test
    fun draggingThirdHandleAboveFirstChangesOnlyTheDraftUntilApply() {
        val addon = BackupOrder.addonKey("Sports add-on")
        var applied: List<String>? = null
        var dismissed = false
        val scene = ImageComposeScene(840, 660) {
            NuvioTheme(darkTheme = true) {
                GameSourceOrderDialog(
                    known = listOf("one", "two", addon),
                    playlistNames = mapOf("one" to "First playlist", "two" to "Second playlist"),
                    onDismiss = { dismissed = true },
                    onSortChannels = {},
                    onApply = { applied = it },
                )
            }
        }
        try {
            var time = System.nanoTime()
            fun frame() { time += 32_000_000; scene.render(time).close() }
            fun settle() = repeat(12) { frame() }
            fun node(predicate: (SemanticsNode) -> Boolean) = assertNotNull(
                scene.semanticsOwners.flatMap { it.getAllSemanticsNodes(mergingEnabled = false) }.firstOrNull(predicate),
            )
            fun handle(name: String) = node {
                "Reorder $name" in it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
            }.boundsInWindow.center
            fun pointer(type: PointerEventType, at: Offset, pressed: Boolean = false) {
                scene.sendPointerEvent(type, at, type = PointerType.Mouse,
                    button = if (type == PointerEventType.Move) null else PointerButton.Primary,
                    buttons = PointerButtons(isPrimaryPressed = pressed))
            }

            settle()
            val third = handle("Sports add-on")
            val first = handle("First playlist")
            assertTrue(third.y > first.y)
            pointer(PointerEventType.Move, third)
            pointer(PointerEventType.Press, third, pressed = true)
            repeat(6) { i ->
                pointer(PointerEventType.Move, Offset(third.x, third.y + (first.y - third.y - 16f) * (i + 1) / 6), pressed = true)
                frame()
            }
            settle()
            assertTrue(handle("Sports add-on").y < handle("First playlist").y, "The row moves before release")
            assertNull(applied)
            System.getenv("SORT_SOURCES_RENDER_DIR")?.takeIf { it.isNotBlank() }?.let { dir ->
                val output = Files.createDirectories(Path.of(dir)).resolve("sort-sources-mid-drag.png")
                scene.render(time).use { image ->
                    assertNotNull(image.encodeToData(EncodedImageFormat.PNG)).use { data -> Files.write(output, data.bytes) }
                }
            }
            pointer(PointerEventType.Release, Offset(third.x, first.y - 16f))
            settle()
            assertNull(applied)
            fun altArrow(key: Key) {
                scene.sendKeyEvent(KeyEvent(key, KeyEventType.KeyDown, isAltPressed = true))
                scene.sendKeyEvent(KeyEvent(key, KeyEventType.KeyUp, isAltPressed = true))
                settle()
            }
            altArrow(Key.DirectionDown)
            assertTrue(handle("First playlist").y < handle("Sports add-on").y)
            altArrow(Key.DirectionUp)
            assertTrue(handle("Sports add-on").y < handle("First playlist").y)
            assertNull(applied)
            val apply = node {
                it.config.getOrNull(SemanticsProperties.Text)?.any { text -> text.text == "Use this order" } == true
            }.boundsInWindow.center
            pointer(PointerEventType.Move, apply)
            pointer(PointerEventType.Press, apply, pressed = true)
            pointer(PointerEventType.Release, apply)
            settle()
            assertEquals(listOf(addon, "one", "two"), applied)
            assertTrue(dismissed)
        } finally {
            scene.close()
        }
    }
}
