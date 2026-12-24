package com.nuvio.app

import androidx.compose.runtime.Composable
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.unit.Density
import kotlinx.coroutines.Dispatchers
import org.jetbrains.skia.Image
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runners.model.Statement
import java.awt.EventQueue
import java.awt.Toolkit

/**
 * Runs an offscreen render test on the UI thread, where the app draws. Effects and lifecycle-aware
 * flows resume there, so a test drawing from its own thread can lay the scene out at the same time.
 */
class UiThreadRule : TestRule {
    override fun apply(base: Statement, description: Description) = object : Statement() {
        override fun evaluate() {
            var failure: Throwable? = null
            EventQueue.invokeAndWait { failure = runCatching { base.evaluate() }.exceptionOrNull() }
            failure?.let { throw it }
        }
    }
}

internal fun oneThreadScene(width: Int, height: Int, density: Density, content: @Composable () -> Unit = {}): ImageComposeScene {
    check(EventQueue.isDispatchThread()) { "Add UiThreadRule to this test" }
    return ImageComposeScene(width, height, density, coroutineContext = Dispatchers.Main, content = content)
}

/** Draws a frame, letting work already queued for the UI thread run before and after it. */
internal fun ImageComposeScene.draw(nanoTime: Long): Image {
    runQueuedUiWork()
    return render(nanoTime).also { runQueuedUiWork() }
}

/** Input arrives as separate UI events in the app, so what one event starts runs before the next. */
internal fun ImageComposeScene.pointerInput(
    eventType: PointerEventType,
    position: Offset,
    scrollDelta: Offset = Offset.Zero,
    type: PointerType = PointerType.Mouse,
    buttons: PointerButtons? = null,
    button: PointerButton? = null,
) {
    sendPointerEvent(eventType, position, scrollDelta = scrollDelta, type = type, buttons = buttons, button = button)
    runQueuedUiWork()
}

internal fun ImageComposeScene.keyInput(event: KeyEvent): Boolean = sendKeyEvent(event).also { runQueuedUiWork() }

internal fun runQueuedUiWork() {
    val loop = Toolkit.getDefaultToolkit().systemEventQueue.createSecondaryLoop()
    EventQueue.invokeLater { loop.exit() }
    loop.enter()
}
