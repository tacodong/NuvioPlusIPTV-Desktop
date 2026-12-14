package com.nuvio.app.features.livetv.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.nuvio.app.core.ui.NuvioTokens
import com.nuvio.app.core.ui.nuvio
import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.livetv_backup_order_drag_handle
import nuvio.composeapp.generated.resources.livetv_source_move_down
import nuvio.composeapp.generated.resources.livetv_source_move_up
import org.jetbrains.compose.resources.stringResource
import java.awt.Cursor

private val moveCursor = PointerIcon(Cursor.getPredefinedCursor(Cursor.MOVE_CURSOR))

@Composable
internal actual fun <T : Any> DesktopBackupOrderRows(
    order: List<T>,
    title: @Composable (T) -> String,
    onMove: (List<T>) -> Unit,
    row: @Composable (T, @Composable () -> Unit) -> Unit,
) {
    val heights = remember { mutableStateMapOf<T, Int>() }
    val spacing = with(LocalDensity.current) { NuvioTokens.Space.s6.roundToPx() }
    val tokens = MaterialTheme.nuvio
    val shape = RoundedCornerShape(NuvioTokens.Radius.lg)
    val elevation = with(LocalDensity.current) { 8.dp.toPx() }
    var dragged by remember { mutableStateOf<T?>(null) }
    var dragTop by remember { mutableFloatStateOf(0f) }
    // Keep the gesture's order synchronous even when moves arrive before recomposition.
    var dragOrder by remember { mutableStateOf(order) }
    val visibleOrder = if (dragged != null && dragOrder.size == order.size && dragOrder.all { it in order }) dragOrder else order
    val currentOrder by rememberUpdatedState(visibleOrder)
    val move by rememberUpdatedState(onMove)
    val currentSpacing by rememberUpdatedState(spacing)
    fun moveItem(items: List<T>, from: Int, to: Int) {
        if (from == to || from !in items.indices || to !in items.indices) return
        val updated = items.toMutableList().apply { add(to, removeAt(from)) }
        if (dragged != null) dragOrder = updated
        move(updated)
    }
    fun moveBy(item: T, by: Int): Boolean {
        if (dragged != null) return false
        val items = currentOrder
        val index = items.indexOf(item)
        if (index < 0 || index + by !in items.indices) return false
        moveItem(items, index, index + by)
        return true
    }

    Column(verticalArrangement = Arrangement.spacedBy(NuvioTokens.Space.s6)) {
        var nextTop = 0
        visibleOrder.forEachIndexed { index, item ->
            val slotTop = nextTop.toFloat()
            nextTop += (heights[item] ?: 0) + spacing
            key(item) {
                val isDragging = dragged == item
                val animatedTop by animateFloatAsState(slotTop)
                val focusRequester = remember { FocusRequester() }
                var focused by remember { mutableStateOf(false) }
                val name = title(item)
                val up = stringResource(Res.string.livetv_source_move_up, name)
                val down = stringResource(Res.string.livetv_source_move_down, name)
                Box(
                    Modifier.fillMaxWidth()
                        .onSizeChanged { heights[item] = it.height }
                        .zIndex(if (isDragging) 1f else 0f)
                        .graphicsLayer {
                            translationY = (if (isDragging) dragTop else animatedTop) - slotTop
                            scaleX = if (isDragging) 1.02f else 1f
                            scaleY = scaleX
                            shadowElevation = if (isDragging) elevation else 0f
                            this.shape = shape
                        }
                        .border(if (focused || isDragging) 1.dp else 0.dp,
                            if (focused || isDragging) tokens.colors.accent else Color.Transparent, shape)
                        .semantics {
                            customActions = buildList {
                                if (index > 0) add(CustomAccessibilityAction(up) { moveBy(item, -1) })
                                if (index < visibleOrder.lastIndex) add(CustomAccessibilityAction(down) { moveBy(item, 1) })
                            }
                        }
                        .focusRequester(focusRequester)
                        .onFocusChanged { focused = it.isFocused }
                        .onPreviewKeyEvent { event ->
                            if (event.type != KeyEventType.KeyDown || !event.isAltPressed) false
                            else when (event.key) {
                                Key.DirectionUp -> { moveBy(item, -1); true }
                                Key.DirectionDown -> { moveBy(item, 1); true }
                                else -> false
                            }
                        }
                        .focusable(),
                ) {
                    row(item) {
                        Box(
                            Modifier.size(36.dp)
                                .pointerHoverIcon(moveCursor)
                                .pointerInput(item) {
                                    detectDragGestures(
                                        onDragStart = {
                                            val items = currentOrder
                                            dragOrder = items
                                            dragTop = items.takeWhile { it != item }.sumOf { (heights[it] ?: 0) + currentSpacing }.toFloat()
                                            dragged = item
                                            focusRequester.requestFocus()
                                        },
                                        onDragEnd = { dragged = null },
                                        onDragCancel = { dragged = null },
                                    ) { change, amount ->
                                        change.consume()
                                        val items = dragOrder
                                        val from = items.indexOf(item)
                                        if (from < 0) return@detectDragGestures
                                        val height = heights[item] ?: return@detectDragGestures
                                        val lastTop = items.sumOf { (heights[it] ?: 0) + currentSpacing } - height - currentSpacing
                                        dragTop = (dragTop + amount.y).coerceIn(0f, lastTop.coerceAtLeast(0).toFloat())
                                        // Cross halfway to each next slot, including rows with different heights.
                                        var top = items.take(from).sumOf { (heights[it] ?: 0) + currentSpacing }
                                        var to = from
                                        val step = if (amount.y < 0) -1 else 1
                                        while (amount.y != 0f && to + step in items.indices) {
                                            val stride = (heights[items[to + step]] ?: 0) + currentSpacing
                                            if ((dragTop - top) * step < stride / 2f) break
                                            top += step * stride
                                            to += step
                                        }
                                        moveItem(items, from, to)
                                    }
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Rounded.Menu, stringResource(Res.string.livetv_backup_order_drag_handle, name),
                                tint = tokens.colors.textPrimary, modifier = Modifier.size(NuvioTokens.Icon.sm))
                        }
                    }
                }
            }
        }
    }
}
