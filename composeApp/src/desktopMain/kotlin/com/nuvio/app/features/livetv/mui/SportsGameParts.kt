// Ported from Nuvio + IPTV for Android TV: sports/SportsGameParts.kt (GPL-3.0-only).
package com.nuvio.app.features.livetv.mui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import coil3.compose.AsyncImage
import com.nuvio.app.core.ui.*
import com.nuvio.app.features.livetv.sports.*
import com.nuvio.app.features.livetv.ui.sports.*
import nuvio.composeapp.generated.resources.*
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun GamesStrip(games: List<SportsEvent>, openId: String, hideScores: Boolean, use24h: Boolean, onPick: (SportsEvent) -> Unit) {
    GameHorizontalRow {
        games.forEach { ev ->
            val league = SportsCatalog.league(ev.leagueId)
            val sides = ev.ordered(league?.sport ?: Sport.OTHER)
            MuiFocusBox(Modifier.width(182.dp), scale = 1f, onClick = { onPick(ev) }) { focused ->
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                    .background(if (focused || ev.id == openId) Mui.Focus else Mui.Raised)
                    .padding(horizontal = 9.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        MuiText(league?.short.orEmpty(), size = 10, color = Mui.Dim, modifier = Modifier.weight(1f))
                        val status = if (hideScores && ev.state == GameState.LIVE) stringResource(Res.string.livetv_sports_live)
                            else if (hideScores && ev.state == GameState.POST) stringResource(Res.string.livetv_sports_final)
                            else cornerStatus(ev, use24h, hideScores)
                        MuiText(status, size = 10, color = if (ev.state == GameState.LIVE) Mui.Live else Mui.Dim, maxLines = 1)
                    }
                    if (sides.size == 2) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        StripCrest(sides[0].team)
                        MuiText(sides[0].team.abbr, size = 11, strong = true)
                        MuiText(if (!hideScores && ev.hasScore) "${sides[0].score}–${sides[1].score}" else stringResource(Res.string.modern_game_versus), size = 11, strong = true)
                        MuiText(sides[1].team.abbr, size = 11, strong = true)
                        StripCrest(sides[1].team)
                    } else MuiText(safeGameTitle(ev, hideScores), size = 11, strong = true, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun StripCrest(team: TeamInfo) {
    if (LocalGameArtwork.current) MuiTeamLogo(team, 16.dp) else MuiLogo(null, 16.dp, name = team.abbr)
}
