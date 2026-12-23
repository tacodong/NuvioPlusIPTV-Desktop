/*
 * Copyright (C) 2026 ghbarker
 * Originally developed for Nuvio + IPTV
 *
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.nuvio.app.features.livetv.mui

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager

/**
 * A TV has one highlight, moved by the remote. At a desk the mouse and the arrow keys share it: whichever was used last
 * shows it. Moving the mouse highlights what is under the pointer without scrolling anything; the first arrow key goes
 * on from there.
 */
internal object MuiInput {
    /** The keys were used last, so the focused item shows the highlight. Otherwise the hovered one does. */
    var keyboard by mutableStateOf(true)

    /** The box under the pointer, and the box that has the keyboard focus (null when a text field or nothing has it). */
    var hovered: FocusRequester? = null
    var focused: FocusRequester? = null

    /**
     * The app's own arrow handling (PlatformKeyboardNavigationHost) sees an arrow before Compose does and moves the focus
     * itself. While a Modern box has the highlight the arrow belongs to its screen instead, which [send] delivers it to:
     * only there does the highlight change over from the mouse, and a slider or a menu get the arrows it uses itself.
     * Null when no Modern box is in use, else whether the highlight moved.
     */
    fun arrow(send: () -> Unit): Boolean? {
        val from = focused
        if (from != null) {
            send()
            return focused !== from
        }
        // Clicking a pill that opens another page can leave the focus nowhere: go on from the box under the pointer.
        val over = hovered?.takeIf { !keyboard } ?: return null
        if (!runCatching { over.requestFocus() }.getOrDefault(false)) return null
        keyboard = true
        return true
    }
}

private val ARROWS = setOf(Key.DirectionUp, Key.DirectionDown, Key.DirectionLeft, Key.DirectionRight)

/**
 * Put on every Modern screen's root, menus and dialogs included (TV's muiKeySound sits in the same places). It also moves
 * the focus with the arrow keys, which Android does by itself and a desktop window doesn't; anything inside that uses an
 * arrow for itself (a slider, a text field, the guide's grid) still gets it first.
 */
internal fun Modifier.muiInput(): Modifier = composed { muiInputWith(LocalFocusManager.current, remember { booleanArrayOf(false) }) }

private fun Modifier.muiInputWith(focus: FocusManager, inside: BooleanArray): Modifier = this
    .onFocusChanged { inside[0] = it.hasFocus }
    .pointerInput(Unit) {
        awaitPointerEventScope {
            // A hovering mouse has no previous position of its own: Compose only keeps one while a button is down.
            var last: Offset? = null
            while (true) {
                val e = awaitPointerEvent(PointerEventPass.Initial)
                // Content sliding under a still pointer also reports moves; only a real one takes over from the keys.
                val at = e.changes.firstOrNull()?.position ?: continue
                if (e.type == PointerEventType.Press || (e.type == PointerEventType.Move && last != null && at != last)) MuiInput.keyboard = false
                last = at
            }
        }
    }
    .onPreviewKeyEvent { e ->
        if (e.type != KeyEventType.KeyDown || MuiInput.keyboard || MuiInput.focused == null || (e.key !in ARROWS && e.key != Key.Tab)) return@onPreviewKeyEvent false
        MuiInput.keyboard = true
        val from = MuiInput.hovered
        // The first arrow only shows where the highlight is, so it never jumps from somewhere off the screen.
        from != null && from !== MuiInput.focused && e.key != Key.Tab && runCatching { from.requestFocus() }.getOrDefault(false)
    }
    .onKeyEvent { e ->
        if (e.type != KeyEventType.KeyDown) return@onKeyEvent false
        val way = when (e.key) {
            Key.DirectionUp -> FocusDirection.Up
            Key.DirectionDown -> FocusDirection.Down
            Key.DirectionLeft -> FocusDirection.Left
            Key.DirectionRight -> FocusDirection.Right
            else -> return@onKeyEvent false
        }
        val from = MuiInput.focused ?: return@onKeyEvent false
        val moved = focus.moveFocus(way)
        // Nothing further down on this page: the side menu reaches lower than a short one, but isn't what Down is for.
        if (moved && way == FocusDirection.Down && !inside[0]) { from.requestFocus(); return@onKeyEvent true }
        moved
    }

/** On the dimmed page behind a menu or dialog: a click there closes it, and nothing behind it can be clicked. */
internal fun Modifier.muiClickOutside(onClose: () -> Unit): Modifier = composed {
    val close by rememberUpdatedState(onClose)
    pointerInput(Unit) { detectTapGestures { close() } }
}

/** On the menu or dialog itself: a click between its buttons stays in it. */
internal fun Modifier.muiSolid(): Modifier = pointerInput(Unit) { detectTapGestures { } }
