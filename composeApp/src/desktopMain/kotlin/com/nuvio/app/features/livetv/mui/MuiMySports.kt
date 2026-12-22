// Ported from Nuvio + IPTV for Android TV: livetv/mui/MuiMySports.kt (GPL-3.0-only).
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

import java.util.Locale
import com.nuvio.app.features.livetv.model.LiveChannel
import com.nuvio.app.features.livetv.data.NowNext

internal val SPOTLIGHT_H: Dp = 160.dp

@Composable
internal fun MuiMySpotlight(
    ev: SportsEvent,
    follows: SportsFollows,
    matches: Map<String, List<ChannelMatch>>,
    use24h: Boolean,
    hideScores: Boolean,
    modifier: Modifier = Modifier,
) {
    val league = SportsCatalog.league(ev.leagueId)
    val table = rememberSpotlightTable(league, hideScores)
    Row(modifier.fillMaxWidth().height(SPOTLIGHT_H), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
        SpotlightCard(ev, league, matches[ev.id].orEmpty(), use24h, hideScores, Modifier.weight(1f).fillMaxHeight())
        table?.let { SpotlightTable(ev, it, follows, Modifier.width(360.dp).fillMaxHeight()) }
    }
}

/** A new league starts with an empty table. Never pair its artwork with the previous standings. */
@Composable
internal fun rememberSpotlightTable(
    league: com.nuvio.app.features.livetv.sports.League?, hideScores: Boolean,
): Standings? {
    if (hideScores || league == null) return null
    val fixture = LocalSportsHubFixture.current
    if (fixture != null) return fixture.standings[league.id]
    return androidx.compose.runtime.key(league.id) {
        produceState<Standings?>(null, league.id) {
            if (SportsRepository.mayHaveTable(league)) {
                value = runCatching { SportsRepository.standings(league.id) }.getOrNull()
            }
        }.value
    }
}

@Composable
private fun SpotlightCard(
    ev: SportsEvent, league: com.nuvio.app.features.livetv.sports.League?, channels: List<ChannelMatch>,
    use24h: Boolean, hideScores: Boolean, modifier: Modifier,
) {
    val sport = league?.sport ?: Sport.OTHER
    val sides = ev.ordered(sport)
    val two = sides.size == 2 && sport != Sport.TENNIS
    val c1 = if (two) { if (LocalSportsArtwork.current) rememberTeamPaint(sides[0].team) else teamColor(sides[0].team) } else officialLeagueColor(league)
    val c2 = if (two) { if (LocalSportsArtwork.current) rememberTeamPaint(sides[1].team) else teamColor(sides[1].team) } else companion(officialLeagueColor(league))
    // Scorers: the scoring plays of the game the highlight settled on.
    val plays = if (!LocalSportsArtwork.current || hideScores || ev.state == GameState.PRE) emptyList() else key(ev.id) {
        produceState(emptyList<ScoringPlay>(), ev.state, ev.status) {
            kotlinx.coroutines.delay(250)
            value = SportsRepository.scoringPlays(ev)
        }.value
    }
    // One line across: both crests and the score on the left, the game's details beside them.
    Row(
        modifier.clip(RoundedCornerShape(20.dp)).matchGradient(c1, c2).padding(horizontal = 24.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        if (two) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                if (LocalSportsArtwork.current) MuiTeamLogo(sides[0].team, 66.dp) else LocalSportsCrest.current?.invoke(sides[0].team, 66.dp)
                MuiText(if (ev.hasScore && !hideScores) "${sides[0].score} – ${sides[1].score}" else "vs", size = 38, weight = FontWeight.Black)
                if (LocalSportsArtwork.current) MuiTeamLogo(sides[1].team, 66.dp) else LocalSportsCrest.current?.invoke(sides[1].team, 66.dp)
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                val status = when (ev.state) {
                    GameState.LIVE -> listOf(stringResource(Res.string.mpb_live).uppercase(Locale.getDefault()), ev.status.takeUnless { hideScores }).filter { !it.isNullOrBlank() }.joinToString(" · ")
                    GameState.PRE -> startLabel(ev, use24h)
                    else -> cornerStatus(ev, use24h, hideScores).uppercase(Locale.getDefault())
                }
                if (ev.state == GameState.LIVE) MuiLiveTag(text = status) else SpotlightChip(status)
                league?.let { SpotlightChip(it.name) }
            }
            val title = if (sides.size == 2) "${sides[0].team.name} ${if (sport.homeFirst) "vs" else "at"} ${sides[1].team.name}" else ev.title
            MuiText(title, size = 22, strong = true, maxLines = if (two) 1 else 2)
            if (plays.isNotEmpty()) {
                val line = plays.asReversed().take(4).joinToString(" · ") { p -> listOfNotNull(p.text.takeIf { it.isNotBlank() }, p.clock.takeIf { it.isNotBlank() }).joinToString(" ") }
                if (line.isNotBlank()) MuiText(line, size = 14, color = Color(0xFFCFD5DF), maxLines = 1)
            } else if (sides.size != 2 && !ev.subtitle.isNullOrBlank()) MuiText(ev.subtitle, size = 14, color = Color(0xFFCFD5DF), maxLines = 1)
            val lead = remember(channels) { channels.maxByOrNull { it.score } }
            if (lead != null && ev.state != GameState.POST) {
                val first = stringResource(Res.string.msp_on_channel, shortChannelName(lead.channel.name))
                MuiText(if (channels.size > 1) "$first · " + stringResource(Res.string.iptv_sports_network_plus_more, channels.size - 1) else first, size = 14, color = Color(0xFFCFD5DF), maxLines = 1)
            } else if (ev.broadcasts.isNotEmpty()) MuiText(ev.broadcasts.joinToString(" · "), size = 14, color = Color(0xFFCFD5DF), maxLines = 1)
        }
    }
}

@Composable
internal fun SpotlightChip(text: String) {
    MuiText(text, size = 13, strong = true, modifier = Modifier.clip(RoundedCornerShape(50)).background(Color(0x80000000)).padding(horizontal = 10.dp, vertical = 4.dp))
}

@Composable
internal fun SpotlightTable(ev: SportsEvent, st: Standings, follows: SportsFollows, modifier: Modifier) {
    val league = SportsCatalog.league(ev.leagueId)
    val teams = ev.sides.map { it.team }
    fun isGame(r: StandingsRow) = teams.any { t -> r.id == t.id || r.name.equals(t.name, true) || r.shortName.equals(t.name, true) }
    fun isMine(r: StandingsRow) = follows.teams.any { it.leagueId == ev.leagueId && (it.teamId == r.id) }
    val group = st.groups.firstOrNull { g -> g.rows.any { isGame(it) } } ?: st.groups.firstOrNull() ?: return
    val ptsKey = st.columns.lastOrNull()?.key
    val rows = spotlightWindow(group.rows, group.rows.indices.filter { isGame(group.rows[it]) })
    Column(modifier.clip(RoundedCornerShape(20.dp)).background(Mui.Card).padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(1.dp)) {
        MuiText(stringResource(Res.string.msp_league_table, (if (st.groups.size > 1) group.name else league?.name ?: "")).uppercase(Locale.getDefault()),
            size = 12, strong = true, color = Color(0xFF8F98A8), modifier = Modifier.padding(bottom = 2.dp), maxLines = 1)
        rows.forEach { r ->
            val shade = isGame(r) || isMine(r)
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(if (shade) Mui.accent.copy(alpha = 0.16f) else Color.Transparent).height(23.dp).padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MuiText("${r.pos}", size = 14, color = if (shade) Mui.Text else Mui.Dim, modifier = Modifier.width(26.dp))
                MuiText(r.shortName.ifBlank { r.name }, size = 14, strong = shade, modifier = Modifier.weight(1f), maxLines = 1)
                ptsKey?.let { k -> MuiText(r.values[k] ?: "", size = 14, strong = true) }
            }
        }
    }
}

@Composable
internal fun MuiMyNowPlaying(
    event: SportsEvent, channel: LiveChannel, now: Long, use24h: Boolean, hideScores: Boolean,
    mayPlay: (LiveChannel) -> Boolean, onFullScreen: () -> Unit, onGamePage: () -> Unit, onStop: () -> Unit,
) {
    val programme = key(channel.key) {
        produceState<NowNext?>(null, now / 60_000L) { value = SportsRepository.nowAndNext(listOf(channel.key))[channel.key] }.value
    }
    Row(Modifier.fillMaxWidth().height(SPOTLIGHT_H).padding(bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
        SportsChannelPreview(event.id, channel, active = true, mayPlayChannel = mayPlay, onFullscreen = onFullScreen,
            onClose = onStop, modifier = Modifier.width(SPOTLIGHT_H * 16f / 9f).fillMaxHeight())
        Column(Modifier.weight(1f).fillMaxHeight().muiCard().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            MuiText(stringResource(Res.string.msp_now_playing), size = 13, strong = true, color = Mui.Dim)
            MuiText(programme?.now?.title ?: event.title, size = 21, strong = true, maxLines = 1)
            MuiText(channel.name, size = 15, color = Mui.Dim, maxLines = 1)
            val sides = event.ordered(SportsCatalog.league(event.leagueId)?.sport ?: Sport.OTHER)
            if (!hideScores && sides.size == 2 && event.hasScore) MuiText("${sides[0].score} – ${sides[1].score}", size = 18, strong = true)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MuiPill(stringResource(Res.string.iptv_guide_watch_full_screen), false, height = 34.dp, onClick = onFullScreen)
                MuiPill(stringResource(Res.string.home_view_details), false, height = 34.dp, onClick = onGamePage)
                MuiPill(stringResource(Res.string.msp_stop), false, height = 34.dp, onClick = onStop)
            }
        }
    }
}

/** Keep both opponents visible even when there are more places between them than fit in the panel. */
internal fun <T> spotlightWindow(rows: List<T>, marked: List<Int>, count: Int = 5): List<T> {
    if (rows.size <= count) return rows
    val required = marked.distinct().filter { it in rows.indices }.sorted().take(count)
    if (required.isEmpty()) return rows.take(count)
    val first = required.first()
    val last = required.last()
    if (last - first < count) {
        val start = (first - 1).coerceAtLeast(last - count + 1).coerceIn(0, rows.size - count)
        return rows.subList(start, start + count)
    }
    return rows.indices.sortedWith(compareBy<Int> { i -> required.minOf { kotlin.math.abs(it - i) } }.thenBy { it })
        .take(count).sorted().map(rows::get)
}
