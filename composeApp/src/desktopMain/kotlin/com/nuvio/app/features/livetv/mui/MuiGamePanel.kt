// Ported from Nuvio + IPTV for Android TV: mui/MuiGamePage.kt (GPL-3.0-only).
package com.nuvio.app.features.livetv.mui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

@Composable
internal fun MuiGameDrawer(active: Boolean, onBack: () -> Unit, onOutside: () -> Unit, content: @Composable BoxScope.() -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize().muiInput().onPreviewKeyEvent {
        if (active && it.key == Key.Escape && it.type == KeyEventType.KeyDown) { onBack(); true } else false
    }) {
        val width = if (maxWidth * LocalMuiK.current < 900.dp) maxWidth else minOf(maxWidth, 730.dp)
        val veilWidth = maxWidth - width
        if (veilWidth > 0.dp) Box(Modifier.width(veilWidth).fillMaxHeight().background(Mui.Veil)
            .testTag("desktop-game-veil").clickable(enabled = active, interactionSource = null, indication = null, onClick = onOutside))
        Box(Modifier.align(Alignment.CenterEnd).width(width).fillMaxHeight()
            .clip(RoundedCornerShape(topStart = 26.dp, bottomStart = 26.dp)).background(Mui.Card)
            .testTag("desktop-game-drawer")
            .focusProperties { exit = { FocusRequester.Cancel } }.focusGroup()
            // Give blank space in the drawer a hit target without consuming its children’s input.
            .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } }, content = content)
    }
}
