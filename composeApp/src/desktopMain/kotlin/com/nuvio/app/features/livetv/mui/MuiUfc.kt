// Ported from Nuvio + IPTV for Android TV: mui/MuiUfc.kt (GPL-3.0-only).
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

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

internal data class FightPortrait(val name: String, val image: String?, val shortName: String = name)
internal data class FightBout(val weightClass: String?, val fighters: List<FightPortrait>)

private val cardCache = LruCache<String, List<FightBout>>(20)

@Composable
private fun rememberFightBouts(event: SportsEvent): List<FightBout> {
    if (!LocalGameArtwork.current) return emptyList()
    val key = event.espnId ?: return emptyList()
    if (event.leagueId != "mma/ufc") return emptyList()
    val bouts by produceState(cardCache.get(key).orEmpty(), key) {
        if (value.isNotEmpty()) return@produceState
        val league = SportsCatalog.league(event.leagueId) ?: return@produceState
        val utc = SimpleDateFormat("yyyyMMdd", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
        val day = utc.format(Date(event.startMs - 86_400_000L))
        val until = utc.format(Date(event.startMs + 86_400_000L))
        val result = runCatching {
            val raw = JSONObject(SportsFeeds().scoreboardRaw(league, day, until))
            val events = raw.optJSONArray("events") ?: return@runCatching emptyList()
            val card = (0 until events.length()).mapNotNull { events.optJSONObject(it) }.firstOrNull { it.optString("id", "") == key }
            val competitions = card?.optJSONArray("competitions") ?: return@runCatching emptyList()
            (0 until competitions.length()).mapNotNull { index ->
                val bout = competitions.optJSONObject(index) ?: return@mapNotNull null
                val competitors = bout.optJSONArray("competitors") ?: return@mapNotNull null
                val fighters = (0 until competitors.length()).mapNotNull { person ->
                    val athlete = competitors.optJSONObject(person)?.optJSONObject("athlete") ?: return@mapNotNull null
                    val name = athlete.optString("displayName", "").ifBlank { athlete.optString("fullName", "") }
                    if (name.isBlank()) null else FightPortrait(name, athlete.optJSONObject("headshot")?.optString("href", "")?.takeIf { it.isNotBlank() }, athlete.optString("shortName").ifBlank { name })
                }
                if (fighters.size != 2) null else FightBout(bout.optJSONObject("type")?.optString("text", "")?.takeIf { it.isNotBlank() }, fighters)
            }.asReversed()
        }.getOrDefault(emptyList())
        if (result.isNotEmpty()) { cardCache.put(key, result); value = result }
    }
    return bouts
}

@Composable
internal fun MuiUfcEventPage(ev: SportsEvent, art: EventArt?) {
    val main = rememberFightBouts(ev).firstOrNull()
    if (art != null) EventHero(art)
    else if (main != null) {
        Row(Modifier.fillMaxWidth().height(176.dp).clip(RoundedCornerShape(22.dp))
            .sportsGradient(Color(0xFF991827), Color(0xFF3C1222)), horizontalArrangement = Arrangement.SpaceEvenly) {
            main.fighters.forEach { fighter -> Fighter(fighter, Modifier.weight(1f).fillMaxHeight(), large = true) }
        }
    } else {
        Box(Modifier.fillMaxWidth().height(112.dp).clip(RoundedCornerShape(22.dp))
            .sportsGradient(Color(0xFF991827), Color(0xFF3C1222)), contentAlignment = Alignment.Center) {
            MuiText(SportsCatalog.league(ev.leagueId)?.short.orEmpty(), size = 34, strong = true)
        }
    }
}

@Composable
internal fun MuiFightCard(ev: SportsEvent, hideScores: Boolean) {
    val bouts = rememberFightBouts(ev)
    val results = if (hideScores) emptyList() else ev.standings
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (bouts.isEmpty() && (hideScores || ev.standings.isEmpty())) MuiText(stringResource(Res.string.modern_game_card_unavailable), size = 16, color = Mui.Dim)
        val unpaired = results.toMutableList()
        bouts.forEach { bout ->
            val result = unpaired.firstOrNull { row ->
                bout.fighters.all { fighter ->
                    row.name.contains(fighter.shortName, ignoreCase = true) || row.name.contains(fighter.name, ignoreCase = true)
                }
            }
            if (result != null) unpaired.remove(result)
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Mui.Raised).padding(10.dp)) {
                bout.weightClass?.let { MuiText(it, size = 13, color = Mui.Dim) }
                Row(Modifier.fillMaxWidth().height(90.dp)) {
                    bout.fighters.forEach { Fighter(it, Modifier.weight(1f).fillMaxHeight()) }
                }
                if (result != null) MatchResult(result)
            }
        }
        unpaired.forEach { MatchResult(it) }
    }
}

@Composable
private fun Fighter(fighter: FightPortrait, modifier: Modifier, large: Boolean = false) {
    Box(modifier, contentAlignment = Alignment.Center) {
        fighter.image?.let { url ->
            AsyncImage(remember(url) { gameArtworkRequest(url, 360, 240) }, null,
                Modifier.fillMaxHeight().fillMaxWidth(), contentScale = ContentScale.Fit)
        }
        MuiText(fighter.name, size = if (large) 18 else 14, strong = true, maxLines = 1,
            modifier = Modifier.align(Alignment.BottomCenter).clip(RoundedCornerShape(5.dp))
                .background(Color(0xBB000000)).padding(horizontal = 8.dp, vertical = 3.dp))
    }
}
