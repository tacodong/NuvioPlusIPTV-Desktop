package com.nuvio.app.features.livetv.ui.sports

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.nuvio.app.core.ui.nuvio
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

private val LocalGameFocus = staticCompositionLocalOf<GameFocus?> { null }

private class GameFocus(val save: (String) -> Unit) {
    val controls = mutableStateMapOf<String, FocusRequester>()
}

/** Retained by the navigation entry, even when a player or league page unmounts the game. */
@Composable
internal fun GamePageFocus(active: Boolean, content: @Composable () -> Unit) {
    var saved by rememberSaveable { mutableStateOf<String?>(null) }
    val page = remember { GameFocus { saved = it } }
    LaunchedEffect(active) {
        if (active) {
            val target = saved ?: return@LaunchedEffect
            val requester = withTimeoutOrNull(350) {
                snapshotFlow { page.controls[target] }.filterNotNull().first()
            } ?: page.controls["back"]
            requester?.requestFocus()
        }
    }
    CompositionLocalProvider(LocalGameFocus provides page, content = content)
}

internal class GameControl(private val requester: FocusRequester?, val modifier: Modifier, val focused: Boolean) {
    fun requestFocus() { requester?.requestFocus() }
}

/** As in DesktopTvGuide's GuideTile: keep normal Compose Tab order, and focus on mouse activation. */
@Composable
internal fun rememberGameControl(key: String, focusRequester: FocusRequester? = null): GameControl {
    val page = LocalGameFocus.current
    val requester = focusRequester ?: if (page != null) remember { FocusRequester() } else null
    if (page != null && requester != null) {
        DisposableEffect(page, key, requester) {
            page.controls[key] = requester
            onDispose { if (page.controls[key] === requester) page.controls.remove(key) }
        }
    }
    if (requester == null) return GameControl(null, Modifier, false)
    var focused by remember { mutableStateOf(false) }
    return GameControl(requester, Modifier.focusRequester(requester).onFocusChanged {
        focused = it.isFocused
        if (focused) page?.save?.invoke(key)
    }, focused)
}

@Composable
internal fun GameTabs(tabs: List<GameTab>, tab: GameTab, onTab: (String) -> Unit) {
    val requesters = remember(tabs.map { it.title }) { tabs.associate { it.title to FocusRequester() } }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    GamePillRow(tag = "desktop-game-tabs", spacing = 7.dp, verticalPadding = 2.dp) {
        tabs.forEachIndexed { index, item ->
            key(item.title) {
                val control = rememberGameControl("tab:${item.title}", requesters.getValue(item.title))
                GameTabButton(item.title, item.title == tab.title, control.modifier
                    .semantics { selected = item.title == tab.title }
                    .onPreviewKeyEvent { event ->
                        val direction = when (event.key) {
                            Key.DirectionLeft -> if (rtl) 1 else -1
                            Key.DirectionRight -> if (rtl) -1 else 1
                            else -> return@onPreviewKeyEvent false
                        }
                        if (event.type == KeyEventType.KeyDown) {
                            tabs.getOrNull(index + direction)?.let { next ->
                                requesters.getValue(next.title).requestFocus()
                                onTab(next.title)
                            }
                        }
                        true
                    }) {
                    control.requestFocus()
                    onTab(item.title)
                }
            }
        }
    }
}

/** These are small, finite rows: compose all pills so keyboard focus can bring each into view. */
@Composable
internal fun GamePillRow(tag: String, spacing: Dp, verticalPadding: Dp, content: @Composable RowScope.() -> Unit) {
    val scroll = rememberScrollState()
    val hover = remember { MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val background = MaterialTheme.nuvio.colors.background
    Box(Modifier.fillMaxWidth().testTag(tag).hoverable(hover).focusGroup()) {
        Row(Modifier.horizontalScroll(scroll).padding(horizontal = 6.dp, vertical = verticalPadding),
            horizontalArrangement = Arrangement.spacedBy(spacing), verticalAlignment = Alignment.CenterVertically, content = content)
        if (scroll.canScrollBackward) OverflowEdge(scroll, false, hovered, background, rtl, Modifier.align(Alignment.CenterStart))
        if (scroll.canScrollForward) OverflowEdge(scroll, true, hovered, background, rtl, Modifier.align(Alignment.CenterEnd))
    }
}

@Composable
private fun OverflowEdge(scroll: ScrollState, forward: Boolean, hovered: Boolean, background: Color, rtl: Boolean, modifier: Modifier) {
    val scope = rememberCoroutineScope()
    val edgeOnRight = forward != rtl
    Box(modifier.width(if (hovered) 40.dp else 20.dp).height(32.dp)
        .background(Brush.horizontalGradient(if (edgeOnRight) listOf(Color.Transparent, background) else listOf(background, Color.Transparent))),
        contentAlignment = if (forward) Alignment.CenterEnd else Alignment.CenterStart) {
        if (hovered) {
            Box(Modifier.size(28.dp).clip(CircleShape).background(MaterialTheme.nuvio.colors.surfaceElevated)
                .focusProperties { canFocus = false }
                .clickable(role = Role.Button, onClickLabel = if (forward) "Scroll forward" else "Scroll back") {
                    scope.launch { scroll.animateScrollBy(scroll.viewportSize * if (forward) .8f else -.8f) }
                }, contentAlignment = Alignment.Center) {
                DesktopLine(if (edgeOnRight) "›" else "‹", 19)
            }
        }
    }
}
