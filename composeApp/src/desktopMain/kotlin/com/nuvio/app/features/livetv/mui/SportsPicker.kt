// Ported from Nuvio + IPTV for Android TV: livetv/sports/SportsPicker.kt (GPL-3.0-only).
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

import kotlinx.coroutines.delay

@Composable
internal fun SportsPicker(
    query: String,
    leagues: List<League>,
    follows: SportsFollows,
    teamsFor: suspend (League) -> List<TeamInfo> = SportsRepository::teams,
    onToggle: (TeamInfo) -> Unit = SportsRepository::toggleTeam,
) {
    val normalized = remember(query) { SportsCatalog.norm(query).trim() }
    val targets = remember(leagues) {
        val national = HashSet<String>()
        leagues.filter { !it.national || national.add(it.nationalGroup) }
    }
    val results by androidx.compose.runtime.key(normalized, targets) {
        produceState(emptyList<TeamInfo>()) {
            if (normalized.length >= 2) {
                delay(350)
                teamPickerSearchResults(targets, normalized, teamsFor).collect { value = it }
            }
        }
    }
    val list = rememberLazyListState()
    LaunchedEffect(normalized) { list.scrollToItem(0) }
    Box(Modifier.fillMaxSize()) {
        LazyColumn(state = list, modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(results.chunked(3), key = { it.first().key }) { group ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    group.forEach { team ->
                        MuiPill(team.name, follows.followedTeam(team) != null, modifier = Modifier.weight(1f), onClick = { onToggle(team) })
                    }
                    repeat(3 - group.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
        NuvioDesktopVerticalScrollbar(list, Modifier.align(Alignment.CenterEnd).fillMaxHeight())
    }
}
