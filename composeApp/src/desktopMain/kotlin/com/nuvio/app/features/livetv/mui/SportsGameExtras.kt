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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextAlign
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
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
        if (!hideScores && table != null && tableFor(table, sides) != null) {
            add(GameTab(stringResource(Res.string.livetv_sports_match_table)) {})
        }
        if (!hideScores && table?.let { tableFor(it, sides)?.formOf?.isNotEmpty() } == true && x?.form.isNullOrEmpty() && x?.meetings.isNullOrEmpty()) {
            add(GameTab(stringResource(Res.string.livetv_sports_match_form)) {})
        }
        if (ev.hasTime || x?.hasMatchInfo == true || ev.broadcasts.isNotEmpty() || ev.sessions.isNotEmpty()) {
            add(GameTab(stringResource(Res.string.livetv_sports_match_info_title)) {})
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

@Composable
internal fun modernTabKinds(): Map<String, String> = mapOf(
    stringResource(Res.string.livetv_sports_match_overview) to "overview",
    stringResource(Res.string.livetv_sports_match_timeline) to "timeline",
    stringResource(Res.string.livetv_sports_match_form) to "form",
    stringResource(Res.string.livetv_sports_match_head_to_head) to "form",
    stringResource(Res.string.livetv_sports_match_table) to "table",
    stringResource(Res.string.livetv_sports_match_info_title) to "info",
    stringResource(Res.string.sports_roster_top_players) to "players",
    stringResource(Res.string.livetv_sports_match_stats) to "stats",
    stringResource(Res.string.livetv_sports_match_lineups) to "lineups",
    stringResource(Res.string.livetv_sports_match_win_chance) to "chance",
    stringResource(Res.string.livetv_sports_match_chances) to "chance",
)

internal fun LazyListScope.modernGameDetail(kind: String?, page: SportsGamePageData, sides: List<Side>, full: Boolean, onFull: () -> Unit): Boolean {
    val x = page.extras
    val cut = page.table?.let { tableFor(it, sides) }
    when (kind) {
        "overview" -> overviewTab(page, sides)
        "timeline" -> if (!page.hideScores && x != null) timelineTab(x, sides, page.plays) else return false
        "form" -> if (!page.hideScores) formTab(x, cut) else return true
        "table" -> if (!page.hideScores) tableTab(page.table, cut, x, full, onFull) else return true
        "info" -> infoTab(page.event, x, page.use24h, page.hideScores)
        "players" -> if (!page.hideScores && x != null) playersTab(x, sides) else return true
        "chance" -> if (!page.hideScores && x != null) chanceTab(page.event, x, sides) else return true
        "stats" -> if (!page.hideScores && x != null) statsTab(x, sides) else return x != null
        "lineups" -> if (x != null) lineupsTab(x) else return false
        else -> return false
    }
    return true
}

private fun LazyListScope.overviewTab(page: SportsGamePageData, sides: List<Side>) {
    val ev = page.event
    if (!page.hideScores) {
        val sport = SportsCatalog.league(ev.leagueId)?.sport ?: Sport.OTHER
        if (ev.hasScore && sides.any { it.periods.isNotEmpty() } && (sport != Sport.RUGBY || periodsAddUp(sides))) item("ov:periods") {
            ReadBlock {
                SectionHead(stringResource(Res.string.livetv_sports_match_overview))
                GameHorizontalRow {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        sides.forEach { side ->
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                MuiText(side.team.name, size = 16, modifier = Modifier.width(145.dp))
                                side.periods.forEach { MuiText(it, size = 16, modifier = Modifier.width(26.dp)) }
                                MuiText(side.score.orEmpty(), size = 17, strong = true)
                            }
                        }
                    }
                }
            }
        }
        if (page.extras?.incidents?.isNotEmpty() == true || page.plays.isNotEmpty()) timelineTab(page.extras, sides, page.plays)
        if (ev.standings.isNotEmpty()) item("ov:results") {
            ReadBlock { ev.standings.take(6).forEach { MatchResult(it) } }
        }
    }
    if (page.extras?.venue != null || ev.broadcasts.isNotEmpty() || (!page.hideScores && !ev.about.isNullOrBlank())) {
        item("ov:summary") { ReadBlock {
            page.extras?.venue?.let { MuiText(it, size = 17, strong = true) }
            if (ev.broadcasts.isNotEmpty()) MuiText(ev.broadcasts.joinToString(" · "), size = 15, color = Mui.Dim)
            if (!page.hideScores) ev.about?.let { MuiText(it, size = 16) }
        } }
    }
}

private fun LazyListScope.timelineTab(x: GameExtras?, sides: List<Side>, plays: List<ScoringPlay>) {
    item("match:events") {
        ReadBlock {
            SectionHead(stringResource(Res.string.livetv_sports_match_timeline))
            val incidents = x?.incidents.orEmpty()
            if (incidents.isNotEmpty()) incidents.asReversed().forEach { MomentLine(it, sides) }
            else plays.asReversed().forEach { play ->
                val score = if (play.awayScore != null && play.homeScore != null) "${play.awayScore}–${play.homeScore}" else null
                EventLine(play.clock, stringResource(Res.string.iptv_sports_badge_score), true, null,
                    listOfNotNull(play.teamAbbr, play.text, play.assist).joinToString(" · "), score)
            }
        }
    }
}

@Composable
private fun MomentLine(incident: MatchIncident, sides: List<Side>) {
    val team = sides.firstOrNull { it.team.id == incident.teamId }?.team?.name ?: incident.teamAbbr
    val badge = when (incident.kind) {
        MatchIncidentKind.SCORE -> stringResource(Res.string.iptv_sports_badge_score)
        MatchIncidentKind.SUBSTITUTION -> stringResource(Res.string.iptv_sports_badge_sub)
        MatchIncidentKind.INJURY -> stringResource(Res.string.iptv_sports_badge_inj)
        MatchIncidentKind.TACTICAL_CHANGE -> stringResource(Res.string.iptv_sports_badge_tac)
        else -> null
    }
    val score = if (incident.awayScore != null && incident.homeScore != null) "${incident.awayScore}–${incident.homeScore}" else null
    EventLine(incident.clock, badge, incident.kind == MatchIncidentKind.SCORE, cardColor(incident.kind),
        listOfNotNull(incident.text, team).joinToString(" · "), score)
}

private fun LazyListScope.statsTab(x: GameExtras, sides: List<Side>) {
    item("stats") { ReadBlock {
        SectionHead(stringResource(Res.string.livetv_sports_match_team_stats))
        x.stats.forEach { stat ->
            val ordered = if (sides.firstOrNull()?.home == true) stat.home to stat.away else stat.away to stat.home
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                MuiText(ordered.first, size = 16, strong = true, modifier = Modifier.width(66.dp))
                MuiText(stat.label, size = 15, color = Mui.Dim, align = TextAlign.Center, modifier = Modifier.weight(1f))
                MuiText(ordered.second, size = 16, strong = true, align = TextAlign.End, modifier = Modifier.width(66.dp))
            }
        }
        if (x.performers.isNotEmpty() || x.standouts.isNotEmpty()) SportsTopPlayers(x, sides)
    } }
}

private fun LazyListScope.lineupsTab(x: GameExtras) {
    x.lineups.forEachIndexed { index, lineup -> item("lineup:$index") { ReadBlock {
        SectionHead(listOfNotNull(lineup.team, lineup.formation).joinToString(" · "))
        lineup.players.forEach { MuiText(it, size = 16, modifier = Modifier.padding(top = 4.dp)) }
    } } }
}

private fun sameTeam(r: StandingsRow, t: TeamInfo): Boolean =
    r.id == t.id || r.name.equals(t.name, true) || r.shortName.equals(t.name, true) ||
        (t.abbr.isNotBlank() && r.abbr.equals(t.abbr, true))

@Composable
private fun SectionHead(text: String, modifier: Modifier = Modifier) {
    MuiText(text.uppercase(Locale.getDefault()), size = 13, strong = true, color = Mui.Dim, modifier = modifier)
}

@Composable
private fun ReadBlock(content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Mui.Raised)
        .padding(horizontal = 14.dp, vertical = 12.dp)) { content() }
}

private fun cardColor(k: MatchIncidentKind): Color? = when (k) {
    MatchIncidentKind.YELLOW_CARD -> Color(0xFFF2C230)
    MatchIncidentKind.RED_CARD -> Color(0xFFE5483C)
    MatchIncidentKind.CARD -> Color(0xFF9AA3B2)
    else -> null
}

/** "63'  GOAL  Saka · Arsenal": the minute, a badge (or a card), what happened, and the score then. */
@Composable
private fun EventLine(clock: String, badge: String?, goal: Boolean, card: Color?, text: String, score: String?) {
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        MuiText(clock, size = 15, color = Color(0xFFC9CCD6), modifier = Modifier.width(62.dp))
        Box(Modifier.width(64.dp), contentAlignment = Alignment.CenterStart) {
            when {
                card != null -> Box(Modifier.padding(start = 4.dp).size(width = 13.dp, height = 18.dp).clip(RoundedCornerShape(2.dp)).background(card))
                badge != null -> MuiText(badge, size = 11, strong = true, color = if (goal) Mui.onAccent else Mui.Text,
                    modifier = Modifier.clip(RoundedCornerShape(5.dp)).background(if (goal) Mui.accent else Mui.Track).padding(horizontal = 6.dp, vertical = 2.dp))
            }
        }
        MuiText(text, size = 16, strong = goal, maxLines = 2, modifier = Modifier.weight(1f))
        score?.let { Spacer(Modifier.width(8.dp)); MuiText(it, size = 16, strong = true) }
    }
}

/** The league table around this game: the group(s) holding its teams, and each team's form from it. */
private class TableCut(val groups: List<StandingsGroup>, val mine: Set<String>, val formOf: Map<String, String>)

private fun tableFor(st: Standings, sides: List<Side>): TableCut? {
    if (sides.size != 2) return null
    val groups = st.groups.filter { g -> g.rows.any { r -> sides.any { sameTeam(r, it.team) } } }
    if (groups.isEmpty()) return null
    val mine = groups.flatMap { it.rows }.filter { r -> sides.any { sameTeam(r, it.team) } }.mapTo(HashSet()) { it.id }
    val formOf = sides.mapNotNull { sd -> groups.flatMap { it.rows }.firstOrNull { sameTeam(it, sd.team) }?.form?.takeIf { it.isNotBlank() }?.let { sd.team.name to it.takeLast(5) } }.toMap()
    return TableCut(groups, mine, formOf)
}

private fun LazyListScope.formTab(x: GameExtras?, cut: TableCut?) {
    val rows: List<Pair<String, List<String>>> = x?.form?.takeIf { it.isNotEmpty() }?.map { it.team to it.results }
        ?: cut?.formOf?.map { (team, f) -> team to f.map { it.toString() } }.orEmpty()
    if (rows.isNotEmpty()) item(key = "fm:form") {
        ReadBlock {
            SectionHead(stringResource(Res.string.iptv_sports_heading_form_last_five))
            Spacer(Modifier.height(8.dp))
            rows.forEach { (team, results) ->
                Row(Modifier.padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                    MuiText(team, size = 17, strong = true, modifier = Modifier.width(170.dp))
                    results.takeLast(5).forEach { r ->
                        Box(
                            Modifier.padding(end = 6.dp).size(30.dp).clip(RoundedCornerShape(7.dp)).background(
                                when (r.uppercase(Locale.ROOT)) { "W" -> Color(0xFF2E9E5B); "L" -> Color(0xFFC0392B); else -> Color(0xFF5A5F6E) }
                            ),
                            contentAlignment = Alignment.Center,
                        ) { MuiText(r, size = 14, strong = true) }
                    }
                }
            }
        }
    }
    val meetings = x?.meetings.orEmpty()
    if (meetings.isNotEmpty()) item(key = "fm:meet") {
        ReadBlock {
            MuiText(stringResource(Res.string.msp_last_meeting, meetings.first().text), size = 17, strong = true)
            if (meetings.size > 1) {
                Spacer(Modifier.height(10.dp))
                SectionHead(stringResource(Res.string.iptv_sports_heading_last_meetings))
                Spacer(Modifier.height(4.dp))
                val fmt = remember { SimpleDateFormat("MMM yyyy", Locale.getDefault()) }
                meetings.drop(1).forEach { m ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                        MuiText(m.dateMs?.let { fmt.format(Date(it)) } ?: "", size = 15, color = Mui.Dim, modifier = Modifier.width(110.dp))
                        MuiText(m.text, size = 15, modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

private fun LazyListScope.tableTab(st: Standings?, cut: TableCut?, x: GameExtras?, full: Boolean, onFull: () -> Unit) {
    if (st != null && cut != null) {
        val cols = st.columns.take(8)
        cut.groups.forEach { g ->
            if (cut.groups.size > 1 || st.groups.size > 1) item(key = "tb:g:${g.name}") { SectionHead(g.name, Modifier.padding(top = 4.dp)) }
            item(key = "tb:h:${g.name}") {
                Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp)) {
                    MuiText("#", size = 13, color = Mui.Dim, modifier = Modifier.width(36.dp))
                    MuiText(stringResource(Res.string.iptv_sports_table_team), size = 13, color = Mui.Dim, modifier = Modifier.weight(1f))
                    cols.forEach { MuiText(it.label, size = 13, color = Mui.Dim, modifier = Modifier.width(40.dp)) }
                }
            }
            // Around this game's teams, Down for the whole table.
            val idx = g.rows.indices.filter { g.rows[it].id in cut.mine }
            val from = if (full || idx.isEmpty()) 0 else (idx.min() - 2).coerceAtLeast(0)
            val to = if (full || idx.isEmpty()) g.rows.size else (maxOf(idx.max() + 3, from + 7)).coerceAtMost(g.rows.size)
            g.rows.subList(from, to).forEach { r ->
                item(key = "tb:r:${g.name}:${r.id}") {
                    val mine = r.id in cut.mine
                    MuiFocusBox(Modifier.fillMaxWidth(), shape = RoundedCornerShape(10.dp), scale = 1f, ring = false, fill = Mui.Focus) { focused ->
                        Row(
                            Modifier.fillMaxWidth().height(42.dp).clip(RoundedCornerShape(10.dp))
                                .background(if (focused) Color.Transparent else if (mine) Mui.accent.copy(alpha = 0.16f) else Color.Transparent)
                                .drawBehind { r.zone?.let { drawRect(Color(it.color), size = Size(4.dp.toPx(), size.height)) } }
                                .padding(horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            MuiText("${r.pos}", size = 15, color = if (mine) Mui.Text else Mui.Dim, modifier = Modifier.width(36.dp))
                            MuiText(r.name, size = 16, strong = mine, modifier = Modifier.weight(1f))
                            cols.forEach { c -> MuiText(r.values[c.key] ?: "", size = 15, strong = mine && c == cols.last(), modifier = Modifier.width(40.dp)) }
                        }
                    }
                }
            }

        }
        item(key = "tb:toggle") { MuiPill(stringResource(if (full) Res.string.modern_game_compact_table else Res.string.msp_full_table), full, height = 40.dp, onClick = onFull) }
        item(key = "tb:hint") { MuiText(stringResource(Res.string.msp_table_shaded), size = 14, color = Mui.Dim) }
        return
    }
    // The game feed's own short table (no league table read yet).
    val t = x?.table.orEmpty()
    if (t.isEmpty()) return
    item(key = "tb:mini") {
        ReadBlock {
            val heads = when (x?.tableHeadCode) {
                "soccer" -> listOf(stringResource(Res.string.iptv_sports_table_p), stringResource(Res.string.iptv_sports_table_gd), stringResource(Res.string.iptv_sports_table_pts))
                "us" -> listOf(stringResource(Res.string.iptv_sports_table_w), stringResource(Res.string.iptv_sports_table_l), stringResource(Res.string.iptv_sports_table_pct))
                else -> x?.tableHead.orEmpty()
            }
            x?.tableTitle?.let { SectionHead(it); Spacer(Modifier.height(6.dp)) }
            Row(Modifier.fillMaxWidth()) {
                Spacer(Modifier.width(36.dp)); Spacer(Modifier.weight(1f))
                heads.forEach { MuiText(it, size = 13, color = Mui.Dim, modifier = Modifier.width(40.dp)) }
            }
            t.forEach { r ->
                r.group?.let { SectionHead(it, Modifier.padding(top = 8.dp, bottom = 2.dp)) }
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(if (r.mine) Mui.accent.copy(alpha = 0.16f) else Color.Transparent).padding(vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    MuiText(r.pos, size = 15, color = Mui.Dim, modifier = Modifier.width(36.dp))
                    MuiText(r.team, size = 16, strong = r.mine, modifier = Modifier.weight(1f))
                    listOf(r.a, r.b, r.c).forEach { MuiText(it, size = 15, strong = r.mine, modifier = Modifier.width(40.dp)) }
                }
            }
            Spacer(Modifier.height(6.dp))
            MuiText(stringResource(Res.string.msp_table_shaded), size = 14, color = Mui.Dim)
        }
    }
}

// ------------------------------------------------------------------ Info (board 3)

private fun LazyListScope.infoTab(ev: SportsEvent, x: GameExtras?, use24h: Boolean, hideScores: Boolean) {
    item(key = "in:all") {
        val sport = SportsCatalog.league(ev.leagueId)?.sport ?: Sport.OTHER
        val us = Locale.getDefault().country == "US"
        val rows = buildList {
            if (ev.hasTime) add((if (sport == Sport.FOOTBALL) stringResource(Res.string.msp_kickoff) else stringResource(Res.string.msp_starts)) to
                (SimpleDateFormat("EEE d MMM", Locale.getDefault()).format(Date(ev.startMs)) + " · " + formatClock(ev.startMs, use24h)))
            if (x != null) {
                listOfNotNull(x.venue, x.city).joinToString(", ").ifBlank { null }?.let { add(stringResource(Res.string.msp_stadium) to it) }
                x.referee?.let { add(stringResource(Res.string.msp_referee) to it) }
                x.attendance?.let { add(stringResource(Res.string.msp_attendance) to String.format(Locale.getDefault(), "%,d", it)) }
                x.tempF?.let { f -> add(stringResource(Res.string.msp_weather) to listOfNotNull(x.conditions, if (us) "$f°F" else "${Math.round((f - 32) / 1.8)}°C").joinToString(" · ")) }
            }
            if (ev.broadcasts.isNotEmpty()) add(stringResource(Res.string.msp_on_tv) to ev.broadcasts.joinToString(" · "))
            ev.sessions.forEach { session -> add(session.label to formatClock(session.startMs, use24h)) }
            ev.displaySubtitle()?.takeIf { !hideScores && it.isNotBlank() }?.let { add(stringResource(Res.string.msp_round) to it) }
        }
        ReadBlock {
            rows.forEach { (k, v) ->
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                    MuiText(k, size = 16, color = Mui.Dim, modifier = Modifier.width(150.dp))
                    MuiText(v, size = 16, maxLines = 2, modifier = Modifier.weight(1f))
                }
            }
            if (rows.isEmpty()) MuiText(if (hideScores) startLabel(ev, use24h) else cornerStatus(ev, use24h, false), size = 16, color = Mui.Dim)
        }
    }
}

// ------------------------------------------------------------------ Players and Win Chance

private fun LazyListScope.playersTab(x: GameExtras, sides: List<Side>) {
    item(key = "pl:all") {
        val colors = sides.associate { it.team.id to teamColor(it.team) }
        ReadBlock {
            x.performers.groupBy { it.category }.forEach { (cat, list) ->
                SectionHead(cat, Modifier.padding(top = 4.dp, bottom = 2.dp))
                list.forEach { p ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(9.dp).clip(CircleShape).background(colors[p.teamId] ?: Mui.Track))
                        Spacer(Modifier.width(10.dp))
                        MuiText(p.name, size = 16, strong = true, modifier = Modifier.widthIn(max = 260.dp))
                        Spacer(Modifier.width(10.dp))
                        MuiText(p.line, size = 15, color = Mui.Dim, modifier = Modifier.weight(1f))
                    }
                }
            }
            if (x.standouts.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                x.standouts.forEach { s ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(9.dp).clip(CircleShape).background(colors[s.teamId] ?: Mui.Track))
                        Spacer(Modifier.width(10.dp))
                        MuiText(s.name, size = 15, modifier = Modifier.widthIn(max = 260.dp))
                        Spacer(Modifier.width(10.dp))
                        MuiText(s.line, size = 14, color = Mui.Dim, modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

private fun LazyListScope.chanceTab(ev: SportsEvent, x: GameExtras, sides: List<Side>) {
    item(key = "wc:all") {
        val home = sides.firstOrNull { it.home }
        val away = sides.firstOrNull { !it.home }
        val homeColor = home?.team?.let { teamColor(it) } ?: Mui.accent
        val awayColor = away?.team?.let { teamColor(it) } ?: Mui.Track
        ReadBlock {
            SectionHead(stringResource(Res.string.iptv_sports_heading_win_probability))
            Spacer(Modifier.height(8.dp))
            val h = x.homeWin
            val a = x.awayWin
            if (h != null && a != null) {
                val ahead = if (h >= a) home else away
                MuiText("${ahead?.team?.name ?: ""} ${Math.round(maxOf(h, a))}%", size = 24, strong = true)
                Spacer(Modifier.height(8.dp))
                val parts = buildList {
                    add(Triple(h, homeColor, home?.team?.abbr ?: ""))
                    x.draw?.let { add(Triple(it, Mui.Track, stringResource(Res.string.iptv_sports_draw_side))) }
                    add(Triple(a, if (awayColor == homeColor) Mui.Track else awayColor, away?.team?.abbr ?: ""))
                }.filter { it.first > 0.5 }
                Row(Modifier.fillMaxWidth().height(22.dp).clip(RoundedCornerShape(6.dp))) {
                    parts.forEach { (p, c, _) ->
                        Box(Modifier.weight(p.toFloat()).fillMaxHeight().background(c), contentAlignment = Alignment.Center) {
                            if (p >= 12) MuiText("${Math.round(p)}%", size = 12, strong = true)
                        }
                    }
                }
                Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    parts.forEach { (_, _, label) -> MuiText(label.uppercase(Locale.getDefault()), size = 12, color = Mui.Dim) }
                }
            }
            if (x.winHistory.size >= 2) {
                Spacer(Modifier.height(12.dp))
                val line = if (x.winHistory.last() >= 0.5f) homeColor else awayColor
                val mid = Color.White.copy(alpha = 0.15f)
                Canvas(Modifier.fillMaxWidth().height(80.dp)) {
                    val y = size.height / 2
                    drawLine(mid, Offset(0f, y), Offset(size.width, y), strokeWidth = 2f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f)))
                    val path = Path()
                    x.winHistory.forEachIndexed { i, p ->
                        val px = size.width * i / (x.winHistory.size - 1)
                        val py = size.height * (1f - p.coerceIn(0f, 1f))
                        if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
                    }
                    drawPath(path, line, style = Stroke(width = 4f))
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    MuiText(stringResource(Res.string.iptv_sports_win_start), size = 12, color = Mui.Dim)
                    MuiText(if (ev.state == GameState.LIVE) stringResource(Res.string.iptv_sports_now_heading) else stringResource(Res.string.iptv_sports_win_end), size = 12, color = Mui.Dim)
                }
            }
        }
    }
}

@Composable
internal fun GameSummary(page: SportsGamePageData, sides: List<Side>, openTab: String?) {
    val extras = page.extras
    val notes = page.event.broadcasts
    val incidents = if (page.hideScores || openTab in setOf("overview", "timeline")) emptyList() else extras?.incidents.orEmpty().takeLast(3)
    val form = if (!page.hideScores && page.event.state == GameState.PRE && openTab != "form") extras?.form.orEmpty() else emptyList()
    val venue = extras?.venue.takeUnless { openTab == "info" || openTab == "overview" }
    val networks = notes.takeUnless { openTab == "info" || openTab == "overview" }.orEmpty()
    if (venue != null || networks.isNotEmpty()) ReadBlock {
        venue?.let { SectionHead(it) }
        if (networks.isNotEmpty()) {
            SectionHead(stringResource(Res.string.msp_on_tv), Modifier.padding(top = if (venue != null) 8.dp else 0.dp))
            MuiText(networks.joinToString(" · "), size = 16)
        }
    }
    if (incidents.isNotEmpty()) ReadBlock {
        SectionHead(stringResource(Res.string.livetv_sports_match_timeline))
        incidents.asReversed().forEach { MomentLine(it, sides) }
    }
    if (form.isNotEmpty()) ReadBlock {
        SectionHead(stringResource(Res.string.iptv_sports_heading_form_last_five))
        form.forEach { row -> MuiText(row.team + " · " + row.results.takeLast(5).joinToString("  "), size = 16) }
    }
}
