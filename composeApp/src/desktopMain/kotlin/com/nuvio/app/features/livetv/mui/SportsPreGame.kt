// Ported from Nuvio + IPTV for Android TV: sports/SportsPreGame.kt (GPL-3.0-only).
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

internal data class PreGameTeam(val place: Int?, val form: String?, val win: Double?) {
    val isEmpty: Boolean get() = place == null && form.isNullOrEmpty() && win == null
}

/** Each side's numbers before [ev] starts, from the league table and the game's extras. */
internal fun preGameTeams(ev: SportsEvent, sides: List<Side>, table: Standings?, x: GameExtras?): Map<String, PreGameTeam> =
    sides.associate { s ->
        val row = table?.find(s.team.id)?.second
        val form = x?.form?.firstOrNull { it.teamId == s.team.id || it.team.equals(s.team.name, true) }
            ?.results?.joinToString("") { it.take(1) }
            ?: row?.form
        val win = if (s.home) x?.homeWin else x?.awayWin
        s.team.id to PreGameTeam(row?.pos, form?.takeLast(5)?.uppercase(), win)
    }
