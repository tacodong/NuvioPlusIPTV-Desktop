// Ported from Nuvio + IPTV for Android TV: mui/MuiHighlights.kt (GPL-3.0-only).
package com.nuvio.app.features.livetv.mui

import androidx.compose.runtime.Composable
import com.nuvio.app.features.livetv.sports.ChannelMatch
import com.nuvio.app.features.livetv.sports.MatchReason
import com.nuvio.app.features.livetv.sports.VideoKind
import com.nuvio.app.features.livetv.sports.videoKindText

@Composable
internal fun HighlightsRow(match: ChannelMatch, safeLabel: String?, onPlay: () -> Unit) {
    val kind = (match.how as? MatchReason.Video)?.kind
    val tag = kind?.let { videoKindText(it) } ?: match.channel.sourceName
    val color = if (kind == VideoKind.FULL_GAME || kind == VideoKind.REPLAY) Mui.accent else Mui.Dim
    ChannelPlayRow(match, tag, color, requester = null, title = safeLabel ?: match.channel.name, showLogo = safeLabel == null, onClick = onPlay)
}
