// Ported from Nuvio + IPTV for Android TV: livetv/mui/MuiCategoryOptions.kt (GPL-3.0-only).
package com.nuvio.app.features.livetv.mui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.runtime.Composable
import com.nuvio.app.features.livetv.model.ChannelGroup
import nuvio.composeapp.generated.resources.*
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun MuiCategoryOptions(group: ChannelGroup, onClose: () -> Unit, onManage: () -> Unit, onFavorites: (() -> Unit)?) {
    MuiMenu(group.title, onClose = onClose, items = buildList {
        onFavorites?.let { add(MuiItem(stringResource(Res.string.iptv_guide_pick_favorites), icon = Icons.Filled.StarBorder, onClick = it)) }
        add(MuiItem(stringResource(Res.string.mui_options), icon = Icons.Filled.MoreHoriz, onClick = onManage))
    })
}
