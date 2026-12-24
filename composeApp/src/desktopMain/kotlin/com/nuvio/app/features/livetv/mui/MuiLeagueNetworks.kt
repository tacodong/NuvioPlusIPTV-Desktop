// Ported from Nuvio + IPTV for Android TV: livetv/mui/MuiLeagueNetworks.kt (GPL-3.0-only).
@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.nuvio.app.features.livetv.mui

import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.iptv_guide_watch_full_screen
import nuvio.composeapp.generated.resources.iptv_search_tag_playing
import nuvio.composeapp.generated.resources.iptv_sports_network_pick_different_channel
import nuvio.composeapp.generated.resources.iptv_sports_network_plus_more
import nuvio.composeapp.generated.resources.iptv_sports_next_game
import nuvio.composeapp.generated.resources.iptv_sports_pick_channel_for_game
import nuvio.composeapp.generated.resources.msp_back_to_automatic
import nuvio.composeapp.generated.resources.modern_sports_network_context
import nuvio.composeapp.generated.resources.msp_next_at
import nuvio.composeapp.generated.resources.msp_no_guide
import nuvio.composeapp.generated.resources.modern_sports_network_missing
import nuvio.composeapp.generated.resources.msp_now
import nuvio.composeapp.generated.resources.modern_sports_network_full
import nuvio.composeapp.generated.resources.msp_other_copies
import androidx.compose.foundation.background
import com.nuvio.app.core.ui.LocalScreenActive
import com.nuvio.app.core.ui.NuvioDesktopVerticalScrollbar
import com.nuvio.app.core.ui.PlatformBackHandler
import androidx.compose.foundation.lazy.rememberLazyListState
import com.nuvio.app.features.livetv.data.LiveTvPreferences
import com.nuvio.app.features.livetv.parental.ParentalControls
import com.nuvio.app.features.livetv.multiview.isMultiviewSupported
import com.nuvio.app.features.livetv.sports.SportsWatchRules
import com.nuvio.app.features.livetv.ui.sports.SportsChannelPreview
import com.nuvio.app.features.livetv.sports.SportsRepository
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nuvio.app.features.livetv.model.EpgProgram
import com.nuvio.app.features.livetv.model.LiveChannel
import com.nuvio.app.features.livetv.ui.sports.ChannelPickerDialog
import com.nuvio.app.features.livetv.sports.LeagueNetwork
import com.nuvio.app.features.livetv.sports.LeagueNetworks
import com.nuvio.app.features.livetv.sports.NetworkTile
import com.nuvio.app.features.livetv.sports.SportsSettings
import com.nuvio.app.features.livetv.ui.formatClock
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/*
 * League Networks in the Modern Interface (board 5): each league's own channel as a row (its mark,
 * the network's name, what's on now and next, PLAYING on the one in the window); on the right the
 * video window and what's on it. OK plays a network in the window (OK again: full screen; with the
 * window off in Sports settings, OK goes full screen straight away). Hold OK: watch full screen,
 * its other copies, pick a different channel, or back to automatic. A network not found in your
 * playlists: OK picks its channel by hand. Same data and choices as the classic page.
 */
@Composable
internal fun MuiLeagueNetworks(
    settings: SportsSettings,
    now: Long,
    use24h: Boolean,
    onWatchFull: (LiveChannel) -> Unit,
    onMenu: (NetworkTile) -> Unit,
    onPick: (LeagueNetwork) -> Unit,
    fixtureTiles: List<NetworkTile>? = null,
) {
    val found by SportsRepository.leagueNetworks.collectAsStateWithLifecycle()
    val byKey = remember(found, settings.leagueNetworkChannels) {
        val wanted = settings.leagueNetworkChannels.values.toSet()
        if (wanted.isEmpty()) emptyMap() else SportsRepository.channelsForPicker().filter { it.key in wanted }.associateBy { it.key }
    }
    val tiles = remember(found, settings, byKey, fixtureTiles) { fixtureTiles ?: LeagueNetworks.tiles(found, settings, byKey) }
    val leadKeys = remember(tiles) { tiles.mapNotNull { it.lead?.key }.toSet() }
    var guide by remember { mutableStateOf<Map<String, com.nuvio.app.features.livetv.data.NowNext>>(emptyMap()) }
    LaunchedEffect(leadKeys, now / 300_000L) { if (fixtureTiles == null) guide = runCatching { SportsRepository.nowAndNext(leadKeys) }.getOrDefault(guide) }

    val screenActive = LocalScreenActive.current
    val videoOn = settings.videoWindow && isMultiviewSupported
    val user by LiveTvPreferences.userState.collectAsStateWithLifecycle()
    val live by LiveTvPreferences.settings.collectAsStateWithLifecycle()
    val unlocked by ParentalControls.unlocked.collectAsStateWithLifecycle()
    val rules = remember(user, live, settings, unlocked) { SportsWatchRules(user, live, settings, emptySet(), unlocked) }
    var preview by remember { mutableStateOf<LiveChannel?>(null) }
    val playable = preview?.takeIf { videoOn && rules.permits(it) }
    LaunchedEffect(preview, playable) { if (playable == null) preview = null }
    PlatformBackHandler(enabled = screenActive && playable != null) { preview = null }
    var focusedId by rememberSaveable { mutableStateOf<String?>(null) }
    val initialNetwork = remember { focusedId }
    val returningFocus = remember { FocusRequester() }


    fun play(t: NetworkTile) {
        focusedId = t.network.id
        val lead = t.lead
        when {
            lead == null -> onPick(t.network)
            videoOn && playable?.key != lead.key && rules.permits(lead) -> preview = lead
            else -> { preview = null; onWatchFull(lead) }
        }
    }

    // Found networks first; a network that isn't in your playlists keeps its row (OK picks one).
    val ordered = remember(tiles) { tiles.sortedBy { it.lead == null } }
    Row(Modifier.fillMaxSize().padding(end = 20.dp, bottom = 24.dp)) {
        val scroll = rememberLazyListState()
        Box(Modifier.weight(if (videoOn) 1f else 1.55f).fillMaxHeight()) {
        LazyColumn(
            Modifier.fillMaxSize().padding(end = 12.dp),
            state = scroll,
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(top = 4.dp, bottom = 40.dp, start = 4.dp, end = 4.dp),
        ) {
            items(ordered, key = { it.network.id }) { t ->
                val returning = initialNetwork == t.network.id
                if (returning) LaunchedEffect(t.network.id) { muiTakeFocus(returningFocus, firstDelayMs = 100) }
                NetworkRow(t, guide[t.lead?.key]?.let { it.now to it.next }, now, use24h, playing = playable?.key == t.lead?.key && playable != null,
                    requester = returningFocus.takeIf { returning }, onFocus = { focusedId = t.network.id },
                    onLong = { if (t.lead == null) onPick(t.network) else onMenu(t) },
                    onClick = { play(t) })
            }
        }
        NuvioDesktopVerticalScrollbar(scroll, Modifier.align(Alignment.CenterEnd).fillMaxHeight())
        }
        Spacer(Modifier.width(20.dp))
        val shown = ordered.firstOrNull { playable != null && it.lead?.key == playable.key } ?: ordered.firstOrNull { it.network.id == focusedId }
        Column(Modifier.weight(1f).fillMaxHeight().padding(top = 4.dp)) {
            if (playable != null) {
                SportsChannelPreview("network:${playable.key}", playable, active = screenActive, mayPlayChannel = rules::permits,
                    onFullscreen = { preview = null; onWatchFull(playable) }, onClose = { preview = null },
                    modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f))
                Spacer(Modifier.height(16.dp))
            }
            shown?.let { t ->
                val p = guide[t.lead?.key]?.let { it.now to it.next }
                MuiText(t.network.name, size = 16, color = Mui.Dim)
                p?.first?.let { cur ->
                    MuiText(cur.title, size = 24, strong = true, maxLines = 2, modifier = Modifier.padding(top = 4.dp))
                    val times = "${formatClock(cur.startMs, use24h)} – ${formatClock(cur.stopMs, use24h)}"
                    val next = p.second?.let { n -> stringResource(Res.string.msp_next_at, n.title, formatClock(n.startMs, use24h)) }
                    MuiText(listOfNotNull(times, next).joinToString(" · "), size = 15, color = Mui.Dim, maxLines = 2, modifier = Modifier.padding(top = 4.dp))
                }
                Spacer(Modifier.height(14.dp))
                Hint(stringResource(Res.string.modern_sports_network_full))
                Hint(stringResource(Res.string.modern_sports_network_context))
            }
        }
    }

}

/**
 * Pick a channel for a league network (OK on a network that isn't in your playlists, or "Pick a different channel").
 * Drawn by the Sports screen itself, like its other pop-ups.
 */
@Composable
internal fun MuiNetworkPicker(net: LeagueNetwork, onClose: () -> Unit) {
    ChannelPickerDialog(
        title = stringResource(Res.string.iptv_sports_pick_channel_for_game, net.name),
        onPick = { ch ->
            SportsRepository.pickLeagueNetwork(net.id, ch.key)
            onClose()
        },
        onDismiss = onClose,
    )
}

@Composable
private fun Hint(text: String) {
    MuiText(text, size = 14, color = Mui.Dim, modifier = Modifier.padding(top = 4.dp))
}

@Composable
private fun NetworkRow(
    t: NetworkTile, p: Pair<EpgProgram?, EpgProgram?>?, now: Long, use24h: Boolean, playing: Boolean,
    requester: FocusRequester?, onFocus: () -> Unit, onLong: () -> Unit, onClick: () -> Unit,
) {
    val lead = t.lead
    val line = when {
        lead == null -> stringResource(Res.string.modern_sports_network_missing)
        p?.first != null -> listOfNotNull(stringResource(Res.string.msp_now, p.first!!.title), p.second?.let { stringResource(Res.string.iptv_sports_next_game, it.title) }).joinToString(" · ")
        p?.second != null -> stringResource(Res.string.msp_next_at, p.second!!.title, formatClock(p.second!!.startMs, use24h))
        else -> stringResource(Res.string.msp_no_guide)
    }
    MuiFocusBox(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), scale = 1f, fill = Mui.Focus, requester = requester,
        onFocusChange = { if (it) onFocus() }, onLong = onLong, onClick = onClick) { focused ->
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(if (focused) Color.Transparent else Mui.Card)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(46.dp).clip(CircleShape).background(Color(t.network.color).copy(alpha = if (lead == null) 0.45f else 1f)),
                contentAlignment = Alignment.Center,
            ) { MuiText(t.network.mark, size = 13, strong = true) }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                MuiText(t.network.name, size = 19, strong = true, color = if (lead == null && !focused) Mui.Dim else Mui.Text)
                Row(Modifier.padding(top = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (p?.first != null) { Box(Modifier.size(7.dp).clip(CircleShape).background(Mui.Live)); Spacer(Modifier.width(7.dp)) }
                    MuiText(line, size = 15, color = Mui.Dim, modifier = Modifier.weight(1f, fill = false))
                }
            }
            if (t.others.isNotEmpty()) {
                Spacer(Modifier.width(8.dp))
                MuiText(stringResource(Res.string.iptv_sports_network_plus_more, t.others.size), size = 13, color = Mui.Dim)
            }
            if (playing) {
                Spacer(Modifier.width(10.dp))
                MuiText(stringResource(Res.string.iptv_search_tag_playing), size = 12, strong = true, color = Mui.onAccent,
                    modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(Mui.accent).padding(horizontal = 8.dp, vertical = 3.dp))
            }
        }
    }
}

/**
 * Hold OK on a network: watch it full screen, use one of its other copies, pick a channel, or back to automatic.
 * Drawn by the Sports screen itself (inside the page it got no room and still took the remote).
 */
@Composable
internal fun MuiNetworkMenu(t: NetworkTile, onWatchFull: (LiveChannel) -> Unit, onPick: () -> Unit, onClose: () -> Unit) {
    val lead = t.lead ?: return
    val net = t.network
    MuiMenu(
        title = net.name,
        subtitle = listOf(lead.name, lead.sourceName).filter { it.isNotBlank() }.joinToString(" · "),
        headerLogo = lead.logo, logoName = net.name,
        onClose = onClose,
        items = buildList {
            add(MuiItem(stringResource(Res.string.iptv_guide_watch_full_screen), icon = Icons.Filled.Fullscreen) { onClose(); onWatchFull(lead) })
            if (t.others.isNotEmpty()) {
                add(MuiItem(stringResource(Res.string.msp_other_copies), header = true))
                t.others.forEach { ch ->
                    add(MuiItem(ch.name, hint = listOf(ch.sourceName, ch.group).filter { it.isNotBlank() }.joinToString(" · "), logo = ch.logo ?: "") {
                        SportsRepository.pickLeagueNetwork(net.id, ch.key)
                        onClose()
                    })
                }
            }
            add(MuiItem(stringResource(Res.string.iptv_sports_network_pick_different_channel), icon = Icons.Filled.Search) { onPick() })
            if (t.picked) add(MuiItem(stringResource(Res.string.msp_back_to_automatic), icon = Icons.Filled.Refresh) {
                SportsRepository.resetLeagueNetwork(net.id)
                onClose()
            })
        },
    )
}

/**
 * The Sports video window: the shared Live TV player drawn here while the page shows it (the same
 * player and lease as the classic Sports page's window), black when nothing plays.
 */
