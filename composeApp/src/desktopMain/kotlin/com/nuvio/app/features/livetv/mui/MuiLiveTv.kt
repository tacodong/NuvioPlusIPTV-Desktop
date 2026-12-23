// Ported from Nuvio + IPTV for Android TV: livetv/mui/MuiLiveTv.kt (GPL-3.0-only).
package com.nuvio.app.features.livetv.mui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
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
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import com.nuvio.app.features.livetv.data.NowNext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nuvio.app.core.ui.NuvioDesktopVerticalScrollbar
import com.nuvio.app.core.ui.PlatformBackHandler
import com.nuvio.app.features.livetv.data.LiveTvPreferences
import com.nuvio.app.features.livetv.model.*
import com.nuvio.app.features.livetv.modern.ModernPrefs
import com.nuvio.app.features.livetv.ui.*
import nuvio.composeapp.generated.resources.*
import nuvio.forkfeatures.livetv.TitleMarksRules
import org.jetbrains.compose.resources.stringResource

internal val LocalMuiLiveTvCovered = compositionLocalOf { false }

/** What the Guide and Channels pages share with the top bar above them. */
@Stable
internal class MuiLiveTvHost {
    var overlay by mutableStateOf<(@Composable () -> Unit)?>(null)
    /** Mouse controls of the page on show (playlist, day, Now), drawn in the bar's free space. */
    var controls by mutableStateOf<(@Composable () -> Unit)?>(null)
    /** The preview's width, which rises into the right end of the bar. */
    var previewWidth by mutableStateOf(0.dp)
    var search: (() -> Unit)? = null
}

internal val LocalMuiLiveTvHost = compositionLocalOf<MuiLiveTvHost?> { null }

/** Keeps [content] in one of the host's slots while the caller is on screen. */
@Composable
private fun HostSlot(host: MuiLiveTvHost, get: () -> (@Composable () -> Unit)?, set: ((@Composable () -> Unit)?) -> Unit, content: @Composable () -> Unit) {
    val latest by rememberUpdatedState(content)
    val render: @Composable () -> Unit = remember { { latest() } }
    DisposableEffect(host) {
        set(render)
        onDispose { if (get() === render) set(null) }
    }
}

@Composable
internal fun MuiLiveTvOverlay(content: @Composable () -> Unit) {
    val host = LocalMuiLiveTvHost.current
    if (host == null) content() else HostSlot(host, { host.overlay }, { host.overlay = it }, content)
}

/** Draws [content] in the top bar's free space; in place when there is no bar. */
@Composable
internal fun MuiTopBarControls(content: @Composable () -> Unit) {
    val host = LocalMuiLiveTvHost.current
    if (host == null) content() else HostSlot(host, { host.controls }, { host.controls = it }, content)
}

private val ToolsOrder = listOf(LiveTvModernAction.SETTINGS, LiveTvModernAction.RECORDINGS, LiveTvModernAction.MULTIVIEW, LiveTvModernAction.REFRESH)

@Composable
internal fun MuiLiveTvScreen(
    modifier: Modifier = Modifier, guide: Boolean, switchTab: () -> Unit,
    actions: List<LiveTvModernAction> = emptyList(), overflow: List<LiveTvModernAction> = emptyList(),
    onEscape: (() -> Unit)? = null, modalOpen: Boolean = false, content: @Composable ColumnScope.() -> Unit,
) {
    var display by remember { mutableStateOf(false) }
    var tools by remember { mutableStateOf(false) }
    val host = remember { MuiLiveTvHost() }
    val all = actions + overflow
    fun action(id: String) = all.firstOrNull { it.id == id }
    val search = action(LiveTvModernAction.SEARCH)
    host.search = search?.action
    val close = when {
        host.overlay != null -> null
        modalOpen -> null
        display -> ({ display = false })
        tools -> ({ tools = false })
        else -> onEscape ?: switchTab.takeIf { guide }
    }
    PlatformBackHandler(enabled = close != null, onBack = { close?.invoke() })
    // The canvas the TV app draws this page on. A window bigger than that shows more of it (see MuiScale).
    MuiTheme { MuiScale(designWidthDp = 1280f) {
        Box(modifier.muiScreenBackground().muiInput().onKeyEvent {
            if (it.key == Key.Escape && it.type == KeyEventType.KeyDown && close != null) { close(); true } else false
        }) {
            Column(Modifier.fillMaxSize().muiPageFrame().padding(bottom = if (guide) 4.dp else MuiMargin)) {
                val first = remember { FocusRequester() }
                LaunchedEffect(guide) { muiTakeFocus(first) }
                val reserved = if (guide && host.previewWidth > 0.dp) host.previewWidth + 20.dp else 0.dp
                Row(Modifier.muiTopBarRow().padding(end = reserved), verticalAlignment = Alignment.CenterVertically) {
                    MuiTopRound(Icons.Filled.CalendarMonth, stringResource(Res.string.mui_guide), selected = guide,
                        requester = first.takeIf { guide }, showName = guide) { if (!guide) switchTab() }
                    Spacer(Modifier.width(MuiTopBarGap))
                    MuiTopRound(Icons.Filled.Tv, stringResource(Res.string.mui_channels), selected = !guide,
                        requester = first.takeUnless { guide }, showName = !guide) { if (guide) switchTab() }
                    val toolsButton: @Composable () -> Unit = {
                        MuiTopRound(Icons.Filled.Tune, stringResource(Res.string.mui_guide_tools), modifier = Modifier.testTag("modern-tools-button")) { tools = true }
                    }
                    if (guide) {
                        Spacer(Modifier.width(MuiTopBarGap))
                        if (search != null) {
                            MuiRoundButton(search.icon, search.label, size = MuiTopBarHeight, onClick = search.action)
                            Spacer(Modifier.width(MuiTopBarGap))
                        }
                        toolsButton()
                        Spacer(Modifier.width(MuiTopBarClockGap))
                        BoxWithConstraints(Modifier.weight(1f)) {
                            val filters by LiveTvGuideFilters.selection.collectAsStateWithLifecycle()
                            val filtered = filters != GuideFilterSelection()
                            val compact = maxWidth < (if (host.controls != null) 500.dp else 205.dp) + (if (filtered) 90.dp else 0.dp)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                MuiLiveTvClock(compact)
                                if (filtered) MuiFocusBox(Modifier.padding(start = 6.dp).testTag("modern-filtered"), shape = RoundedCornerShape(8.dp), scale = 1f,
                                    onClick = { action(LiveTvModernAction.FILTERS)?.action?.invoke() }) { _ ->
                                    MuiText(stringResource(Res.string.livetv_guide_filtered), Modifier.padding(horizontal = 8.dp, vertical = 4.dp), size = 14, color = Mui.accent)
                                }
                                Box(Modifier.weight(1f).padding(start = 14.dp), contentAlignment = Alignment.CenterEnd) { host.controls?.invoke() }
                            }
                        }
                    } else {
                        Box(Modifier.weight(1f).padding(horizontal = 14.dp), contentAlignment = Alignment.CenterStart) { host.controls?.invoke() }
                        toolsButton()
                        Spacer(Modifier.width(MuiTopBarClockGap))
                        MuiLiveTvClock()
                    }
                }
                Spacer(Modifier.height(if (guide) 8.dp else 29.dp))
                CompositionLocalProvider(
                    LocalMuiLiveTvCovered provides (display || tools || modalOpen), LocalMuiLiveTvHost provides host,
                    LocalLiveTvTopBarSlot provides { slot -> MuiTopBarControls {
                        CompositionLocalProvider(LocalGuidePlaylistTrigger provides { label, open, rename -> MuiPlaylistPill(label, open, rename) }, content = slot)
                    } },
                ) { content() }
            }
            host.overlay?.invoke()
            if (display) MuiGuideDisplayPanel(onClose = { display = false }, startTab = if (guide) MuiDisplayTab.GUIDE else MuiDisplayTab.GROUPS,
                onSettings = action(LiveTvModernAction.SETTINGS)?.action)
            if (tools) {
                fun item(action: LiveTvModernAction, label: String = action.label, hint: String? = null) =
                    MuiItem(label, hint = hint, icon = action.icon) { tools = false; action.action() }
                // The TV's list in the TV's order, then what only this app has.
                val listed = ToolsOrder.mapNotNull(::action)
                val rest = all.filter { it !== search && it !in listed && it.id != LiveTvModernAction.FILTERS }
                val searchHint = stringResource(Res.string.mui_search_hint)
                val searchLabel = stringResource(Res.string.mui_search)
                MuiMenu(stringResource(Res.string.mui_live_tv), subtitle = stringResource(Res.string.mui_tools), items = buildList {
                    search?.let { add(item(it, searchLabel, searchHint)) }
                    add(MuiItem(stringResource(Res.string.mui_disp_title), hint = stringResource(Res.string.mui_disp_hint), icon = Icons.Filled.Tune) { tools = false; display = true })
                    listed.forEach { add(item(it)) }
                    rest.forEach { add(item(it)) }
                }, onClose = { tools = false })
            }
        }
    } }
}

/** "Tue 22 Dec · 7:50 PM", or just the time when there is little room. */
@Composable
private fun MuiLiveTvClock(compact: Boolean = false) {
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            value = System.currentTimeMillis()
            kotlinx.coroutines.delay(60_000L - value % 60_000L + 50L)
        }
    }
    val time = formatClock(now, Mui.use24h)
    val day = java.time.Instant.ofEpochMilli(now).atZone(java.time.ZoneId.systemDefault()).format(java.time.format.DateTimeFormatter.ofPattern("EEE d MMM"))
    MuiBarClock(if (compact) time else "$day · $time")
}

/** The playlist on show, in the top bar. A click lists the playlists; a right click renames this one where that is offered. */
@Composable
internal fun MuiPlaylistPill(label: String, open: () -> Unit, rename: (() -> Unit)?) {
    MuiFocusBox(Modifier.widthIn(max = 240.dp).height(MuiTopBarHeight).testTag("modern-guide-playlist"),
        shape = RoundedCornerShape(50), scale = 1f, onClick = open, onLong = rename) { _ ->
        Row(Modifier.fillMaxHeight().background(Mui.Card, RoundedCornerShape(50)).padding(horizontal = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            MuiText(label, Modifier.weight(1f, fill = false), size = 15)
            Icon(Icons.Filled.ExpandMore, null, Modifier.size(18.dp), tint = Mui.Dim)
        }
    }
}

/** One row of a group list: a group, or a playlist's heading. */
internal data class MuiGroupEntry(val key: String, val group: ChannelGroup?, val source: String? = null, val name: String = "", val count: Int = 0)

/** Groups under their playlist's heading when there are several playlists; built-in and your own groups stay on top. */
internal fun muiGroupEntries(groups: List<ChannelGroup>, headings: Boolean, collapsed: Set<String>, names: Map<String, String>): List<MuiGroupEntry> {
    val sources = groups.mapNotNull { it.sourceId }.distinct()
    if (!headings || sources.size < 2) return groups.map { MuiGroupEntry(it.id, it) }
    return buildList {
        groups.filter { it.sourceId == null }.forEach { add(MuiGroupEntry(it.id, it)) }
        for (source in sources) {
            val mine = groups.filter { it.sourceId == source }
            add(MuiGroupEntry("playlist:$source", null, source, names[source] ?: source, mine.size))
            if (source !in collapsed) mine.forEach { add(MuiGroupEntry(it.id, it)) }
        }
    }
}

/** The categories of the Channels tab. */
@Composable
private fun MuiCategoryList(
    groups: List<ChannelGroup>, selected: String?, playlistNames: Map<String, String>, settings: LiveTvSettings, modifier: Modifier,
    onGroup: (String) -> Unit, onActions: (String) -> Unit,
) {
    var collapsed by remember { mutableStateOf(emptySet<String>()) }
    val headings = settings.groupPlaylistHeadings
    val entries = remember(groups, playlistNames, headings, collapsed) { muiGroupEntries(groups, headings, collapsed, playlistNames) }
    val search = LocalMuiLiveTvHost.current?.search
    val scroll = rememberLazyListState((entries.indexOfFirst { it.key == selected } - 4).coerceAtLeast(0))
    Box(modifier.fillMaxHeight().muiCard()) {
        LazyColumn(state = scroll, modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(5.dp),
            contentPadding = PaddingValues(start = 8.dp, end = 8.dp, top = 7.dp, bottom = 40.dp)) {
            if (search != null) item(key = ChannelGroup.SEARCH) {
                CategoryRow(null, false, Modifier.testTag("modern-category-search"), showIcon = settings.groupIcons, onOk = search, onLong = null)
            }
            items(entries, key = { it.key }) { e ->
                val group = e.group
                if (group == null) {
                    val source = e.source.orEmpty()
                    MuiPlaylistHeading(e, folded = source in collapsed, holdsSelected = groups.any { it.id == selected && it.sourceId == source }, height = 48.dp) {
                        collapsed = if (source in collapsed) collapsed - source else collapsed + source
                    }
                } else CategoryRow(group, group.id == selected, Modifier.testTag("modern-category:${group.id}").semantics { this.selected = group.id == selected },
                    showCount = settings.showGroupCounts, showIcon = settings.groupIcons, onOk = { onGroup(group.id) },
                    onLong = { onActions(group.id) }.takeUnless { group.id == ChannelGroup.ALL })
            }
        }
        if (scroll.canScrollForward) ListFade(Modifier.align(Alignment.BottomCenter))
        NuvioDesktopVerticalScrollbar(scroll, Modifier.align(Alignment.CenterEnd).padding(vertical = 20.dp).fillMaxHeight())
    }
}

/** A playlist's heading in a group list: a click folds it. */
@Composable
internal fun MuiPlaylistHeading(e: MuiGroupEntry, folded: Boolean, holdsSelected: Boolean, height: Dp, modifier: Modifier = Modifier, onToggle: () -> Unit) {
    MuiFocusBox(modifier.fillMaxWidth(), scale = 1f, shape = RoundedCornerShape(14.dp), ring = false, fill = Mui.Focus, onClick = onToggle) { focused ->
        val color = if (focused) Mui.Text else Mui.accent
        Row(Modifier.fillMaxWidth().height(height).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(if (folded) Icons.AutoMirrored.Filled.KeyboardArrowRight else Icons.Filled.KeyboardArrowDown, null, Modifier.size(20.dp), tint = color)
            Spacer(Modifier.width(10.dp))
            MuiText(e.name.uppercase(), Modifier.weight(1f), size = 14, color = color)
            // Folded with the group you are in inside it: a dot, so you can tell where it went.
            MuiText(if (folded && holdsSelected) "•" else "${e.count}", Modifier.padding(start = 10.dp), size = 14, color = Mui.Dim)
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

/** What plays in the Channels card or the guide's info panel: a click starts a channel there, another one opens it full screen. */
@Composable
internal fun rememberMuiPreview(on: Boolean, covered: Boolean): DesktopGuidePreviewState {
    val preview = remember { DesktopGuidePreviewState() }
    DisposableEffect(preview) { onDispose { preview.release {} } }
    LaunchedEffect(on) { if (!on) preview.release {} }
    LaunchedEffect(covered) { preview.covered = covered }
    LaunchedEffect(preview.channel) {
        if (preview.channel == null) return@LaunchedEffect
        preview.touched()
        while (true) {
            kotlinx.coroutines.delay(10_000)
            if (preview.idleFor(120_000)) {
                preview.release {}
                preview.pausedIdle = true
                break
            }
        }
    }
    return preview
}

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
internal fun MuiBrowse(
    sections: List<LiveGroupSection>, selected: LiveGroupSection?, results: List<LiveChannel>?,
    favorites: Set<String>, now: Long, generation: Int, listState: LazyListState, names: Map<String, String>,
    onGroup: (LiveGroupSection) -> Unit, onGroupActions: (LiveGroupSection) -> Unit, onPickFavorites: (LiveGroupSection) -> Unit,
    onPlay: (LiveChannel, String?) -> Unit, onChannelActions: (LiveChannel) -> Unit,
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
    val previewOn = DesktopGuidePreviewSetting.supported && DesktopGuidePreviewSetting.enabled.collectAsState().value
    val preview = rememberMuiPreview(previewOn, LocalMuiLiveTvCovered.current || options != null || categoryOptions != null || archive != null)
    fun play(channel: LiveChannel, title: String?) = preview.release { onPlay(channel, title) }
    fun choose(channel: LiveChannel, title: String?) {
        if (previewOn && preview.channel?.key != channel.key) preview.start(channel) else play(channel, title)
    }
    Box(Modifier.fillMaxSize().onPointerEvent(PointerEventType.Move) { preview.touched() }) {
        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(17.dp)) {
            if (sections.isNotEmpty()) MuiCategoryList(sections.map { it.group }, selected?.group?.id.takeUnless { results != null }, names, settings,
                Modifier.weight(260f), onGroup = { sectionById[it]?.let(onGroup) }, onActions = { categoryOptions = sectionById[it] })
            Box(Modifier.weight(458f).fillMaxHeight().muiCard()) {
                if (channels.isEmpty()) Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    MuiText(stringResource(if (results != null) Res.string.livetv_no_results else Res.string.mui_no_channels_here), size = 17, color = Mui.Dim, maxLines = 6)
                    onRefresh?.let { MuiPill(stringResource(Res.string.livetv_update_now), false, onClick = it, off = Mui.Raised) }
                }
                LazyColumn(state = listState, modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(3.dp),
                    contentPadding = PaddingValues(start = 8.dp, end = 8.dp, top = 6.dp, bottom = 40.dp)) {
                    items(channels, key = { it.key }) { channel ->
                        val listing = listingFor(channel.key, now, generation)
                        ChannelRow(channel, listing?.now, playing = settings.markPlayingChannel && preview.channel?.key == channel.key, favorite = channel.key in favorites,
                            quality = muiQuality(channel, user.channelQuality, settings.showQualityBadges),
                            settings = settings, modifier = Modifier.testTag("modern-browser-channel:${channel.key}"), onOk = { choose(channel, listing?.now?.title) },
                            onLong = { options = channel }, onFocus = { selection.value = channel })
                    }
                }
                if (listState.canScrollForward) ListFade(Modifier.align(Alignment.BottomCenter))
                NuvioDesktopVerticalScrollbar(listState, Modifier.align(Alignment.CenterEnd).padding(vertical = 20.dp).fillMaxHeight())
            }
            // The channel that is playing here; until one is, the one under the highlight.
            PreviewInfo({ preview.channel ?: byKey[selection.value?.key] ?: channels.firstOrNull() }, preview.takeIf { previewOn }, user.channelQuality, now, generation,
                settings.use24HourClock, onPast = { archive = it }, onOptions = { options = it }, Modifier.weight(387f), listingFor)
        }
        if (options != null || categoryOptions != null || archive != null) MuiLiveTvOverlay {
            options?.let { ch ->
                MuiChannelOptions(ch, favorite = ch.key in favorites, now = now, onClose = { options = null }, onMore = { options = null; preview.release { onChannelActions(ch) } },
                    onPast = { options = null; archive = ch }.takeIf { ch.catchup != null },
                    onRestart = { program -> options = null; preview.release { onReplay(ch, program) } }, onPlay = { options = null; play(ch, null) })
            }
            categoryOptions?.let { section ->
                MuiCategoryOptions(section, onClose = { categoryOptions = null }, onManage = { categoryOptions = null; onGroupActions(section) },
                    onFavorites = ({ categoryOptions = null; onPickFavorites(section) }).takeIf { section.channels.isNotEmpty() })
            }
            archive?.let { channel -> MuiArchiveSheet(channel, now, onClose = { archive = null }, onReplay = { p -> archive = null; preview.release { onReplay(channel, p) } }) }
        }
    }
}

/** A channel's quality badge: what it last played at, else what its name or group announces. */
@Composable
internal fun muiQuality(channel: LiveChannel, played: Map<String, String>, on: Boolean): String? {
    if (!on) return null
    val measured = GuideQuality.lastPlayed(channel, played)
    return remember(channel, measured) { GuideQuality.badge(channel, measured) }
}

/** The soft fade where the lists run off the bottom of their card. */
@Composable
private fun ListFade(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(70.dp).background(Brush.verticalGradient(listOf(Color.Transparent, Mui.Card))))
}

/** 75 dp on TV; this app's font is a little wider ("12:00 PM"). */
private val PreviewTimeColumn = 82.dp

@Composable
private fun PreviewInfo(channelOf: () -> LiveChannel?, preview: DesktopGuidePreviewState?, played: Map<String, String>, now: Long, generation: Int, use24h: Boolean,
    onPast: (LiveChannel) -> Unit, onOptions: (LiveChannel) -> Unit, modifier: Modifier, listingFor: @Composable (String, Long, Int) -> NowNext?) {
    val channel = channelOf()
    val listing = channel?.let { listingFor(it.key, now, generation) }
    val playing = preview?.channel != null
    Column(modifier.fillMaxHeight().muiCard().padding(12.dp)) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(14.dp)).background(Color.Black)) {
            if (playing) DesktopGuidePreviewWindow(preview!!, RoundedCornerShape(14.dp))
            else if (channel != null) MuiBrowseArtwork(channel, listing?.now, Modifier.fillMaxSize())
        }
        Spacer(Modifier.height(14.dp))
        if (channel == null) {
            MuiText(stringResource(Res.string.mui_pick_a_channel_to_watch), Modifier.padding(horizontal = 6.dp), size = 17)
            return@Column
        }
        val cur = listing?.now
        val next = listing?.next
        if (cur == null && next == null) Column(Modifier.fillMaxWidth().padding(horizontal = 6.dp)) {
            MuiText(channel.name, size = 17, maxLines = 2)
            MuiText(stringResource(Res.string.mui_no_guide_for_this_channel), Modifier.padding(top = 4.dp), size = 14, color = Mui.Dim)
        } else Row {
            Column(Modifier.width(PreviewTimeColumn)) {
                if (cur != null) {
                    MuiText(formatClock(cur.startMs, use24h), size = 15)
                    MuiLiveTag(Modifier.padding(top = 6.dp), text = stringResource(Res.string.livetv_tv_guide_live_tag))
                }
            }
            Column(Modifier.weight(1f)) {
                if (cur != null) MarkedTitle(cur.title, 17, Mui.Text, Modifier.testTag("modern-show-title"), maxLines = 2, live = false)
                else MuiText(stringResource(Res.string.mui_no_guide_for_this_channel), size = 17, maxLines = 2)
                MuiText(listOfNotNull(cur?.category?.takeIf { it.isNotBlank() }, channel.name).joinToString(" · "), Modifier.padding(top = 2.dp), size = 14, color = Mui.Dim)
                if (cur != null) {
                    MuiProgress(cur.progress(now), Modifier.padding(top = 10.dp), height = 4.dp)
                    MuiText(stringResource(Res.string.livetv_tv_guide_minutes_left, muiMinutesLeft(cur, now)), Modifier.padding(top = 6.dp), size = 14, color = Mui.Dim)
                }
            }
        }
        if (next != null) {
            Box(Modifier.padding(top = 14.dp, bottom = 14.dp, start = PreviewTimeColumn).fillMaxWidth().height(1.dp).background(Mui.Line))
            Row {
                Column(Modifier.width(PreviewTimeColumn)) {
                    MuiText(formatClock(next.startMs, use24h), size = 15, color = Mui.Dim)
                    MuiNextTag(Modifier.padding(top = 6.dp))
                }
                Column(Modifier.weight(1f)) {
                    MarkedTitle(next.title, 17, Mui.Dim)
                    next.category?.takeIf { it.isNotBlank() }?.let { MuiText(it, Modifier.padding(top = 2.dp), size = 14, color = Mui.Dim) }
                }
            }
        }
        Spacer(Modifier.weight(1f))
        Row(Modifier.padding(start = 6.dp, end = 4.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            // Beside both buttons there is no room left for the hint.
            if (channel.catchup == null) MuiText(stringResource(Res.string.modern_channel_context), Modifier.weight(1f), size = 14, color = Mui.Dim, maxLines = 2)
            else Spacer(Modifier.weight(1f))
            channel.catchup?.let {
                Spacer(Modifier.width(12.dp))
                MuiPill(stringResource(Res.string.mui_past_pill, it.days.coerceIn(1, 14)), false, vector = Icons.Filled.History, height = 42.dp, off = Mui.Raised, onClick = { onPast(channel) })
            }
            Spacer(Modifier.width(12.dp))
            MuiPill(stringResource(Res.string.mui_options), false, modifier = Modifier.testTag("modern-browser-options"), vector = Icons.Filled.MoreHoriz,
                height = 42.dp, off = Mui.Raised, onClick = { onOptions(channel) })
        }
    }
}

internal fun muiMinutesLeft(program: EpgProgram, now: Long): Int = ((program.stopMs - now + 59_999) / 60_000).toInt().coerceAtLeast(0)

/** A show's name with its provider's LIVE / NEW marks as small tags after it. */
@Composable
internal fun MarkedTitle(title: String, size: Int, color: Color, modifier: Modifier = Modifier, maxLines: Int = 1, marquee: Boolean = false, live: Boolean = true) {
    val marks = muiTitleMarks(title)
    Row(verticalAlignment = Alignment.CenterVertically) {
        MuiText(marks.title, modifier.weight(1f, fill = false), size = size, color = color, maxLines = maxLines, marquee = marquee)
        if (live && marks.live) GuideTitleTag(stringResource(Res.string.livetv_tv_guide_live_tag), Mui.Live)
        if (marks.isNew) GuideTitleTag(stringResource(Res.string.iptv_panel_new), Mui.accent)
    }
}

@Composable
internal fun muiTitleMarks(title: String) = remember(title) { TitleMarksRules.titleMarks(title) }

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
    modifier: Modifier = Modifier,
    /** Show Channel Counts (Settings › Live TV › Groups). */
    showCount: Boolean = true,
    /** Group icons (Settings › Live TV › Groups): the flag or icon in front of the name. */
    showIcon: Boolean = true,
    onOk: () -> Unit,
    onLong: (() -> Unit)?,
) {
    MuiFocusBox(
        modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp), scale = 1f, ring = false,
        onClick = onOk, onLong = onLong, fill = Mui.Focus,
    ) { focused ->
        val lit = selected || focused
        val accent = Mui.accent
        Row(
            Modifier.fillMaxWidth().height(48.dp).clip(RoundedCornerShape(14.dp))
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
            if (showIcon) {
                MuiGroupIcon(g, lit)
                Spacer(Modifier.width(15.dp))
            }
            MuiText(
                when (g?.id) { null -> stringResource(Res.string.mui_search); ChannelGroup.RECENT -> stringResource(Res.string.mui_recents); else -> g?.title.orEmpty() },
                size = 17, weight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                color = if (lit) Mui.Text else Mui.Dim, modifier = Modifier.weight(1f),
            )
            if (g?.locked == true) Icon(Icons.Filled.Lock, null, tint = Mui.Dim, modifier = Modifier.padding(end = 6.dp).size(15.dp))
            if (g != null && showCount) MuiText("${g.count}", Modifier.padding(start = 10.dp), size = 16, weight = FontWeight.SemiBold, color = Mui.Dim)
        }
    }
}

/**
 * A 24 dp slot so every name lines up: Search / Favorites / Recents / All channels have their own icon, countries their
 * flag, everything else an icon picked from its name.
 */
@Composable
internal fun MuiGroupIcon(g: ChannelGroup?, lit: Boolean) {
    Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
        val tint = if (lit) Mui.Text else Mui.Dim
        when (g?.id) {
            null, ChannelGroup.SEARCH -> Icon(Icons.Filled.Search, null, tint = tint, modifier = Modifier.size(22.dp))
            ChannelGroup.FAVORITES -> Icon(Icons.Filled.Star, null, tint = Mui.Star, modifier = Modifier.size(22.dp))
            ChannelGroup.RECENT -> Icon(Icons.Filled.History, null, tint = tint, modifier = Modifier.size(22.dp))
            ChannelGroup.ALL -> Icon(Icons.Filled.GridView, null, tint = tint, modifier = Modifier.size(20.dp))
            else -> if (ModernPrefs.flags && MuiFlags.detect(g.title) != null) MuiFlagFor(g.title, 24.dp)
                else Icon(categoryIcon(g.title), null, tint = tint, modifier = Modifier.size(21.dp))
        }
    }
}

@Composable
private fun ChannelRow(
    ch: LiveChannel,
    cur: EpgProgram?,
    playing: Boolean,
    favorite: Boolean,
    quality: String? = null,
    modifier: Modifier = Modifier,
    /** Show Channel Numbers / Logos / Names (Settings › Live TV › Channels). */
    settings: LiveTvSettings,
    onOk: () -> Unit,
    onLong: () -> Unit,
    onFocus: () -> Unit,
) {
    MuiFocusBox(
        modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp), scale = 1f, ring = false,
        onClick = onOk, onLong = onLong, fill = Mui.Focus,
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
                if (cur != null) MarkedTitle(cur.title, if (settings.showChannelNames) 15 else 17, if (settings.showChannelNames) Mui.Dim else Mui.Text, marquee = focused)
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
