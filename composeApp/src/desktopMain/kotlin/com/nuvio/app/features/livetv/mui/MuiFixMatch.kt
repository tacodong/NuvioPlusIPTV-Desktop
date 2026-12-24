// Ported from Nuvio + IPTV for Android TV: mui/MuiFixMatch.kt (GPL-3.0-only).
package com.nuvio.app.features.livetv.mui

import androidx.compose.runtime.Composable
import com.nuvio.app.features.livetv.ui.sports.SportsGameFixOption
import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.action_cancel
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun MuiFixMatchPanel(title: String, subtitle: String?, options: List<SportsGameFixOption>, onClose: () -> Unit) {
    val cancel = stringResource(Res.string.action_cancel)
    MuiMenu(title, subtitle, options.filter { it.enabled }.map { MuiItem(it.label, hint = it.hint, onClick = it.onClick) } +
        MuiItem(cancel, onClick = onClose), onClose, wide = true)
}
