// Ported from Nuvio + IPTV for Android TV: mui/MuiGamePanel.kt (GPL-3.0-only).
package com.nuvio.app.features.livetv.mui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp

@Composable
internal fun BoxScope.MuiGamePanelCard(content: @Composable BoxScope.() -> Unit) {
    Box(Modifier.fillMaxHeight().width(730.dp)
        .clip(RoundedCornerShape(topStart = 26.dp, bottomStart = 26.dp)).background(Mui.Card), content = content)
}
