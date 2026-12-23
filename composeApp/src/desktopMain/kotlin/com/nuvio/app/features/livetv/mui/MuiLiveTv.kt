// Ported from Nuvio + IPTV for Android TV: livetv/mui/MuiLiveTv.kt (GPL-3.0-only).
package com.nuvio.app.features.livetv.mui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import com.nuvio.app.features.livetv.data.NowNext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nuvio.app.core.ui.NuvioDesktopVerticalScrollbar
import com.nuvio.app.core.ui.PlatformBackHandler
import com.nuvio.app.core.ui.onDesktopHorizontalWheel
import com.nuvio.app.features.livetv.data.LiveTvPreferences
import com.nuvio.app.features.livetv.data.LiveTvRepository
import com.nuvio.app.features.livetv.model.*
import com.nuvio.app.features.livetv.modern.ModernPrefs
import com.nuvio.app.features.livetv.ui.*
import nuvio.composeapp.generated.resources.*
import org.jetbrains.compose.resources.stringResource

internal val LocalMuiLiveTvCovered = compositionLocalOf { false }

private class MuiOverlayHost {
    var render by mutableStateOf<(@Composable () -> Unit)?>(null)
}

private val LocalMuiOverlayHost = compositionLocalOf<MuiOverlayHost?> { null }

@Composable
internal fun MuiLiveTvOverlay(content: @Composable () -> Unit) {
    val host = LocalMuiOverlayHost.current
    if (host == null) content() else {
        val latest by rememberUpdatedState(content)
        val render: @Composable () -> Unit = remember { { latest() } }
        DisposableEffect(host) {
            host.render = render
            onDispose { if (host.render === render) host.render = null }
        }
    }
}

@Composable
internal fun MuiLiveTvScreen(
    modifier: Modifier = Modifier, guide: Boolean, switchTab: () -> Unit,
    actions: List<LiveTvModernAction> = emptyList(), overflow: List<LiveTvModernAction> = emptyList(),
    onEscape: (() -> Unit)? = null, modalOpen: Boolean = false, content: @Composable ColumnScope.() -> Unit,
) {
    var display by remember { mutableStateOf(false) }
    var more by remember { mutableStateOf(false) }
    val host = remember { MuiOverlayHost() }
    val close = when {
        host.render != null -> null
        modalOpen -> null
        display -> ({ display = false })
        more -> ({ more = false })
        else -> onEscape ?: switchTab.takeIf { guide }
    }
    PlatformBackHandler(enabled = close != null, onBack = { close?.invoke() })
    MuiTheme { MuiScale {
        Box(modifier.muiScreenBackground().muiInput().onKeyEvent {
            if (it.key == Key.Escape && it.type == KeyEventType.KeyDown && close != null) { close(); true } else false
        }) {
            Column(Modifier.fillMaxSize().padding(horizontal = 22.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val scroll = rememberScrollState()
                val first = remember { FocusRequester() }
                LaunchedEffect(guide) { muiTakeFocus(first) }
                Row(Modifier.fillMaxWidth().onDesktopHorizontalWheel { scroll.dispatchRawDelta(it) }.horizontalScroll(scroll)
                    .padding(horizontal = 4.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(9.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    MuiTopRound(Icons.Filled.Tv, stringResource(Res.string.mui_channels), selected = !guide,
                        requester = first.takeUnless { guide }, showName = !guide) { if (guide) switchTab() }
                    MuiTopRound(Icons.Filled.CalendarViewDay, stringResource(Res.string.mui_guide), selected = guide,
                        requester = first.takeIf { guide }, showName = guide) { if (!guide) switchTab() }
                    Spacer(Modifier.width(10.dp))
                    actions.forEach { MuiTopRound(it.icon, it.label, onClick = it.action) }
                    MuiTopRound(Icons.Filled.Settings, stringResource(Res.string.mui_disp_title), modifier = Modifier.testTag("modern-display-button")) { display = true }
                    if (overflow.isNotEmpty()) MuiTopRound(Icons.Filled.MoreHoriz, stringResource(Res.string.mui_options)) { more = true }
                    Spacer(Modifier.width(8.dp))
                    MuiTopClock()
                }
                CompositionLocalProvider(LocalMuiLiveTvCovered provides (display || more || modalOpen), LocalMuiOverlayHost provides host) { content() }
            }
            host.render?.invoke()
            if (display) MuiGuideDisplayPanel(onClose = { display = false })
            if (more) MuiMenu(stringResource(Res.string.mui_options), items = overflow.map { action ->
                MuiItem(action.label, icon = action.icon) { more = false; action.action() }
            }, onClose = { more = false })
        }
    } }
}

@Composable
internal fun MuiCategoryList(
    groups: List<ChannelGroup>, selected: String?, playlistNames: Map<String, String>, modifier: Modifier,
    onGroup: (String) -> Unit, onActions: ((String) -> Unit)? = null, guide: Boolean = false, settingsOverride: LiveTvSettings? = null,
) {
    val settings = settingsOverride ?: LiveTvPreferences.settings.collectAsStateWithLifecycle().value
    var collapsed by remember { mutableStateOf(emptySet<String>()) }
    val headings = settings.groupPlaylistHeadings
    val entries = remember(groups, playlistNames, headings, collapsed) { muiGroupEntries(groups, headings, collapsed, playlistNames) }
    val selectedIndex = entries.indexOfFirst { it.first == selected }.coerceAtLeast(0)
    val scroll = rememberLazyListState(selectedIndex)
    Box(modifier.fillMaxHeight().clip(RoundedCornerShape(20.dp)).background(Mui.Card)) {
        LazyColumn(state = scroll, modifier = Modifier.fillMaxSize().padding(end = 9.dp), contentPadding = PaddingValues(7.dp)) {
            items(entries, key = { it.first }) { (_, source, group) ->
                if (source != null) {
                    MuiPlaylistHeading(playlistNames[source].orEmpty(), source in collapsed) {
                        collapsed = if (source in collapsed) collapsed - source else collapsed + source
                    }
                } else if (group != null) {
                    CategoryRow(group, group.id == selected, null, modifier = Modifier.testTag("modern-category:${group.id}").semantics { this.selected = group.id == selected }, showCount = settings.showGroupCounts, showIcon = settings.groupIcons,
                        onOk = { onGroup(group.id) }, onLong = onActions?.takeUnless { group.id == ChannelGroup.ALL }?.let { { it(group.id) } }, guide = guide)
                }
            }
        }
        if (scroll.canScrollForward) ListFade(Modifier.align(Alignment.BottomCenter))
        NuvioDesktopVerticalScrollbar(scroll, Modifier.align(Alignment.CenterEnd).fillMaxHeight())
    }
}

internal fun muiGroupEntries(groups: List<ChannelGroup>, headings: Boolean, collapsed: Set<String>, names: Map<String, String>) =
    buildList<Triple<String, String?, ChannelGroup?>> {
        for ((source, entries) in groups.groupBy { it.sourceId?.takeIf { id -> headings && id in names } }) {
            if (source != null) add(Triple("playlist:$source", source, null))
            if (source !in collapsed) entries.forEach { add(Triple(it.id, null, it)) }
        }
    }

@Composable
internal fun MuiPlaylistHeading(name: String, folded: Boolean, onToggle: () -> Unit) {
    MuiFocusBox(Modifier.fillMaxWidth(), scale = 1f, onClick = onToggle) { focused ->
        Row(Modifier.fillMaxWidth().height(42.dp).padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            MuiText(name, size = 14, color = if (focused) Mui.Text else Mui.accent, strong = true, modifier = Modifier.weight(1f))
            Icon(if (folded) Icons.Filled.ExpandMore else Icons.Filled.ExpandLess, null, tint = Mui.Dim)
        }
    }
}

internal fun qualityLabel(height: Int): String? = when {
    height >= 2000 -> "4K"
    height >= 1000 -> "1080p"
    height >= 700 -> "720p"
    height > 0 -> "${height}p"
    else -> null
}

@Composable
internal fun MuiBrowse(
    sections: List<LiveGroupSection>, selected: LiveGroupSection?, results: List<LiveChannel>?,
    favorites: Set<String>, now: Long, generation: Int, listState: LazyListState, names: Map<String, String>,
    onGroup: (LiveGroupSection) -> Unit, onGroupActions: (LiveGroupSection) -> Unit, onPickFavorites: (LiveGroupSection) -> Unit,
    onPlay: (LiveChannel, String?) -> Unit, onChannelActions: (LiveChannel) -> Unit, onOpenGuide: () -> Unit,
    onReplay: (LiveChannel, EpgProgram) -> Unit, onRefresh: (() -> Unit)?,
    listingFor: @Composable (String, Long, Int) -> NowNext? = { key, time, version -> visibleListing(key, time, version) },
) {
    val settings by LiveTvPreferences.settings.collectAsStateWithLifecycle()
    val user by LiveTvPreferences.userState.collectAsStateWithLifecycle()
    val channels = results ?: selected?.channels.orEmpty()
    val sectionById = remember(sections) { sections.associateBy { it.group.id } }
    val byKey = remember(channels) { channels.associateBy { it.key } }
    val selection = remember(selected?.group?.id, results != null) { mutableStateOf<LiveChannel?>(null) }
    var options by remember { mutableStateOf<LiveChannel?>(null) }
    var categoryOptions by remember { mutableStateOf<LiveGroupSection?>(null) }
    var archive by remember { mutableStateOf<LiveChannel?>(null) }
    var lastGroup by remember { mutableStateOf(selected?.group?.id) }
    LaunchedEffect(selected?.group?.id, results) {
        if (lastGroup != selected?.group?.id || results != null) listState.scrollToItem(0)
        lastGroup = selected?.group?.id
    }
    Box(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(17.dp)) {
            if (sections.isNotEmpty()) MuiCategoryList(sections.map { it.group }, selected?.group?.id.takeUnless { results != null }, names,
                Modifier.weight(260f), onGroup = { sectionById[it]?.let(onGroup) }, onActions = { categoryOptions = sectionById[it] })
            Box(Modifier.weight(458f).fillMaxHeight().clip(RoundedCornerShape(20.dp)).background(Mui.Card)) {
                LazyColumn(state = listState, modifier = Modifier.fillMaxSize().padding(end = 9.dp), contentPadding = PaddingValues(7.dp)) {
                    if (channels.isEmpty()) item {
                        MuiText(muiEmptyChannelsText(), size = 17, modifier = Modifier.padding(12.dp))
                        onRefresh?.let { MuiPill(stringResource(Res.string.livetv_update_now), false, onClick = it) }
                    }
                    items(channels, key = { it.key }) { channel ->
                        val listing = listingFor(channel.key, now, generation)
                        ChannelRow(channel, listOfNotNull(listing?.now), now, playing = false, favorite = channel.key in favorites,
                            quality = user.channelQuality[ChannelPlacement.baseKeyOf(channel.key)].takeIf { settings.showQualityBadges },
                            requester = null, settings = settings, modifier = Modifier.testTag("modern-browser-channel:${channel.key}"), onOk = { onPlay(channel, listing?.now?.title) },
                            onLong = { options = channel }, onFocus = { selection.value = channel })
                    }
                }
                if (listState.canScrollForward) ListFade(Modifier.align(Alignment.BottomCenter))
            NuvioDesktopVerticalScrollbar(listState, Modifier.align(Alignment.CenterEnd).fillMaxHeight())
            }
            if (settings.showProgramDetails) PreviewInfo(selection, byKey, channels.firstOrNull(), now, generation,
                onPlay, onOpenGuide, { options = it }, Modifier.weight(387f), listingFor)
        }
        if (options != null || categoryOptions != null || archive != null) MuiLiveTvOverlay {
            options?.let { ch ->
                MuiChannelOptions(ch, favorite = ch.key in favorites, now = now, onClose = { options = null }, onMore = { options = null; onChannelActions(ch) },
                    onPast = { options = null; archive = ch }.takeIf { ch.catchup != null },
                onRestart = { program -> options = null; onReplay(ch, program) }, onPlay = {
                        options = null; onPlay(ch, null)
                    })
            }
            categoryOptions?.let { section ->
                MuiCategoryOptions(section, onClose = { categoryOptions = null }, onManage = { categoryOptions = null; onGroupActions(section) },
                    onFavorites = ({ categoryOptions = null; onPickFavorites(section) }).takeIf { section.channels.isNotEmpty() })
            }
            archive?.let { channel -> MuiArchiveSheet(channel, now, onClose = { archive = null }, onReplay = { p -> archive = null; onReplay(channel, p) }) }
        }
    }
}

@Composable
private fun ListFade(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(24.dp).background(Brush.verticalGradient(listOf(Color.Transparent, Mui.Card))))
}

@Composable
private fun muiEmptyChannelsText(): String = stringResource(Res.string.livetv_no_results)

@Composable
private fun PreviewInfo(selection: State<LiveChannel?>, byKey: Map<String, LiveChannel>, first: LiveChannel?, now: Long, generation: Int,
    onPlay: (LiveChannel, String?) -> Unit, onOpenGuide: () -> Unit, onOptions: (LiveChannel) -> Unit, modifier: Modifier, listingFor: @Composable (String, Long, Int) -> NowNext?) {
    val channel = byKey[selection.value?.key] ?: first
    val listing = channel?.let { listingFor(it.key, now, generation) }
    Column(modifier.fillMaxHeight().clip(RoundedCornerShape(20.dp)).background(Mui.Card).padding(14.dp)) {
        if (channel != null) {
            MuiBrowseArtwork(channel, listing?.now, Modifier.fillMaxWidth().aspectRatio(16f / 9f))
            Spacer(Modifier.height(14.dp))
            MuiShowText(channel, listing?.now, now, detailsLines = 4)
            Spacer(Modifier.height(12.dp))
            val horizontal = rememberScrollState()
            Row(Modifier.fillMaxWidth().onDesktopHorizontalWheel { horizontal.dispatchRawDelta(it) }.horizontalScroll(horizontal),
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MuiTopRound(Icons.Filled.PlayArrow, stringResource(Res.string.livetv_tv_guide_watch_channel)) { onPlay(channel, listing?.now?.title) }
                MuiTopRound(Icons.Filled.MoreHoriz, stringResource(Res.string.mui_options), modifier = Modifier.testTag("modern-browser-options")) { onOptions(channel) }
                MuiTopRound(Icons.Filled.CalendarViewDay, stringResource(Res.string.mui_guide), onClick = onOpenGuide)
            }
        } else MuiText(stringResource(Res.string.livetv_no_results), size = 18)
    }
}

internal fun categoryIcon(title: String): ImageVector {
    val t = title.lowercase()
    return when {
        listOf("sport", "football", "soccer", "match", "liga", "premier", "nba", "nfl", "ufc", "dazn", "bein").any { it in t } -> Icons.Filled.SportsSoccer
        listOf("movie", "cinema", "film", "vod").any { it in t } -> Icons.Filled.Movie
        listOf("news", "info", "actualit").any { it in t } -> Icons.Filled.Info
        listOf("kid", "child", "cartoon", "junior", "anime").any { it in t } -> Icons.Filled.ChildCare
        listOf("music", "musique", "mtv", "hits").any { it in t } -> Icons.Filled.MusicNote
        listOf("radio").any { it in t } -> Icons.Filled.Radio
        listOf("doc", "discovery", "nature", "history", "explor").any { it in t } -> Icons.Filled.Explore
        listOf("world", "global", "inter", "4k", "uhd", "hd").any { it in t } -> Icons.Filled.Public
        else -> Icons.Filled.Tv
    }
}

@Composable
private fun CategoryRow(
    g: ChannelGroup?,
    selected: Boolean,
    requester: FocusRequester?,
    modifier: Modifier = Modifier,
    /** Show Channel Counts (Settings › Live TV › Groups). */
    showCount: Boolean = true,
    /** Group icons (Settings › Live TV › Groups): the flag or icon in front of the name. */
    showIcon: Boolean = true,
    onOk: () -> Unit,
    onLong: (() -> Unit)?,
    guide: Boolean = false,
) {
    MuiFocusBox(
        modifier.fillMaxWidth().then(if (guide) Modifier.height(64.dp).padding(vertical = 4.dp, horizontal = 2.dp) else Modifier), shape = RoundedCornerShape(14.dp), scale = 1f, ring = false,
        requester = requester, onClick = onOk, onLong = onLong, fill = Mui.Focus,
    ) { focused ->
        val lit = selected || focused
        val accent = Mui.accent
        Row(
            Modifier.fillMaxWidth().then(if (guide) Modifier.fillMaxHeight() else Modifier.height(48.dp)).clip(RoundedCornerShape(14.dp))
                // The category you are in stays tinted in the accent colour with a bar at its edge,
                // whichever list the cursor is in.
                .background(if (selected) accent.copy(alpha = 0.16f) else Color.Transparent)
                .drawBehind {
                    if (selected) {
                        drawRoundRect(
                            accent, Offset(0f, size.height * 0.24f), Size(4.dp.toPx(), size.height * 0.52f),
                            androidx.compose.ui.geometry.CornerRadius(2.dp.toPx(), 2.dp.toPx()),
                        )
                    }
                }
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // A 24 px slot so every name lines up: Search / Favorites / Recents / All channels have
            // their own icon, countries their flag, everything else an icon picked from its name.
            if (showIcon) Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
                val tint = if (lit) Mui.Text else Mui.Dim
                when (g?.id) {
                    null, ChannelGroup.SEARCH -> Icon(Icons.Filled.Search, null, tint = tint, modifier = Modifier.size(22.dp))
                    ChannelGroup.FAVORITES -> Icon(Icons.Filled.Star, null, tint = Mui.Star, modifier = Modifier.size(22.dp))
                    ChannelGroup.RECENT -> Icon(Icons.Filled.History, null, tint = tint, modifier = Modifier.size(22.dp))
                    ChannelGroup.ALL -> Icon(Icons.Filled.GridView, null, tint = tint, modifier = Modifier.size(20.dp))
                    else -> {
                        val title = g?.title.orEmpty()
                        val flag = ModernPrefs.flags && MuiFlags.detect(title) != null
                        if (flag) MuiFlagFor(title, 24.dp)
                        else Icon(categoryIcon(title), null, tint = tint, modifier = Modifier.size(21.dp))
                    }
                }
            }
            if (showIcon) Spacer(Modifier.width(15.dp))
            MuiText(
                when (g?.id) { null -> stringResource(Res.string.mui_search); ChannelGroup.RECENT -> stringResource(Res.string.mui_recents); else -> g?.title.orEmpty() },
                size = 17, weight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                color = if (lit) Mui.Text else Mui.Dim, modifier = Modifier.weight(1f),
            )
            if (g?.locked == true) Icon(Icons.Filled.Lock, null, tint = Mui.Dim, modifier = Modifier.padding(end = 6.dp).size(15.dp))
            if (g != null && showCount) MuiText("${g.count}", Modifier.padding(start = if (guide) 10.dp else 0.dp), size = 16, weight = FontWeight.SemiBold, color = Mui.Dim)
        }
    }
}

@Composable
private fun ChannelRow(
    ch: LiveChannel,
    list: List<EpgProgram>?,
    now: Long,
    playing: Boolean,
    favorite: Boolean,
    quality: String? = null,
    requester: FocusRequester?,
    modifier: Modifier = Modifier,
    /** Show Channel Numbers / Logos / Names (Settings › Live TV › Channels). */
    settings: com.nuvio.app.features.livetv.model.LiveTvSettings = com.nuvio.app.features.livetv.model.LiveTvSettings(),
    onOk: () -> Unit,
    onLong: () -> Unit,
    onFocus: () -> Unit,
) {
    val cur = list?.firstOrNull { now >= it.startMs && now < it.stopMs }
    MuiFocusBox(
        modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp), scale = 1f, ring = false,
        requester = requester, onClick = onOk, onLong = onLong, fill = Mui.Focus,
        onFocusChange = { if (it) onFocus() },
    ) { focused ->
        val accent = Mui.accent
        Row(
            Modifier.fillMaxWidth().height(52.dp).clip(RoundedCornerShape(14.dp))
                .background(if (playing) accent.copy(alpha = 0.16f) else Color.Transparent)
                .drawBehind {
                    // The cursor: a bold accent bar at the row's edge while you browse channels.
                    if (focused) {
                        drawRoundRect(
                            accent, Offset(0f, size.height * 0.18f), Size(5.dp.toPx(), size.height * 0.64f),
                            androidx.compose.ui.geometry.CornerRadius(2.5.dp.toPx(), 2.5.dp.toPx()),
                        )
                    }
                }
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (settings.showChannelNumbers) MuiText("${ch.number}", size = 16, weight = FontWeight.Medium, color = Mui.Dim, modifier = Modifier.width(57.dp))
            if (settings.showChannelLogos) {
                MuiLogo(ch.logo, 42.dp, name = ch.name)
                Spacer(Modifier.width(15.dp))
            }
            Column(Modifier.weight(1f)) {
                // Names off: the show on now takes the first line (numbers and logos say which channel it is).
                if (settings.showChannelNames) Row(verticalAlignment = Alignment.CenterVertically) {
                    MuiText(ch.name, size = 17, weight = FontWeight.SemiBold, maxLines = if (settings.twoLineChannelNames && cur == null) 2 else 1, modifier = Modifier.weight(1f, fill = false))
                    // Catch-up channels: a small replay mark after the name (board 42).
                    if (ch.catchup != null) Icon(Icons.Filled.History, null, tint = Mui.Dim, modifier = Modifier.padding(start = 6.dp).size(15.dp))
                }
                // "(New)", "New:", "Live:" in the title become NEW / LIVE tags, as in the guide.
                if (cur != null) Row(verticalAlignment = Alignment.CenterVertically) {
                    val marks = cur.title
                    MuiText(marks, size = if (settings.showChannelNames) 15 else 17, color = if (settings.showChannelNames) Mui.Dim else Mui.Text, modifier = Modifier.weight(1f, fill = false))
                }
                // Nothing listed and names off: the channel's name, so the row is never blank.
                else if (!settings.showChannelNames) MuiText(ch.name, size = 17, weight = FontWeight.SemiBold, color = if (settings.showChannelLogos) Mui.Dim else Mui.Text)
            }
            if (favorite) Icon(Icons.Filled.Star, null, tint = Mui.Star, modifier = Modifier.padding(start = 8.dp).size(20.dp))
            if (playing) MuiPlayingBars(Modifier.padding(start = 10.dp), color = accent, size = 22.dp)
            // SD / HD / FHD / 4K at the right end, from the last real picture size of this channel.
            if (quality != null) MuiQualityBadge(quality, focused, Modifier.padding(start = 10.dp))
        }
    }
}

/** A small outlined tag; always the last thing in a channel row so the tags line up. */
@Composable
internal fun MuiQualityBadge(text: String, emphasised: Boolean, modifier: Modifier = Modifier) {
    val c = if (emphasised) Mui.Text else Mui.Dim
    Box(
        modifier.border(1.dp, c.copy(alpha = 0.7f), RoundedCornerShape(5.dp)).padding(horizontal = 6.dp, vertical = 1.dp),
        contentAlignment = Alignment.Center,
    ) { MuiText(text, size = 12, weight = FontWeight.Bold, color = c) }
}
