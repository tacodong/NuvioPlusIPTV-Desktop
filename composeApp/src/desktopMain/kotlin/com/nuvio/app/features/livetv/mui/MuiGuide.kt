// Ported from Nuvio + IPTV for Android TV: livetv/mui/MuiGuide.kt (GPL-3.0-only).
package com.nuvio.app.features.livetv.mui

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nuvio.app.core.ui.NuvioDesktopVerticalScrollbar
import com.nuvio.app.core.ui.onDesktopHorizontalWheel
import com.nuvio.app.features.livetv.data.LiveTvPreferences
import com.nuvio.app.features.livetv.data.LiveTvRepository
import com.nuvio.app.features.livetv.model.*
import com.nuvio.app.features.livetv.player.LiveTvCatchup
import com.nuvio.app.features.livetv.record.RecordingRules
import com.nuvio.app.features.livetv.ui.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import nuvio.composeapp.generated.resources.*
import org.jetbrains.compose.resources.stringResource
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

private val NameWidth = 313.dp
private val RowHeight = 64.dp
private val MinuteWidth = 5.5.dp
private const val Minute = 60_000L
private const val Slot = 30 * Minute

private data class GuideCell(val start: Long, val stop: Long, val program: EpgProgram? = null)
private data class GuideSelection(val channel: LiveChannel, val program: EpgProgram?)

private fun guideCells(programs: List<EpgProgram>, first: Long, end: Long): List<GuideCell> = buildList {
    var cursor = first
    for (program in programs) {
        val from = maxOf(cursor, program.startMs)
        val to = minOf(end, program.stopMs)
        if (to <= from) continue
        if (from > cursor) add(GuideCell(cursor, from))
        add(GuideCell(from, to, program))
        cursor = to
    }
    if (cursor < end) add(GuideCell(cursor, end))
}

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
internal fun MuiGuide(
    channels: List<LiveChannel>, programs: Map<String, List<EpgProgram>>, favorites: Set<String>,
    gridStart: Long, gridEnd: Long, now: Long, scroll: ScrollState, rows: LazyListState,
    groups: List<ChannelGroup>, group: String?, names: Map<String, String>, onGroup: (String) -> Unit,
    onPlay: (LiveChannel) -> Unit, onProgram: (LiveChannel, EpgProgram) -> Unit, onOptions: (LiveChannel) -> Unit,
    onReplay: (LiveChannel, EpgProgram) -> Unit, modifier: Modifier = Modifier, empty: String? = null,
    onViewport: (Long) -> Unit = {}, corner: @Composable () -> Unit = {},
    loadDetails: suspend (String, Long) -> EpgProgram? = LiveTvRepository::programDetails,
) {
    val settings by LiveTvPreferences.settings.collectAsStateWithLifecycle()
    val user by LiveTvPreferences.userState.collectAsStateWithLifecycle()
    val selection = remember(group, channels) { mutableStateOf<GuideSelection?>(null) }
    var showGroups by rememberSaveable { mutableStateOf(true) }
    var showDates by remember { mutableStateOf(false) }
    var channelMenu by remember { mutableStateOf<LiveChannel?>(null) }
    var programMenu by remember { mutableStateOf<GuideSelection?>(null) }
    var archive by remember { mutableStateOf<LiveChannel?>(null) }
    val zoom = LocalMuiK.current
    val density = LocalDensity.current
    // The shared screen's scroll is in unscaled 216dp/hour units; the drawn axis uses Modern geometry.
    val scrollPxPerMs = with(density) { LiveTvWideGuideHourWidth.toPx() } / zoom / (60 * Minute)
    val drawPxPerMs = with(density) { MinuteWidth.toPx() } / Minute
    val scope = rememberCoroutineScope()
    val preview = remember { DesktopGuidePreviewState() }
    val previewOn = settings.showProgramDetails && DesktopGuidePreviewSetting.supported && DesktopGuidePreviewSetting.enabled.collectAsState().value
    DisposableEffect(preview) { onDispose { preview.release {} } }
    LaunchedEffect(previewOn) { if (!previewOn) preview.release {} }
    val lastActivity = remember { longArrayOf(0L) }
    LaunchedEffect(preview.channel) {
        if (preview.channel == null) return@LaunchedEffect
        lastActivity[0] = System.currentTimeMillis()
        while (true) {
            delay(10_000)
            if (System.currentTimeMillis() - lastActivity[0] > 120_000) {
                preview.release {}
                preview.pausedIdle = true
                break
            }
        }
    }
    fun play(channel: LiveChannel) = preview.release { onPlay(channel) }
    fun replay(channel: LiveChannel, program: EpgProgram) = preview.release { onReplay(channel, program) }
    fun choose(channel: LiveChannel) {
        if (previewOn && preview.channel?.key != channel.key) preview.start(channel) else play(channel)
    }
    val clock = remember(settings.use24HourClock) { { ms: Long -> formatClock(ms, settings.use24HourClock) } }
    fun moveTo(time: Long) = scope.launch { scroll.animateScrollTo(((time - gridStart).coerceAtLeast(0) * scrollPxPerMs).roundToInt()) }
    fun page(slots: Int) {
        val time = gridStart + (scroll.value / scrollPxPerMs).roundToInt()
        val target = if (slots > 0) time - time.mod(Slot) + slots * Slot else time + slots * Slot
        moveTo(target)
    }
    val wheel = Modifier.onDesktopHorizontalWheel { scroll.dispatchRawDelta(it * scrollPxPerMs / drawPxPerMs) }
    val drag = Modifier.draggable(rememberDraggableState { delta -> scroll.dispatchRawDelta(-delta * scrollPxPerMs / drawPxPerMs) }, Orientation.Horizontal)
    val nowColor = Mui.accent
    val chromeCovered = LocalMuiLiveTvCovered.current
    Box(modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxSize().testTag("modern-tv-guide").onPointerEvent(PointerEventType.Move) {
            lastActivity[0] = System.currentTimeMillis()
        }, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (settings.showProgramDetails) GuideInfoPanel(selection, channels.firstOrNull(), programs, now, settings,
                loadDetails, preview.takeIf { previewOn }, onPlay = ::play, onOptions = { channelMenu = it })
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (groups.isNotEmpty() && showGroups) {
                    GuideGroupColumn(groups, group, names, Modifier.width(208.dp).testTag("modern-guide-group-rail"), onGroup)
                }
                Column(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(16.dp)).background(Mui.Card)) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (groups.isNotEmpty()) MuiTopRound(Icons.AutoMirrored.Filled.List, stringResource(
                            if (showGroups) Res.string.livetv_tv_guide_hide_groups else Res.string.livetv_tv_guide_show_groups),
                            modifier = Modifier.testTag("modern-guide-groups-toggle")) { showGroups = !showGroups }
                        Box(Modifier.weight(1f, fill = false)) { corner() }
                        Spacer(Modifier.weight(1f))
                        MuiTopRound(Icons.Filled.CalendarMonth, stringResource(Res.string.livetv_calendar)) { showDates = true }
                    MuiTopRound(Icons.Filled.Schedule, stringResource(Res.string.livetv_guide_now)) {
                        selection.value = null
                        moveTo(now - now.mod(Slot))
                    }
                        MuiTopRound(Icons.Filled.ChevronLeft, stringResource(Res.string.livetv_tv_guide_earlier)) { page(-1) }
                        MuiTopRound(Icons.Filled.ChevronRight, stringResource(Res.string.livetv_tv_guide_later)) { page(1) }
                    }
                    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().onPreviewKeyEvent { e ->
                        if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when (e.key) {
                            Key.PageUp -> { moveTo(guideJumpTime(gridStart + (scroll.value / scrollPxPerMs).toLong(), false)); true }
                            Key.PageDown -> { moveTo(guideJumpTime(gridStart + (scroll.value / scrollPxPerMs).toLong(), true)); true }
                            else -> false
                        }
                    }) {
                        val area = (maxWidth - NameWidth - 9.dp).coerceAtLeast(10.dp)
                        val span = (area.value / MinuteWidth.value * Minute).toLong()
                        val scrollRange = ((gridEnd - gridStart - span).coerceAtLeast(0) * scrollPxPerMs).roundToInt()
                        // Horizontal state is shared with Jump to Now and archive loading. Its real width is virtual.
                        val rulerWidth = with(density) { scrollRange.toDp() }
                        Box(Modifier.width(1.dp).height(0.dp).horizontalScroll(scroll, enabled = false)) {
                            Box(Modifier.width(rulerWidth + 1.dp).height(0.dp))
                        }
                        LaunchedEffect(span) { onViewport(span) }
                        val window by remember(scroll, gridStart, scrollPxPerMs) { derivedStateOf {
                            val t = gridStart + (scroll.value / scrollPxPerMs).toLong()
                            t - t.mod(Slot)
                        } }
                        val end = minOf(gridEnd, window + span + Slot)
                        Column(Modifier.fillMaxSize().padding(end = 9.dp)) {
                            Row(Modifier.fillMaxWidth().height(32.dp)) {
                                Box(Modifier.width(NameWidth).fillMaxHeight().padding(start = 12.dp), contentAlignment = Alignment.CenterStart) {
                                    GuideDayHeading(window, now)
                                }
                                Box(Modifier.weight(1f).fillMaxHeight().clipToBounds().then(wheel).then(drag)) {
                                    for (t in window..end step Slot) {
                                        MuiText(clock(t), Modifier.offset {
                                            val offset = (t - gridStart - scroll.value / scrollPxPerMs) * drawPxPerMs
                                            androidx.compose.ui.unit.IntOffset(offset.roundToInt(), 0)
                                        }.padding(start = 8.dp, top = 5.dp), size = 15, color = Mui.Dim)
                                    }
                                }
                            }
                            Box(Modifier.weight(1f).fillMaxWidth()) {
                                LazyColumn(state = rows, modifier = Modifier.fillMaxSize()) {
                                    if (channels.isEmpty()) item {
                                        MuiText(empty ?: stringResource(Res.string.livetv_no_results), Modifier.padding(12.dp), size = 16)
                                    }
                                    items(channels, key = { it.key }) { channel ->
                                        val shows = programs[channel.key]
                                        val cells = remember(shows, window, end, now, channel.catchup) {
                                            val first = if (channel.catchup == null) now else now - channel.catchup.days.coerceAtLeast(1) * 24 * 60 * Minute
                                            guideCells(shows.orEmpty().filter { it.stopMs > first }, window, end)
                                        }
                                        val live = shows?.firstOrNull { it.isLive(now) }
                                        Row(Modifier.fillMaxWidth().height(RowHeight)) {
                                            MuiFocusBox(Modifier.width(NameWidth).fillMaxHeight().padding(2.dp).testTag("modern-guide-channel:${channel.key}"), scale = 1f,
                                                fill = Mui.Focus, onClick = { selection.value = GuideSelection(channel, live); choose(channel) }, onLong = { channelMenu = channel },
                                                onFocusChange = { if (it) selection.value = GuideSelection(channel, live) }) {
                                                GuideNameCell(channel, settings, channel.key in favorites, guideQuality(channel, user.channelQuality, settings.showQualityBadges))
                                            }
                                            Box(Modifier.weight(1f).fillMaxHeight().clipToBounds().then(wheel).then(drag)) {
                                                for (cell in cells) key(cell.start, cell.program?.startMs) {
                                                    val leftPx = (cell.start - window) * drawPxPerMs
                                                    val cellWidth = MinuteWidth * ((cell.stop - cell.start).toFloat() / Minute)
                                                    val place = Modifier.offset {
                                                        val off = (scroll.value / scrollPxPerMs - (window - gridStart)) * drawPxPerMs
                                                        androidx.compose.ui.unit.IntOffset((leftPx - off).roundToInt(), 0)
                                                    }.wrapContentWidth(Alignment.Start, unbounded = true).width(cellWidth).fillMaxHeight().padding(2.dp).testTag("modern-guide-cell:${channel.key}:${cell.program?.startMs ?: cell.start}")
                                                    val program = cell.program
                                                    if (program == null) {
                                                        Box(place.clip(RoundedCornerShape(7.dp)).background(Mui.Raised), contentAlignment = Alignment.CenterStart) {
                                                            if (cellWidth >= 100.dp) MuiText(stringResource(Res.string.livetv_guide_no_info), Modifier.padding(horizontal = 10.dp), color = Mui.Dim)
                                                        }
                                                    } else GuideCell(program, now, settings, clock, place,
                                                        onFocus = { selection.value = GuideSelection(channel, program) },
                                                        onClick = { selection.value = GuideSelection(channel, program); preview.release { onProgram(channel, program) } },
                                                        replayable = program.stopMs <= now && LiveTvCatchup.isReplayable(channel, program, now),
                                                        onEnter = {
                                                            when {
                                                                program.isLive(now) -> play(channel)
                                                                program.stopMs <= now && LiveTvCatchup.isReplayable(channel, program, now) -> replay(channel, program)
                                                                else -> preview.release { onProgram(channel, program) }
                                                            }
                                                        }, onLong = { programMenu = GuideSelection(channel, program) })
                                                }
                                            }
                                        }
                                    }
                                }
                                val fadeColor = Mui.Card
                            Box(Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(24.dp).drawBehind {
                                if (scroll.canScrollForward) drawRect(Brush.horizontalGradient(listOf(Color.Transparent, fadeColor)))
                            })
                            if (settings.showNowLine) Box(Modifier.matchParentSize().padding(start = NameWidth).clipToBounds().drawBehind {
                                    val x = (now - gridStart - scroll.value / scrollPxPerMs) * drawPxPerMs
                                    if (x in 0f..size.width) drawLine(nowColor, Offset(x, 0f), Offset(x, size.height), 2.dp.toPx())
                                })
                            }
                        }
                        NuvioDesktopVerticalScrollbar(rows, Modifier.align(Alignment.CenterEnd).fillMaxHeight())
                    }
                }
            }
        }
        LaunchedEffect(chromeCovered, showDates, channelMenu, programMenu, archive) {
            preview.covered = chromeCovered || showDates || channelMenu != null || programMenu != null || archive != null
        }
        if (showDates || channelMenu != null || programMenu != null || archive != null) MuiLiveTvOverlay {
            if (showDates) {
                val zone = ZoneId.systemDefault()
                val start = archiveDay(gridStart, zone)
                val days = java.time.temporal.ChronoUnit.DAYS.between(start, archiveDay(gridEnd - 1, zone)).toInt()
                MuiMenu(stringResource(Res.string.livetv_calendar), items = (0..days).map { i ->
                    val day = start.plusDays(i.toLong())
                    MuiItem(day.format(DateTimeFormatter.ofPattern("EEEE, MMM d"))) {
                        showDates = false
                        moveTo(day.atStartOfDay(zone).toInstant().toEpochMilli())
                    }
                }, onClose = { showDates = false })
            }
            channelMenu?.let { channel ->
                MuiChannelOptions(channel, favorite = channel.key in favorites, now = now, onClose = { channelMenu = null }, onMore = { channelMenu = null; preview.release { onOptions(channel) } },
                    onPast = ({ channelMenu = null; archive = channel }).takeIf { channel.catchup != null },
                    onRestart = { program -> channelMenu = null; replay(channel, program) },
                    onPlay = { channelMenu = null; play(channel) })
            }
            programMenu?.let { (channel, program) ->
                if (program != null) MuiGuideShowMenu(channel, program,
                    onClose = { programMenu = null }, onDetails = { programMenu = null; preview.release { onProgram(channel, program) } },
                    onReplay = ({ programMenu = null; replay(channel, program) }).takeIf { LiveTvCatchup.isReplayable(channel, program, now) })
            }
            archive?.let { channel -> MuiArchiveSheet(channel, now, onClose = { archive = null }, onReplay = {
                archive = null; replay(channel, it)
            }) }
        }
    }
}

@Composable
private fun GuideNameCell(channel: LiveChannel, settings: LiveTvSettings, favorite: Boolean, quality: String?) {
    Row(Modifier.fillMaxSize().clip(RoundedCornerShape(7.dp)).background(Mui.Raised).padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) {
        if (settings.showChannelNumbers) MuiText(channel.number.toString(), Modifier.widthIn(min = 28.dp), color = Mui.Dim, size = 16)
        if (settings.showChannelLogos) MuiLogo(channel.logo, 34.dp, name = channel.name)
        if (settings.showChannelNames || (!settings.showChannelNumbers && !settings.showChannelLogos)) {
            MuiText(channel.name, Modifier.weight(1f), size = 17, maxLines = if (settings.twoLineChannelNames) 2 else 1)
        }
        if (favorite) Icon(Icons.Filled.Star, null, Modifier.size(16.dp), tint = Mui.Star)
        if (channel.catchup != null) Icon(Icons.Filled.History, null, Modifier.size(16.dp), tint = Mui.Dim)
        quality?.let { MuiQualityBadge(it, false) }
    }
}

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
private fun GuideCell(program: EpgProgram, now: Long, settings: LiveTvSettings, clock: (Long) -> String,
    modifier: Modifier, replayable: Boolean, onFocus: () -> Unit, onClick: () -> Unit, onEnter: () -> Unit, onLong: () -> Unit) {
    val live = program.isLive(now)
    val requester = remember { FocusRequester() }
    MuiFocusBox(modifier.onPointerEvent(PointerEventType.Enter) { onFocus() }.onPreviewKeyEvent {
        when (it.key) {
            Key.Enter, Key.NumPadEnter -> { if (it.type == KeyEventType.KeyUp) onEnter(); true }
            Key.Spacebar -> { if (it.type == KeyEventType.KeyUp) onClick(); true }
            else -> false
        }
    }, shape = RoundedCornerShape(7.dp), scale = 1f, requester = requester, onFocusChange = { if (it) onFocus() },
        onClick = { requester.requestFocus(); onClick() }, onLong = onLong) { focused ->
        val fill = when {
            focused -> Mui.Focus
            live -> Mui.accent.copy(alpha = 0.18f)
            else -> Mui.Raised
        }
        Column(Modifier.fillMaxSize().clip(RoundedCornerShape(7.dp)).background(fill).padding(horizontal = 9.dp),
            verticalArrangement = Arrangement.Center) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                MuiText(RecordingRules.shownTitle(program.title), Modifier.weight(1f, fill = false), size = 16,
                    color = if (live || focused || program.startMs > now) Mui.Text else Mui.Dim)
                if (replayable) Icon(Icons.Filled.Replay, null, Modifier.size(14.dp), tint = Mui.Dim)
                if (program.title.startsWith("Live:", ignoreCase = true) && program.stopMs > now) {
                    GuideTitleTag(stringResource(Res.string.livetv_tv_guide_live_tag), Mui.Live)
                }
            }
            if (settings.showProgramTimes || settings.detailedGuideRows) MuiText("${clock(program.startMs)} – ${clock(program.stopMs)}", size = 13, color = Mui.Dim)
        }
    }
}

@Composable
private fun GuideInfoPanel(selection: State<GuideSelection?>, first: LiveChannel?, programs: Map<String, List<EpgProgram>>,
    now: Long, settings: LiveTvSettings, loadDetails: suspend (String, Long) -> EpgProgram?, preview: DesktopGuidePreviewState?,
    onPlay: (LiveChannel) -> Unit, onOptions: (LiveChannel) -> Unit) {
    val selected = selection.value
    val channel = selected?.channel ?: preview?.channel ?: first ?: return
    val chosen = selected?.program?.takeIf { channel.key == selected.channel.key }
    val light = programs[channel.key].orEmpty().let { schedule ->
        schedule.firstOrNull { it.startMs == chosen?.startMs } ?: chosen ?: schedule.firstOrNull { it.isLive(now) }
    }
    val rich by produceState<EpgProgram?>(null, channel.key, light) {
        value = null
        if (light != null && light.description == null) {
            delay(180)
            value = loadDetails(channel.key, light.startMs)
        }
    }
    val programme = rich ?: light
    Row(Modifier.fillMaxWidth().height(if (settings.smallHeader) 104.dp else 156.dp).padding(horizontal = 4.dp)
        .testTag("modern-tv-guide-details"), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        if (settings.showPosters) MuiBrowseArtwork(channel, programme, Modifier.fillMaxHeight().aspectRatio(2f / 3f))
        Column(Modifier.weight(1f)) { MuiShowText(channel, programme, now, detailsLines = if (settings.smallHeader) 1 else 3) }
        MuiTopRound(Icons.Filled.PlayArrow, stringResource(Res.string.livetv_tv_guide_watch_channel)) { onPlay(channel) }
        MuiTopRound(Icons.Filled.MoreHoriz, stringResource(Res.string.mui_options)) { onOptions(channel) }
        if (preview != null) DesktopGuidePreviewWindow(preview)
    }
}

@Composable
private fun GuideGroupColumn(groups: List<ChannelGroup>, selected: String?, names: Map<String, String>, modifier: Modifier, select: (String) -> Unit) {
    MuiCategoryList(groups, selected, names, modifier, select)
}

@Composable
internal fun GuideTitleTag(text: String, color: Color) {
    Box(Modifier.clip(RoundedCornerShape(4.dp)).background(color.copy(alpha = 0.16f)).padding(horizontal = 5.dp, vertical = 2.dp)) {
        MuiText(text, size = 11, strong = true, color = color)
    }
}

@Composable
private fun GuideDayHeading(day: Long, now: Long) {
    val zone = ZoneId.systemDefault()
    val date = archiveDay(day, zone)
    val liveDate = archiveDay(now, zone)
    MuiText(date.format(DateTimeFormatter.ofPattern("EEE, MMM d")), color = if (date == liveDate) Mui.Text else Mui.Dim, size = 14)
}

private fun guideQuality(channel: LiveChannel, played: Map<String, String>, on: Boolean): String? =
    if (on) played[ChannelPlacement.baseKeyOf(channel.key)] else null

@Composable
private fun MuiGuideShowMenu(channel: LiveChannel, program: EpgProgram, onClose: () -> Unit, onDetails: () -> Unit, onReplay: (() -> Unit)?) {
    MuiProgramInfoDialog(channel, program, onClose, onDetails, onReplay)
}
