// Ported from Nuvio + IPTV for Android TV: livetv/mui/MuiGearPanel.kt (GPL-3.0-only).
package com.nuvio.app.features.livetv.mui

import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.input.key.*
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nuvio.app.core.ui.NuvioDesktopVerticalScrollbar
import com.nuvio.app.core.ui.PlatformBackHandler
import nuvio.composeapp.generated.resources.*
import org.jetbrains.compose.resources.stringResource

/**
 * The shell of a settings panel: a drawer on the right with a title, a close button and a scrolling body. Escape goes
 * [onBack] first (a page inside the panel); the close button and a click on the dimmed page close it.
 */
@Composable
internal fun MuiSidePanel(
    title: String, subtitle: String?, onClose: () -> Unit, width: Dp = 628.dp, onBack: () -> Unit = onClose,
    /** What takes the highlight when the panel opens. Null: the close button. */
    first: FocusRequester? = null, body: LazyListScope.() -> Unit,
) {
    PlatformBackHandler(enabled = true, onBack = onBack)
    MuiReturnFocusOnClose()
    val scroll = rememberLazyListState()
    val close = remember { FocusRequester() }
    LaunchedEffect(Unit) { muiTakeFocus(first ?: close) }
    Box(Modifier.fillMaxSize().muiInput().background(Mui.Scrim).muiClickOutside(onClose).onPreviewKeyEvent {
        if (it.key == Key.Escape && it.type == KeyEventType.KeyDown) { onBack(); true } else false
    }) {
        Column(Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(width).background(Mui.Panel).muiSolid()
            .focusProperties { onExit = { cancelFocusChange() } }.focusGroup().padding(horizontal = 22.dp, vertical = 28.dp)) {
            Row(Modifier.padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    MuiText(title, size = 22)
                    subtitle?.let { MuiText(it, size = 16, color = Mui.Dim, modifier = Modifier.padding(top = 2.dp)) }
                }
                MuiFocusBox(Modifier.size(46.dp), shape = CircleShape, scale = 1f, requester = close, onClick = onClose) { _ ->
                    Box(Modifier.fillMaxSize().clip(CircleShape).background(Mui.Raised), contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.Close, stringResource(Res.string.action_close), tint = Mui.Text, modifier = Modifier.size(20.dp))
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            Box(Modifier.weight(1f).fillMaxWidth()) {
                // Room at the top for the first row's focus ring, which is drawn outside its tile.
                LazyColumn(state = scroll, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp), content = body)
                NuvioDesktopVerticalScrollbar(scroll, Modifier.align(Alignment.CenterEnd).offset(x = 14.dp).fillMaxHeight())
            }
        }
    }
}

/** A square tile: an icon, a name and its state ("On", "Recording"). The accent shows when it is switched on. */
@Composable
internal fun MuiGearTile(
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    value: String? = null,
    active: Boolean = false,
    requester: FocusRequester? = null,
    onClick: () -> Unit,
) {
    MuiFocusBox(modifier, shape = RoundedCornerShape(18.dp), scale = 1f, requester = requester, fill = Mui.Focus, onClick = onClick) { _ ->
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Mui.Raised.copy(alpha = 0.7f)).padding(vertical = 16.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(icon, null, tint = if (active) Mui.accent else Mui.Text, modifier = Modifier.size(30.dp))
            MuiText(label, size = 16, weight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
            MuiText(value ?: " ", size = 13, color = if (active) Mui.accent else Mui.Dim)
        }
    }
}

/** A wide rounded button with an icon, for the two-column list under the tiles. */
@Composable
internal fun MuiGearButton(
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    hint: String? = null,
    onClick: () -> Unit,
) {
    MuiFocusBox(modifier, shape = RoundedCornerShape(16.dp), scale = 1f, ring = false, fill = Mui.Focus, onClick = onClick) { focused ->
        val accent = Mui.accent
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Mui.Raised.copy(alpha = 0.7f))
                .drawBehind {
                    // The cursor, like a focused channel in the channel list: a bold accent bar at the row's left edge.
                    if (focused) {
                        drawRoundRect(
                            accent, Offset(0f, size.height * 0.18f), Size(5.dp.toPx(), size.height * 0.64f),
                            androidx.compose.ui.geometry.CornerRadius(2.5.dp.toPx(), 2.5.dp.toPx()),
                        )
                    }
                }
                .padding(horizontal = 14.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, null, tint = Mui.accent, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                MuiText(label, size = 16, weight = FontWeight.SemiBold)
                if (hint != null) MuiText(hint, size = 12, color = Mui.Dim)
            }
        }
    }
}

/** Lays [buttons] out in two columns. */
@Composable
internal fun MuiGearGrid(buttons: List<@Composable (Modifier) -> Unit>) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        buttons.chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                pair.forEach { b -> b(Modifier.weight(1f)) }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}
