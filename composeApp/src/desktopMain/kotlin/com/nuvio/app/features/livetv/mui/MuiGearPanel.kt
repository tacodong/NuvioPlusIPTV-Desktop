// Ported from Nuvio + IPTV for Android TV: livetv/mui/MuiGearPanel.kt (GPL-3.0-only).
package com.nuvio.app.features.livetv.mui

import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.input.key.*
import androidx.compose.ui.unit.dp
import com.nuvio.app.core.ui.NuvioDesktopVerticalScrollbar
import com.nuvio.app.core.ui.PlatformBackHandler
import nuvio.composeapp.generated.resources.*
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun MuiSidePanel(title: String, subtitle: String?, onClose: () -> Unit, body: LazyListScope.() -> Unit) {
    PlatformBackHandler(enabled = true, onBack = onClose)
    MuiReturnFocusOnClose()
    val scroll = rememberLazyListState()
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { muiTakeFocus(first) }
    Box(Modifier.fillMaxSize().muiInput().background(Mui.Scrim).muiClickOutside(onClose).onPreviewKeyEvent {
        if (it.key == Key.Escape && it.type == KeyEventType.KeyDown) { onClose(); true } else false
    }) {
        Column(Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(628.dp).background(Mui.Panel).muiSolid()
            .focusProperties { onExit = { cancelFocusChange() } }.focusGroup().padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    MuiText(title, size = 22, strong = true)
                    subtitle?.let { MuiText(it, size = 16, color = Mui.Dim) }
                }
                MuiTopRound(Icons.Filled.Close, stringResource(Res.string.action_close), requester = first, onClick = onClose)
            }
            Spacer(Modifier.height(12.dp))
            Box(Modifier.weight(1f).fillMaxWidth()) {
                LazyColumn(state = scroll, modifier = Modifier.fillMaxSize().padding(end = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp), content = body)
                NuvioDesktopVerticalScrollbar(scroll, Modifier.align(Alignment.CenterEnd).fillMaxHeight())
            }
        }
    }
}
