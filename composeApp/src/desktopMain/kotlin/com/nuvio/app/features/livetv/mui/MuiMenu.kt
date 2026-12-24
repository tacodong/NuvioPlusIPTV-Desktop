@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class, androidx.compose.ui.ExperimentalComposeUiApi::class)

// Ported from Nuvio + IPTV for Android TV: livetv/mui/MuiMenus.kt (GPL-3.0-only).
package com.nuvio.app.features.livetv.mui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nuvio.app.core.ui.PlatformBackHandler
import kotlinx.coroutines.delay
import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.action_ok
import nuvio.composeapp.generated.resources.mui7_already_first
import nuvio.composeapp.generated.resources.mui7_already_last
import nuvio.composeapp.generated.resources.mui_cancel
import nuvio.composeapp.generated.resources.mui_done
import org.jetbrains.compose.resources.stringResource

/** One line in a drawer menu. */
internal class MuiItem(
    val label: String,
    val hint: String? = null,
    val logo: String? = null,
    val danger: Boolean = false,
    val selected: Boolean = false,
    /** A heading inside the list: plain text, never focused. */
    val header: Boolean = false,
    val icon: ImageVector? = null,
    /** A round country flag (assets/flags file name) shown to the left of the label; "" = a globe. */
    val flag: String? = null,
    val onClick: () -> Unit = {},
)

/**
 * A drawer that slides over the right side (no animation: it just appears), holds the focus
 * until closed, and closes with Back.
 */
@Composable
internal fun MuiMenu(
    title: String,
    subtitle: String? = null,
    items: List<MuiItem>,
    onClose: () -> Unit,
    wide: Boolean = false,
    focusIndex: Int = 0,
    header: (@Composable () -> Unit)? = null,
    headerLogo: String? = null,
    /** Shows the logo tile (with initials) in the header even when the channel has no logo. */
    logoName: String? = null,
    top: (@Composable () -> Unit)? = null,
    /** Changing it puts the highlight on [focusIndex] again (a list that has just been worked out). */
    focusKey: Any? = null,
    /** Left / Right anywhere in the menu (tick lists: none / all). Null: Left and Right do nothing. */
    onLeft: (() -> Unit)? = null,
    onRight: (() -> Unit)? = null,
) {
    PlatformBackHandler(enabled = true, onBack = onClose)
    MuiReturnFocusOnClose()
    val first = remember { FocusRequester() }
    // The first item that can take the highlight, from [focusIndex] on (a heading never can).
    val startAt = (focusIndex.coerceAtLeast(0) until items.size).firstOrNull { !items[it].header }
        ?: items.indexOfFirst { !it.header }.coerceAtLeast(0)
    val listState = androidx.compose.foundation.lazy.rememberLazyListState(
        initialFirstVisibleItemIndex = (startAt - 3).coerceAtLeast(0)
    )
    // Runs again when a list that was still loading arrives (Assign EPG, Change logo), or when [focusKey] changes.
    LaunchedEffect(items.any { !it.header }, focusKey) {
        if (items.none { !it.header }) return@LaunchedEffect
        // On a slow TV the list is not on screen after 40 ms: keep trying until the highlight is really in the menu.
        delay(40)
        // The item to land on may be further down than the list shows: bring it into view first.
        if (listState.layoutInfo.visibleItemsInfo.none { it.index == startAt }) {
            runCatching { listState.scrollToItem((startAt - 3).coerceAtLeast(0)) }
        }
        repeat(40) {
            if (runCatching { first.requestFocus() }.getOrDefault(false)) return@LaunchedEffect
            delay(50)
        }
    }
    MuiScale {
    val sideKeys = if (onLeft == null && onRight == null) Modifier else Modifier.onPreviewKeyEvent { e ->
        val left = e.key == Key.DirectionLeft
        val right = e.key == Key.DirectionRight
        if (!left && !right) return@onPreviewKeyEvent false
        if (e.type == KeyEventType.KeyDown) {
            if (left) onLeft?.invoke() else onRight?.invoke()
        }
        true
    }
    Box(Modifier.fillMaxSize().background(Mui.Scrim).muiClickOutside(onClose).then(sideKeys).muiOwnsRemote(onClose)) {
        Column(
            Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(if (wide) 610.dp else 420.dp)
                .muiSolid().background(Mui.Panel).padding(horizontal = 22.dp, vertical = 30.dp)
                .focusProperties { exit = { FocusRequester.Cancel } }
                .focusGroup()
        ) {
            if (top != null) { top(); Spacer(Modifier.height(14.dp)) }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 6.dp)) {
                if (headerLogo != null || logoName != null) {
                    MuiLogo(headerLogo, 48.dp, name = logoName ?: title)
                    Spacer(Modifier.width(18.dp))
                }
                Column(Modifier.weight(1f)) {
                    MuiText(title, size = 22, weight = FontWeight.SemiBold)
                    if (subtitle != null) MuiText(subtitle, size = 16, color = Mui.Dim, modifier = Modifier.padding(top = 2.dp))
                }
                MuiFocusBox(Modifier.size(46.dp), shape = CircleShape, scale = 1f, onClick = onClose) { focused ->
                    Box(
                        Modifier.fillMaxSize().clip(CircleShape).background(Mui.Raised),
                        contentAlignment = Alignment.Center,
                    ) { Icon(Icons.Filled.Close, null, tint = Mui.Text, modifier = Modifier.size(20.dp)) }
                }
            }
            Spacer(Modifier.height(18.dp))
            header?.invoke()
            LazyColumn(state = listState, verticalArrangement = Arrangement.spacedBy(0.dp)) {
                itemsIndexed(items) { i, it ->
                    if (it.header) {
                        // A section title: a highlighted chip (accent tint, vector icon, larger white text).
                        Row(
                            Modifier.padding(top = 16.dp, bottom = 6.dp).clip(RoundedCornerShape(50))
                                .background(Mui.accent.copy(alpha = 0.18f))
                                .padding(start = if (it.icon != null) 12.dp else 18.dp, end = 20.dp, top = 8.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (it.flag != null) {
                                if (it.flag.isEmpty()) MuiGlobe(24.dp) else MuiFlag(it.flag, 24.dp)
                                Spacer(Modifier.width(10.dp))
                            } else if (it.icon != null) {
                                Icon(it.icon, null, tint = Mui.accent, modifier = Modifier.size(22.dp))
                                Spacer(Modifier.width(10.dp))
                            }
                            MuiText(it.label, size = 19, color = Mui.Text, weight = FontWeight.Bold)
                        }
                        return@itemsIndexed
                    }
                    val shape = RoundedCornerShape(14.dp)
                    MuiFocusBox(
                        Modifier.fillMaxWidth(),
                        shape = shape, ring = false,
                        scale = 1f, fill = Mui.Raised,
                        requester = if (i == startAt) first else null,
                        onClick = it.onClick,
                    ) { focused ->
                        Row(
                            // Keep the outline inside the row so the list cannot clip it at either end.
                            Modifier.fillMaxWidth().clip(shape)
                                .then(if (focused) Modifier.border(2.5.dp, Mui.accent, shape) else Modifier)
                                .padding(horizontal = 18.dp, vertical = 13.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (it.flag != null) {
                                if (it.flag.isEmpty()) MuiGlobe(30.dp) else MuiFlag(it.flag, 30.dp)
                                Spacer(Modifier.width(14.dp))
                            } else if (it.logo != null) {
                                MuiLogo(it.logo, 38.dp, name = it.label)
                                Spacer(Modifier.width(14.dp))
                            } else if (it.icon != null) {
                                // Icons follow the Appearance accent, the text stays white.
                                Icon(it.icon, null, tint = if (it.danger) Mui.Live else Mui.accent, modifier = Modifier.size(22.dp))
                                Spacer(Modifier.width(20.dp))
                            }
                            Column(Modifier.weight(1f)) {
                                MuiText(it.label, size = 19, weight = FontWeight.SemiBold,
                                    color = if (it.danger) Mui.Live else Mui.Text)
                                if (it.hint != null) MuiText(it.hint, size = 14, color = Mui.Dim)
                            }
                            if (it.selected) Icon(Icons.Filled.Check, null, tint = Mui.accent, modifier = Modifier.size(20.dp))
                        }
                    }
                }
            }
        }
    }
    }
}

/** "Move left / right": the order of the sports in the top bar, of the leagues in My Sports. The drawer stays open while you move. */
@Composable
internal fun MuiReorderMenu(
    title: String,
    subtitle: String,
    backLabel: String,
    forwardLabel: String,
    canBack: Boolean,
    canForward: Boolean,
    onMove: (Int) -> Unit,
    onClose: () -> Unit,
    /** More choices between the moves and "Done" (for the top bar: remove this sport). */
    extra: List<MuiItem> = emptyList(),
) {
    MuiMenu(
        title = title, subtitle = subtitle, onClose = onClose,
        items = buildList {
            add(MuiItem(backLabel, hint = if (canBack) null else stringResource(Res.string.mui7_already_first), icon = Icons.Filled.ChevronLeft) { if (canBack) onMove(-1) })
            add(MuiItem(forwardLabel, hint = if (canForward) null else stringResource(Res.string.mui7_already_last), icon = Icons.Filled.ChevronRight) { if (canForward) onMove(1) })
            addAll(extra)
            add(MuiItem(stringResource(Res.string.mui_done), icon = Icons.Filled.Check) { onClose() })
        },
    )
}

/** A text box (rename, channel number, PIN, search). OK / the keyboard's Done confirms; Back cancels. */
@Composable
internal fun MuiTextPrompt(
    title: String,
    initial: String,
    onDone: (String) -> Unit,
    onClose: () -> Unit,
    hint: String? = null,
    numeric: Boolean = false,
    secret: Boolean = false,
) {
    PlatformBackHandler(enabled = true, onBack = onClose)
    MuiReturnFocusOnClose()
    var text by remember { mutableStateOf(initial) }
    val field = remember { FocusRequester() }
    LaunchedEffect(Unit) { muiTakeFocus(field) }
    MuiScale {
    Box(Modifier.fillMaxSize().background(Mui.Scrim).muiClickOutside(onClose).muiOwnsRemote(onClose), contentAlignment = Alignment.Center) {
        Column(
            Modifier.width(520.dp).muiSolid().clip(RoundedCornerShape(22.dp)).background(Mui.Panel).padding(28.dp)
                .focusProperties { exit = { FocusRequester.Cancel } }
                .focusGroup()
        ) {
            MuiText(title, size = 22, weight = FontWeight.Bold)
            if (hint != null) MuiText(hint, size = 13, color = Mui.Dim, modifier = Modifier.padding(top = 4.dp))
            Spacer(Modifier.height(16.dp))
            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Mui.Card).padding(16.dp)) {
                BasicTextField(
                    value = text,
                    onValueChange = { text = it },
                    singleLine = true,
                    textStyle = TextStyle(color = Color.White, fontSize = 20.sp),
                    cursorBrush = SolidColor(Color.White),
                    visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = if (numeric) KeyboardType.NumberPassword else KeyboardType.Text,
                        imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(onDone = { onDone(text) }),
                    modifier = Modifier.fillMaxWidth().focusRequester(field),
                )
            }
            Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                MuiPill(stringResource(Res.string.action_ok), selected = true, onClick = { onDone(text) })
                MuiPill(stringResource(Res.string.mui_cancel), selected = false, onClick = onClose)
            }
        }
    }
    }
}
