// Ported from Nuvio + IPTV for Android TV: livetv/mui/MuiSearch.kt (GPL-3.0-only).
package com.nuvio.app.features.livetv.mui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarViewDay
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import com.nuvio.app.core.ui.NuvioInputField
import com.nuvio.app.core.ui.onDesktopHorizontalWheel
import com.nuvio.app.features.livetv.ui.LiveTvSearchOptionsDialog
import nuvio.composeapp.generated.resources.*
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun MuiSearchTabs(query: String, onQuery: (String) -> Unit, shows: Boolean?, onShows: (Boolean) -> Unit) {
    val input = remember { FocusRequester() }
    var options by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { muiTakeFocus(input) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.widthIn(max = 520.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            NuvioInputField(query, onQuery, placeholder = stringResource(Res.string.livetv_search_hint),
                modifier = Modifier.weight(1f).focusRequester(input))
            MuiTopRound(Icons.Filled.Settings, stringResource(Res.string.livetv_search_options)) { options = true }
        }
        if (shows != null) {
            val scroll = rememberScrollState()
            Row(Modifier.onDesktopHorizontalWheel { scroll.dispatchRawDelta(it) }.horizontalScroll(scroll),
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                MuiPill(stringResource(Res.string.livetv_guide_search_channels), !shows, vector = Icons.Filled.Tv,
                    height = 40.dp, onClick = { onShows(false) })
                MuiPill(stringResource(Res.string.livetv_guide_search_shows), shows, vector = Icons.Filled.CalendarViewDay,
                    height = 40.dp, onClick = { onShows(true) })
            }
        }
    }
    if (options) MuiSearchSettingsPanel { options = false }
}

@Composable
private fun MuiSearchSettingsPanel(onClose: () -> Unit) {
    LiveTvSearchOptionsDialog(onDismiss = onClose)
}
