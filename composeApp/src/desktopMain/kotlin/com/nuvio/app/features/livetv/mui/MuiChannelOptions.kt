// Ported from Nuvio + IPTV for Android TV: livetv/mui/MuiMenus.kt (GPL-3.0-only).
package com.nuvio.app.features.livetv.mui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.runtime.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nuvio.app.features.livetv.data.LiveTvPreferences
import com.nuvio.app.features.livetv.ui.LiveTvViewState
import com.nuvio.app.features.livetv.ui.channelCopyDestinations
import com.nuvio.app.features.livetv.model.LiveChannel
import nuvio.composeapp.generated.resources.*
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun MuiChannelOptions(channel: LiveChannel, onClose: () -> Unit, onMore: () -> Unit, onPast: (() -> Unit)?, onPlay: () -> Unit) {
    val profile = remember(channel.key) { LiveTvPreferences.activeProfile.value }
    val state by LiveTvViewState.list.collectAsStateWithLifecycle()
    var panel by remember(channel.key) { mutableStateOf(ChannelPanel.Options) }
    val back = { panel = ChannelPanel.Options }
    val canCopy = remember(channel.key, state) { channelCopyDestinations(channel, state).isNotEmpty() }
    when (panel) {
        ChannelPanel.Copy -> MuiCopyOne(channel, profile, back, onClose)
        ChannelPanel.Visibility -> MuiChannelVisibility(channel, profile, back, onClose)
        ChannelPanel.Options -> MuiMenu(channel.name, subtitle = channel.sourceName.takeUnless { it.isBlank() }, headerLogo = channel.logo,
            logoName = channel.name, onClose = onClose, items = buildList {
                add(MuiItem(stringResource(Res.string.livetv_tv_guide_watch_channel), icon = Icons.Filled.PlayArrow, onClick = onPlay))
                onPast?.let { add(MuiItem(stringResource(Res.string.mui_past_pill, channel.catchup?.days ?: 1), icon = Icons.Filled.History, onClick = it)) }
                if (canCopy) add(MuiItem(stringResource(Res.string.livetv_action_copy_to_group), icon = Icons.Filled.ContentCopy) { panel = ChannelPanel.Copy })
                add(MuiItem(stringResource(Res.string.livetv_action_hide), icon = Icons.Filled.VisibilityOff) { panel = ChannelPanel.Visibility })
                add(MuiItem(stringResource(Res.string.details_actions_menu_label), icon = Icons.Filled.MoreHoriz, onClick = onMore))
            })
    }
}

private enum class ChannelPanel { Options, Copy, Visibility }
