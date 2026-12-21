// Ported from Nuvio + IPTV for Android TV: sports/SportsGameExtras.kt (GPL-3.0-only).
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
import com.nuvio.app.features.livetv.ui.formatClock

@Composable
internal fun modernGameTabs(ev: SportsEvent, x: GameExtras?, sides: List<Side>, table: Standings?, hideScores: Boolean, use24h: Boolean): List<GameTab> {
    val league = SportsCatalog.league(ev.leagueId)
    return buildList {
        if (league?.id == "mma/ufc" || (!hideScores && ev.standings.isNotEmpty())) {
            val title = stringResource(when (league?.sport) {
                Sport.FIGHTING -> Res.string.iptv_sports_tab_fight_card
                Sport.TENNIS -> Res.string.iptv_sports_tab_matches
                Sport.GOLF -> Res.string.iptv_sports_tab_leaderboard
                else -> Res.string.iptv_sports_tab_results
            })
            add(GameTab(title) {
                if (league?.id == "mma/ufc") MuiFightCard(ev, hideScores)
                else Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    ev.standings.forEach { row -> MatchResult(row) }
                }
            })
        }
        if (!hideScores && x != null && (x.performers.isNotEmpty() || x.standouts.isNotEmpty())) {
            add(GameTab(stringResource(Res.string.sports_roster_top_players)) { SportsTopPlayers(x, sides) })
        }
        if (!hideScores && table != null && x?.table.isNullOrEmpty()) {
            val groups = sides.mapNotNull { table.find(it.team.id)?.first }.distinct()
            if (groups.isNotEmpty()) add(GameTab(stringResource(Res.string.livetv_sports_match_table)) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    groups.forEach { group ->
                        MuiText(group.name, size = 17, strong = true)
                        group.rows.forEach { row ->
                            val summary = table.columns.take(4).mapNotNull { column ->
                                row.values[column.key]?.let { "${column.label} $it" }
                            }.joinToString(" · ").ifBlank { null }
                            MatchResult(Standing(row.pos.toString(), row.name, summary))
                        }
                    }
                }
            })
        }
        if (ev.sessions.isNotEmpty()) {
            add(GameTab(stringResource(Res.string.msp_tab_info)) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    ev.sessions.forEach { session ->
                        MuiText(session.label + " · " + formatClock(session.startMs, use24h), size = 17, strong = true)
                    }
                }
            })
        }
    }
}

@Composable
internal fun MatchResult(result: Standing) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Mui.Raised).padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        MuiText(result.pos, size = 13, color = Mui.Dim)
        MuiText(result.name, size = 16, modifier = Modifier.weight(1f))
        result.detail?.let { MuiText(it, size = 14, color = Mui.Dim) }
    }
}
