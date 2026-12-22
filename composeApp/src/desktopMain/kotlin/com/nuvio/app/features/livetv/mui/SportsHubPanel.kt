// Ported from Nuvio + IPTV for Android TV: livetv/sports/SportsHubPanel.kt (GPL-3.0-only).
package com.nuvio.app.features.livetv.mui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nuvio.app.core.ui.*
import com.nuvio.app.features.livetv.sports.*
import com.nuvio.app.features.livetv.ui.sports.*
import kotlinx.coroutines.launch
import nuvio.composeapp.generated.resources.*
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun NextMatchDayNote(text: String, sub: String) {
    Column(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        MuiText(text, size = 18, strong = true)
        if (sub.isNotBlank()) MuiText(sub, size = 15, color = Mui.Dim)
    }
}

@Composable
internal fun ChannelsList(channels: List<ChannelMatch>, onPlay: (ChannelMatch) -> Unit, onMenu: (ChannelMatch) -> Unit) {
    val ordered = remember(channels) { channels.sortedByDescending { it.score } }
    ordered.take(3).forEach { match ->
        MuiFocusBox(Modifier.fillMaxWidth(), scale = 1f, onClick = { onPlay(match) }, onLong = { onMenu(match) }) {
            Row(Modifier.fillMaxWidth().padding(5.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MuiLogo(match.channel.logo, 26.dp, name = match.channel.name)
                MuiText(shortChannelName(match.channel.name), size = 15, maxLines = 1)
            }
        }
    }
    if (ordered.size > 3) MuiText(stringResource(Res.string.iptv_sports_network_plus_more, ordered.size - 3), size = 14, color = Mui.Dim)
}
