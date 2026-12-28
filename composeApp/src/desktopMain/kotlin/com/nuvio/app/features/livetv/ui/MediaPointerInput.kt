/*
 * Copyright (C) 2026 ghbarker
 * Originally developed for Nuvio + IPTV
 * https://github.com/ghbarker/NuvioPlusIPTV-Desktop
 *
 * SPDX-License-Identifier: GPL-3.0-only
 */

package com.nuvio.app.features.livetv.ui

import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import kotlin.math.abs

/** Moves a row or list with a mouse drag or wheel, choosing one axis before nested scrollables see the event. */
internal fun Modifier.browseMouse(vertical: ScrollableState?, time: ScrollableState?, pageWheel: Boolean = false): Modifier =
    pointerInput(vertical, time, pageWheel) {
        val wheelStep = 48.dp.toPx()
        val slop = 4.dp.toPx()
        awaitPointerEventScope {
            var down: Offset? = null
            var drag: ScrollableState? = null
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val change = event.changes.firstOrNull() ?: continue
                if (change.type != PointerType.Mouse) continue
                when (event.type) {
                    PointerEventType.Scroll -> {
                        if (change.isConsumed || event.keyboardModifiers.isCtrlPressed) continue
                        val delta = change.scrollDelta
                        val sideways = abs(delta.x) > abs(delta.y)
                        // [pageWheel]: a row in a page. The plain wheel is the page's.
                        if (pageWheel && !sideways && !event.keyboardModifiers.isShiftPressed) continue
                        val target = if (time != null && (vertical == null || sideways ||
                            event.keyboardModifiers.isShiftPressed)) time else vertical
                        val distance = if (sideways && target === time) delta.x else delta.y
                        // A row with nowhere to go leaves the wheel to the page around it.
                        if (target != null && distance != 0f && target.dispatchRawDelta(distance * wheelStep) != 0f) {
                            change.consume()
                        }
                    }
                    PointerEventType.Press -> {
                        down = change.position.takeIf { event.buttons.isPrimaryPressed && !change.isConsumed }
                        drag = null
                    }
                    PointerEventType.Move -> {
                        val start = down ?: continue
                        if (!event.buttons.isPrimaryPressed) {
                            down = null
                            drag = null
                            continue
                        }
                        val delta = if (drag == null) change.position - start else change.position - change.previousPosition
                        if (drag == null) {
                            if (maxOf(abs(delta.x), abs(delta.y)) < slop) continue
                            drag = if (abs(delta.x) > abs(delta.y)) time else vertical
                            if (drag == null) { down = null; continue }
                        }
                        drag.dispatchRawDelta(if (drag === time) -delta.x else -delta.y)
                        change.consume()
                    }
                    PointerEventType.Release -> {
                        if (drag != null) change.consume()
                        down = null
                        drag = null
                    }
                }
            }
        }
    }
