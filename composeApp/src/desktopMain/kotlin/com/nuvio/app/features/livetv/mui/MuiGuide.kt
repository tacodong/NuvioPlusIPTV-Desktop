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
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nuvio.app.core.ui.NuvioDesktopVerticalScrollbar
import com.nuvio.app.core.ui.onDesktopHorizontalWheel
import com.nuvio.app.features.livetv.data.LiveTvPreferences
import com.nuvio.app.features.livetv.data.LiveTvRepository
import com.nuvio.app.features.livetv.model.*
import com.nuvio.app.features.livetv.player.LiveTvCatchup
import com.nuvio.app.features.livetv.ui.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import nuvio.composeapp.generated.resources.*
import org.jetbrains.compose.resources.stringResource
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong

private val RowHeight = 64.dp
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
    loadedKeys: Set<String> = programs.keys,
    settingsOverride: LiveTvSettings? = null,
    positionOnOpen: Boolean = false,
) {
    val settings = settingsOverride ?: LiveTvPreferences.settings.collectAsStateWithLifecycle().value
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
    val scope = rememberCoroutineScope()
    val previewOn = DesktopGuidePreviewSetting.supported && DesktopGuidePreviewSetting.enabled.collectAsState().value
    val covered = LocalMuiLiveTvCovered.current || showDates || channelMenu != null || programMenu != null || archive != null
    val preview = rememberMuiPreview(previewOn, covered)
    // The preview and the top bar share their right end: the picture rises into the bar, so it takes no channel row.
    val previewWidth = if (previewOn) (guidePanelHeight(settings) + (if (guideArtwork(settings)) 36.dp else MuiTopBarRowHeight + 8.dp)) * (16f / 9f) else 0.dp
    LocalMuiLiveTvHost.current?.let { host ->
        SideEffect { host.previewWidth = previewWidth }
        DisposableEffect(host) { onDispose { host.previewWidth = 0.dp } }
    }
    fun play(channel: LiveChannel) = preview.release { onPlay(channel) }
    fun replay(channel: LiveChannel, program: EpgProgram) = preview.release { onReplay(channel, program) }
    fun choose(channel: LiveChannel) {
        if (previewOn && preview.channel?.key != channel.key) preview.start(channel) else play(channel)
    }
    val clock = remember(settings.use24HourClock) { { ms: Long -> formatClock(ms, settings.use24HourClock) } }
    val liveSlot = now - now.mod(Slot)
    // null: entry has not positioned yet; Long.MIN_VALUE: follow Now; otherwise a browsed instant.
    var position by rememberSaveable { mutableStateOf<Long?>(null) }
    fun timeAt(px: Int): Long {
        val elapsed = (px / scrollPxPerMs.toDouble()).roundToLong()
        val nearSlot = ((elapsed + Slot / 2) / Slot) * Slot
        return gridStart + if ((nearSlot * scrollPxPerMs.toDouble()).roundToInt() == px) nearSlot else elapsed
    }
    fun pixelAt(time: Long) = ((time - gridStart).coerceAtLeast(0) * scrollPxPerMs.toDouble()).roundToInt()
    fun rememberPosition(follow: Boolean = false) {
        val reached = timeAt(scroll.value)
        position = if (follow || reached == liveSlot) Long.MIN_VALUE else reached
    }
    fun moveTo(time: Long, follow: Boolean = false) = scope.launch {
        scroll.scrollTo(pixelAt(time))
        rememberPosition(follow)
    }
    fun page(slots: Int) {
        val time = timeAt(scroll.value)
        moveTo(if (slots > 0) time - time.mod(Slot) + slots * Slot else time + slots * Slot)
    }
    fun pan(delta: Float) {
        if (scroll.dispatchRawDelta(delta) != 0f) rememberPosition()
    }
    MuiTopBarControls {
        BoxWithConstraints(contentAlignment = Alignment.CenterEnd) {
            val room = maxWidth
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f, fill = false)) {
                    CompositionLocalProvider(LocalGuidePlaylistTrigger provides { label, open, rename -> MuiPlaylistPill(label, open, rename) }) { corner() }
                }
                MuiRoundButton(Icons.Filled.CalendarMonth, stringResource(Res.string.livetv_calendar), size = MuiTopBarHeight) { showDates = true }
                MuiRoundButton(Icons.Filled.Schedule, stringResource(Res.string.livetv_guide_now), size = MuiTopBarHeight) {
                    selection.value = selection.value?.let { GuideSelection(it.channel, null) }
                    moveTo(liveSlot, follow = true)
                }
                if (room >= 330.dp) {
                    MuiRoundButton(Icons.Filled.ChevronLeft, stringResource(Res.string.livetv_tv_guide_earlier), size = MuiTopBarHeight) { page(-1) }
                    MuiRoundButton(Icons.Filled.ChevronRight, stringResource(Res.string.livetv_tv_guide_later), size = MuiTopBarHeight) { page(1) }
                }
            }
        }
    }
    Box(modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxSize().testTag("modern-tv-guide").onPointerEvent(PointerEventType.Move) {
            preview.touched()
        }) {
            if (settings.showProgramDetails || previewOn) {
                GuideInfoPanel(selection, channels.firstOrNull(), programs, now, settings, loadDetails, preview.takeIf { previewOn }, previewWidth)
                Spacer(Modifier.height(6.dp))
            } else Spacer(Modifier.height(4.dp))
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val available = maxWidth
                val railWidth = if (groups.isNotEmpty() && showGroups) guideRailWidth(groups, settings, available) else 0.dp
                val gridWidth = (available - railWidth).coerceAtLeast(1.dp)
                val rulerHeight = if (settings.smallHeader) 42.dp else 46.dp
                val nameWidth = when {
                    !settings.showChannelNames -> (30.dp + (if (settings.showChannelNumbers) 56.dp else 0.dp) +
                        (if (settings.showChannelLogos) 92.dp else 0.dp) + 44.dp +
                        (if (settings.showQualityBadges) 52.dp else 0.dp)).coerceAtLeast(90.dp)
                    settings.detailedGuideRows -> (available * 0.34f).coerceIn(230.dp, 420.dp)
                    else -> (available * 0.26f).coerceIn(190.dp, 330.dp)
                }.coerceAtMost(gridWidth * 0.52f)
                // A little over three hours without the group list. The scale stays the same with the list open.
                val minuteWidth = ((available - nameWidth) / 195f).coerceIn(3.4.dp, 6.5.dp)
                val drawPxPerMs = with(density) { minuteWidth.toPx() } / Minute
                val wheel = Modifier.onDesktopHorizontalWheel { pan(it * scrollPxPerMs / drawPxPerMs) }
                val drag = Modifier.draggable(rememberDraggableState { delta -> pan(-delta * scrollPxPerMs / drawPxPerMs) }, Orientation.Horizontal)
                Row(Modifier.fillMaxWidth()) {
                    if (railWidth > 0.dp) GuideGroupColumn(groups, group, names, settings, rulerHeight,
                        Modifier.width(railWidth).fillMaxHeight().padding(end = 10.dp).testTag("modern-guide-group-rail"), onGroup) { showGroups = false }
                    Column(Modifier.weight(1f).fillMaxHeight()) {
                        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().onPreviewKeyEvent { e ->
                            if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            when (e.key) {
                                Key.PageUp -> { moveTo(guideJumpTime(timeAt(scroll.value), false)); true }
                                Key.PageDown -> { moveTo(guideJumpTime(timeAt(scroll.value), true)); true }
                                else -> false
                            }
                        }) {
                            val area = (maxWidth - nameWidth).coerceAtLeast(10.dp)
                            val span = (area.value / minuteWidth.value * Minute).toLong()
                            val scrollRange = pixelAt(gridEnd - span)
                            // Horizontal state is shared with Jump to Now and archive loading. Its real width is virtual.
                            val rulerWidth = with(density) { scrollRange.toDp() }
                            Box(Modifier.width(1.dp).height(0.dp).horizontalScroll(scroll, enabled = false)) {
                                Box(Modifier.width(rulerWidth + 1.dp).height(0.dp))
                            }
                            if (positionOnOpen) LaunchedEffect(scroll, gridStart, scrollRange, scrollPxPerMs, liveSlot, maxWidth) {
                                if (maxWidth <= nameWidth) return@LaunchedEffect
                                // The virtual ruler sets the actual range during layout. Do not mark an
                                // entry as initialized if it leaves composition before that happens. The timeout
                                // keeps listings loading if layout ever settles on a different range.
                                withTimeoutOrNull(1_000) {
                                    snapshotFlow { scroll.maxValue }.first { it != Int.MAX_VALUE && abs(it - scrollRange) <= 1 }
                                }
                                val saved = position
                                val target = pixelAt(if (saved == null || saved == Long.MIN_VALUE) liveSlot else saved)
                                scroll.scrollTo(target)
                                if (saved == null && abs(scroll.value - target) <= 1) position = Long.MIN_VALUE
                                onViewport(span)
                            } else LaunchedEffect(span) { onViewport(span) }
                            val window by remember(scroll, gridStart, scrollPxPerMs) { derivedStateOf {
                                val t = timeAt(scroll.value)
                                t - t.mod(Slot)
                            } }
                            val end = minOf(gridEnd, window + span + Slot)
                            Column(Modifier.fillMaxSize()) {
                                Row(Modifier.fillMaxWidth().height(rulerHeight)) {
                                    Row(Modifier.width(nameWidth).fillMaxHeight().padding(bottom = 6.dp), verticalAlignment = Alignment.Bottom) {
                                        if (groups.isNotEmpty() && !showGroups) GuideGroupsToggle(Res.string.livetv_tv_guide_show_groups) { showGroups = true }
                                        Box(Modifier.weight(1f).padding(start = 14.dp, bottom = 2.dp)) { GuideDayHeading(window, now) }
                                    }
                                    BoxWithConstraints(Modifier.weight(1f).fillMaxHeight().then(wheel).then(drag)) {
                                        val widthPx = constraints.maxWidth
                                        val measure = rememberTextMeasurer()
                                        val font = MaterialTheme.typography.bodyMedium.fontFamily
                                        val left = timeAt(scroll.value)
                                        val zone = ZoneId.systemDefault()
                                        val nowX = ((now - left) * drawPxPerMs).roundToInt()
                                        val nowLabel = clock(now)
                                        val nowSize = measure.measure(nowLabel, TextStyle(fontSize = 15.sp, fontFamily = font), maxLines = 1).size.width + with(density) { 20.dp.roundToPx() }
                                        val nowVisible = nowX in 0 until widthPx
                                        val lead = with(density) { 22.dp.roundToPx() }
                                        val chipStart = (nowX - with(density) { 28.dp.roundToPx() }).coerceAtMost((widthPx - nowSize).coerceAtLeast(0))
                                        var labelEnd = Int.MIN_VALUE / 2
                                        val labelGap = with(density) { 6.dp.roundToPx() }
                                        for (t in window..end step Slot) {
                                            val date = archiveDay(t, zone)
                                            val midnight = java.time.Instant.ofEpochMilli(t).atZone(zone).toLocalTime() == java.time.LocalTime.MIDNIGHT
                                            val label = if (midnight) "${date.format(DateTimeFormatter.ofPattern("EEE"))} ${clock(t)}" else clock(t)
                                            val size = measure.measure(label, TextStyle(fontSize = 15.sp, fontFamily = font), maxLines = 1).size.width + if (midnight) 2 * labelGap else 0
                                            // Each time starts a little before its line, as on TV.
                                            val x = ((t - left) * drawPxPerMs).roundToInt() - lead
                                            if (x >= -lead && x >= labelEnd + labelGap && x + size <= widthPx &&
                                                (!nowVisible || x + size + labelGap <= chipStart || x >= chipStart + nowSize + labelGap)) {
                                                labelEnd = x + size
                                                Box(Modifier.align(Alignment.BottomStart).offset { androidx.compose.ui.unit.IntOffset(x, 0) }.padding(bottom = if (midnight) 6.dp else 8.dp)
                                                    .then(if (midnight) Modifier.background(Mui.Focus, RoundedCornerShape(8.dp)).border(1.dp, Mui.accent, RoundedCornerShape(8.dp))
                                                        .padding(horizontal = 6.dp, vertical = 2.dp) else Modifier)) {
                                                    MuiText(label, size = if (midnight) 13 else 15, color = if (midnight) Mui.Text else Mui.Dim)
                                                }
                                            }
                                        }
                                        if (nowVisible && nowSize <= widthPx) Box(Modifier.align(Alignment.BottomStart)
                                            .offset { androidx.compose.ui.unit.IntOffset(chipStart, 0) }.padding(bottom = 6.dp)
                                            .background(Mui.Live, RoundedCornerShape(8.dp)).padding(horizontal = 10.dp, vertical = 2.dp)) {
                                            MuiText(nowLabel, size = 15, color = Color.White)
                                        }
                                    }
                                }
                                Box(Modifier.weight(1f).fillMaxWidth()) {
                                    Box(Modifier.fillMaxSize().guideEdgeFade(rows, right = scroll)) {
                                    LazyColumn(state = rows, modifier = Modifier.fillMaxSize()) {
                                        if (channels.isEmpty()) item {
                                            MuiText(empty ?: stringResource(Res.string.livetv_no_results), Modifier.padding(12.dp), size = 16)
                                        }
                                        items(channels, key = { it.key }) { channel ->
                                            val shows = remember(programs, channel.key) { programs[channel.key] }
                                            val eligible = remember(shows, now, channel.catchup) {
                                                val first = if (channel.catchup == null) now else now - channel.catchup.days.coerceAtLeast(1) * 24 * 60 * Minute
                                                shows.orEmpty().filter { it.stopMs > first }
                                            }
                                            val cells = remember(eligible, window, end) { guideCells(eligible, window, end) }
                                            val live = shows?.firstOrNull { it.isLive(now) }
                                            val pickedRow by remember(channel.key, selection, preview, channels.firstOrNull()?.key) { derivedStateOf {
                                                (selection.value?.channel ?: preview.channel ?: channels.firstOrNull())?.key == channel.key
                                            } }
                                            val pickedStart by remember(channel.key, selection, live, pickedRow) { derivedStateOf {
                                                if (pickedRow) selection.value?.program?.startMs ?: live?.startMs else null
                                            } }
                                            Row(Modifier.fillMaxWidth().height(RowHeight)) {
                                                MuiFocusBox(Modifier.width(nameWidth).fillMaxHeight().padding(vertical = 4.dp).padding(end = 12.dp).testTag("modern-guide-channel:${channel.key}").semantics { selected = pickedRow }, scale = 1f,
                                                    shape = RoundedCornerShape(14.dp),
                                                    onClick = { selection.value = GuideSelection(channel, live); choose(channel) }, onLong = { channelMenu = channel },
                                                    onFocusChange = { if (it) selection.value = GuideSelection(channel, live) }) { focused ->
                                                    GuideNameCell(channel, settings, channel.key in favorites, muiQuality(channel, user.channelQuality, settings.showQualityBadges), pickedRow, focused,
                                                        playing = settings.markPlayingChannel && preview.channel?.key == channel.key)
                                                }
                                                Box(Modifier.weight(1f).fillMaxHeight().clipToBounds().then(wheel).then(drag)) {
                                                    val loading = channel.key !in loadedKeys && shows.isNullOrEmpty()
                                                    val emptyRow = !loading && eligible.isEmpty()
                                                    if (emptyRow) {
                                                        MuiFocusBox(Modifier.fillMaxSize().padding(horizontal = 3.dp, vertical = 4.dp).testTag("modern-guide-empty:${channel.key}"),
                                                            shape = RoundedCornerShape(14.dp), scale = 1f,
                                                            onClick = { selection.value = GuideSelection(channel, null); choose(channel) },
                                                            onFocusChange = { if (it) selection.value = GuideSelection(channel, null) },
                                                            onLong = { channelMenu = channel }) { focused ->
                                                            Box(Modifier.fillMaxSize().guideSurface(focused, false, null).padding(horizontal = 16.dp),
                                                                contentAlignment = Alignment.CenterStart) {
                                                                MuiText(channel.name, size = 17, color = if (focused || pickedRow) Mui.Text else Mui.Dim, marquee = focused)
                                                            }
                                                        }
                                                    } else for (cell in cells) key(cell.start, cell.program?.startMs) {
                                                        val leftPx = (cell.start - window) * drawPxPerMs
                                                        val cellWidth = minuteWidth * ((cell.stop - cell.start).toFloat() / Minute)
                                                        val place = Modifier.offset {
                                                            val off = (timeAt(scroll.value) - window) * drawPxPerMs
                                                            androidx.compose.ui.unit.IntOffset((leftPx - off).roundToInt(), 0)
                                                        }.wrapContentWidth(Alignment.Start, unbounded = true).width(cellWidth).fillMaxHeight()
                                                            .padding(horizontal = 3.dp, vertical = 4.dp).testTag("modern-guide-cell:${channel.key}:${cell.program?.startMs ?: cell.start}")
                                                        val program = cell.program
                                                        if (program == null) {
                                                            if (cellWidth > 8.dp) Box(place.background(Mui.Sheer.copy(alpha = 0.50f), RoundedCornerShape(14.dp)), contentAlignment = Alignment.CenterStart) {
                                                                if (cellWidth > 90.dp) MuiText(stringResource(if (loading) Res.string.mui_guide_loading_rows else Res.string.mui_no_information),
                                                                    Modifier.padding(horizontal = 16.dp), size = 15, color = Mui.Dim.copy(alpha = 0.72f))
                                                            }
                                                        } else {
                                                            val progress = if (program.isLive(now)) ((now - cell.start).toFloat() / (cell.stop - cell.start)).coerceIn(0f, 1f) else null
                                                            GuideCell(program, now, settings, clock, place, cellWidth, pickedStart == program.startMs, progress,
                                                                slide = { ((timeAt(scroll.value) - window) * drawPxPerMs - leftPx).roundToInt() },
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
                                    }
                                    }
                                if (settings.showNowLine) Box(Modifier.matchParentSize().padding(start = nameWidth).clipToBounds().drawBehind {
                                        val x = (now - timeAt(scroll.value)) * drawPxPerMs
                                        if (x in 0f..size.width) drawLine(Mui.Live, Offset(x, 0f), Offset(x, size.height), 2.dp.toPx())
                                    })
                                }
                            }
                            NuvioDesktopVerticalScrollbar(rows, Modifier.align(Alignment.CenterEnd).fillMaxHeight())
                        }
                    }
                }
        }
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

private fun Modifier.guideSurface(focused: Boolean, picked: Boolean, progress: Float?, idle: Color = Mui.Sheer): Modifier {
    val shape = RoundedCornerShape(14.dp)
    val accent = Mui.accent
    return background(when {
        focused || picked -> Mui.Focus
        progress != null -> accent.copy(alpha = 0.14f)
        else -> idle
    }, shape).then(if (!focused && !picked && progress == null) Modifier else Modifier.clip(shape).drawBehind {
        if (focused || picked) drawRoundRect(accent.copy(alpha = if (focused) 1f else .72f),
            Offset(0f, size.height * .20f), Size(4.dp.toPx(), size.height * .60f), CornerRadius(2.dp.toPx()))
        if (progress != null && progress > 0f) drawRect(accent.copy(alpha = .85f),
            Offset(0f, size.height - 3.dp.toPx()), Size(size.width * progress, 3.dp.toPx()))
    })
}

@Composable
private fun GuideNameCell(channel: LiveChannel, settings: LiveTvSettings, favorite: Boolean, quality: String?, picked: Boolean, focused: Boolean, playing: Boolean) {
    val color = if (picked || focused) Mui.Text else Mui.Text.copy(alpha = .86f)
    val numberAside = settings.showChannelNumbers && (!settings.showChannelNames || (settings.twoLineChannelNames && !settings.detailedGuideRows))
    Row(Modifier.fillMaxSize().guideSurface(focused, false, null, if (picked) Mui.Card else Color.Transparent)
        .then(if (playing && !focused) Modifier.border(2.dp, Mui.accent, RoundedCornerShape(14.dp)) else Modifier).padding(start = 8.dp, end = 10.dp),
        verticalAlignment = Alignment.CenterVertically) {
        if (numberAside) MuiText(channel.number.toString(), Modifier.width(if (settings.showChannelNames) 46.dp else 56.dp), color = Mui.Dim, size = if (settings.showChannelNames) 15 else 17)
        if (settings.showChannelLogos) {
            if (settings.showChannelNames) {
                MuiLogo(channel.logo, 44.dp, wide = 1.5f, name = channel.name)
                Spacer(Modifier.width(13.dp))
            } else MuiLogo(channel.logo, 46.dp, wide = 2f, name = channel.name)
        }
        if (settings.showChannelNames || (!settings.showChannelNumbers && !settings.showChannelLogos)) Column(Modifier.weight(1f)) {
            if (settings.detailedGuideRows) {
                val (title, feed) = remember(channel.name) { guideFeedLabel(channel.name) }
                MuiText(title, size = 16, color = color, marquee = focused)
                val sub = listOfNotNull(feed, channel.number.takeIf { settings.showChannelNumbers && !numberAside }?.toString()).joinToString("  ·  ")
                if (sub.isNotBlank()) MuiText(sub, size = 13, color = Mui.Dim)
            } else {
                MuiText(channel.name, size = if (settings.twoLineChannelNames) 16 else 17, color = color,
                    maxLines = if (settings.twoLineChannelNames) 2 else 1, marquee = focused && !settings.twoLineChannelNames)
                if (settings.showChannelNumbers && !numberAside) MuiText(channel.number.toString(), size = 15, color = Mui.Dim)
            }
        } else Spacer(Modifier.weight(1f))
        Box(Modifier.padding(start = 6.dp).size(16.dp)) { if (favorite && settings.showGuideFavoriteBadge) Icon(Icons.Filled.Star, null, Modifier.fillMaxSize(), tint = Mui.Star) }
        Box(Modifier.padding(start = 6.dp).size(16.dp)) { if (channel.catchup != null && settings.showGuideCatchupBadge) Icon(Icons.Filled.History, null, Modifier.fillMaxSize(), tint = if (picked) Mui.Text else Mui.Dim) }
        if (settings.showQualityBadges) Box(Modifier.padding(start = 6.dp).width(46.dp)) { quality?.let { MuiQualityBadge(it, picked) } }
    }
}

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
private fun GuideCell(program: EpgProgram, now: Long, settings: LiveTvSettings, clock: (Long) -> String,
    modifier: Modifier, width: Dp, picked: Boolean, progress: Float?, slide: () -> Int, replayable: Boolean, onFocus: () -> Unit, onClick: () -> Unit, onEnter: () -> Unit, onLong: () -> Unit) {
    val live = program.isLive(now)
    val requester = remember { FocusRequester() }
    MuiFocusBox(modifier.semantics { selected = picked }.onPointerEvent(PointerEventType.Enter) { onFocus() }.onPreviewKeyEvent {
        when (it.key) {
            Key.Enter, Key.NumPadEnter -> { if (it.type == KeyEventType.KeyUp) onEnter(); true }
            Key.Spacebar -> { if (it.type == KeyEventType.KeyUp) onClick(); true }
            else -> false
        }
    }, shape = RoundedCornerShape(14.dp), scale = 1f, requester = requester, onFocusChange = { if (it) onFocus() },
        onClick = { requester.requestFocus(); onClick() }, onLong = onLong) { focused ->
        Column(Modifier.fillMaxSize().guideSurface(focused, picked, progress).padding(horizontal = if (width < 90.dp) 8.dp else 16.dp),
            verticalArrangement = Arrangement.Center) {
            val marks = muiTitleMarks(program.title)
            // A show that began before the part on screen keeps its text in view: it slides along with the left edge.
            Row(Modifier.keepInView(slide), verticalAlignment = Alignment.CenterVertically) {
                if (replayable && width >= 96.dp) Icon(Icons.Filled.Replay, null, Modifier.padding(end = 6.dp).size(16.dp), tint = if (focused) Mui.accent else Mui.Dim)
                MuiText(marks.title, Modifier.weight(1f, fill = false), size = 17, marquee = focused,
                    color = if (live || picked || focused || program.startMs > now) Mui.Text else Mui.Dim)
                if (width >= 145.dp && marks.live && program.stopMs > now) GuideTitleTag(stringResource(Res.string.livetv_tv_guide_live_tag), Mui.Live)
                if (width >= 145.dp && marks.isNew) GuideTitleTag(stringResource(Res.string.iptv_panel_new), Mui.accent)
            }
            if (width > 90.dp && (settings.showProgramTimes || settings.detailedGuideRows)) MuiText(
                if (width < 165.dp) clock(program.startMs) else "${clock(program.startMs)} – ${clock(program.stopMs)}", Modifier.keepInView(slide), size = 13, color = Mui.Dim)
        }
    }
}

private fun Modifier.keepInView(slide: () -> Int) = layout { measurable, constraints ->
    val shift = slide().coerceIn(0, (constraints.maxWidth - 72.dp.roundToPx()).coerceAtLeast(0))
    val placeable = measurable.measure(constraints.copy(minWidth = 0, maxWidth = constraints.maxWidth - shift))
    layout(placeable.width + shift, placeable.height) { placeable.placeRelative(shift, 0) }
}

private val numberedFeed = Regex("""^(.{1,48}?\s#?\d{1,5})\s*(?::(?!\d{2}\b)|[-–]\s+)\s*(.+)$""")
private val feedSuffix = Regex("""^(.+?)\s+\(([^()]{1,40})\)$""")

/** "SPORTS 14: Away vs Home (ESPN)" as its event and, on the second line, the station and the numbered feed. */
internal fun guideFeedLabel(name: String): Pair<String, String?> {
    val feed = numberedFeed.matchEntire(name.trim()) ?: return name to null
    val (label, title) = feed.destructured
    val suffix = feedSuffix.matchEntire(title) ?: return title to label
    val (game, station) = suffix.destructured
    return game to "$station  ·  $label"
}

/**
 * The guide's soft edges: shows that run past the right edge fade out, and so do the last rows while there are more
 * below. The rows themselves fade, so whatever background is picked shows through.
 */
@Composable
private fun Modifier.guideEdgeFade(rows: LazyListState, right: ScrollState?): Modifier {
    val more by remember(rows) { derivedStateOf { rows.canScrollForward } }
    val later by remember(right) { derivedStateOf { right?.canScrollForward == true } }
    if (!more && !later) return this
    return graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
        drawContent()
        if (later) {
            val w = 48.dp.toPx().coerceAtMost(size.width / 2f)
            drawRect(Brush.horizontalGradient(listOf(Color.Black, Color.Transparent), startX = size.width - w, endX = size.width),
                Offset(size.width - w, 0f), Size(w, size.height), blendMode = BlendMode.DstIn)
        }
        if (more) {
            val h = 44.dp.toPx().coerceAtMost(size.height / 2f)
            drawRect(Brush.verticalGradient(listOf(Color.Black, Color.Transparent), startY = size.height - h, endY = size.height),
                Offset(0f, size.height - h), Size(size.width, h), blendMode = BlendMode.DstIn)
        }
    }
}

private fun guidePanelHeight(settings: LiveTvSettings): Dp = if (settings.smallHeader) 104.dp else 156.dp

private fun guideArtwork(settings: LiveTvSettings) = settings.showProgramDetails && "poster" !in muiHiddenParts(settings.guideInfoHidden)

/** What the picked show is: artwork, text, and the preview at the right end. */
@Composable
private fun GuideInfoPanel(selection: State<GuideSelection?>, first: LiveChannel?, programs: Map<String, List<EpgProgram>>,
    now: Long, settings: LiveTvSettings, loadDetails: suspend (String, Long) -> EpgProgram?, preview: DesktopGuidePreviewState?, previewWidth: Dp) {
    val selected = selection.value
    val channel = selected?.channel ?: preview?.channel ?: first
    val chosen = selected?.program?.takeIf { channel?.key == selected.channel.key }
    val light = channel?.let { programs[it.key].orEmpty() }.orEmpty().let { schedule ->
        schedule.firstOrNull { it.startMs == chosen?.startMs } ?: chosen ?: schedule.firstOrNull { it.isLive(now) }
    }
    val rich by produceState<EpgProgram?>(null, channel?.key, light) {
        value = null
        if (channel != null && light != null && light.description == null) {
            delay(180)
            value = loadDetails(channel.key, light.startMs)
        }
    }
    val small = settings.smallHeader
    Row(Modifier.fillMaxWidth().height(guidePanelHeight(settings)).testTag("modern-tv-guide-details"),
        horizontalArrangement = Arrangement.spacedBy(if (small) 14.dp else 20.dp)) {
        if (settings.showProgramDetails && channel != null) {
            val programme = rich ?: light
            if (guideArtwork(settings)) MuiBrowseArtwork(channel, programme.takeIf { settings.showPosters },
                Modifier.fillMaxHeight().aspectRatio(2f / 3f), logo = if (small) 40.dp else 54.dp)
            GuideInfoText(channel, programme, now, settings, Modifier.weight(1f).fillMaxHeight())
        } else Spacer(Modifier.weight(1f))
        // Bottom-aligned on the panel, rising into the space the top bar keeps free.
        if (preview != null) Box(Modifier.width(previewWidth).fillMaxHeight().wrapContentHeight(Alignment.Bottom, unbounded = true)) {
            DesktopGuidePreviewWindow(preview, RoundedCornerShape(14.dp), Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun GuideInfoText(channel: LiveChannel, program: EpgProgram?, now: Long, settings: LiveTvSettings, modifier: Modifier) {
    val small = settings.smallHeader
    val hidden = remember(settings.guideInfoHidden) { muiHiddenParts(settings.guideInfoHidden) }
    val live = program?.isLive(now) == true
    val zone = ZoneId.systemDefault()
    val otherDay = program != null && archiveDay(program.startMs, zone) != archiveDay(now, zone)
    val status = when {
        program == null -> null
        live -> stringResource(Res.string.livetv_tv_guide_on_now)
        otherDay -> guideDayLabel(program.startMs, now)
        program.stopMs <= now -> stringResource(Res.string.livetv_tv_guide_earlier)
        else -> stringResource(Res.string.livetv_tv_guide_later)
    }
    val playlist = channel.sourceName.takeIf { settings.showPlaylistInInfo && it.isNotBlank() }
    val category = program?.category?.takeIf { it.isNotBlank() && "category" !in hidden }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(if (small) 3.dp else 5.dp)) {
        if (!small && "channel" !in hidden) Row(verticalAlignment = Alignment.CenterVertically) {
            if (settings.showChannelLogos) {
                MuiLogo(channel.logo, 22.dp, name = channel.name)
                Spacer(Modifier.width(8.dp))
            }
            MuiText(listOfNotNull(channel.number.takeIf { settings.showChannelNumbers }?.toString(), channel.name, status, playlist)
                .joinToString(" · ").uppercase(), size = 13, color = Mui.Dim)
        }
        val marks = program?.let { muiTitleMarks(it.title) }
        val chips: @Composable () -> Unit = {
            if (!small && "tags" !in hidden) {
                if (marks?.live == true && program.stopMs > now) GuideInfoChip(stringResource(Res.string.livetv_tv_guide_live_tag), Mui.Live)
                if (marks?.isNew == true) GuideInfoChip(stringResource(Res.string.iptv_panel_new), Mui.accent)
                if (channel.catchup != null) GuideInfoChip(stringResource(Res.string.iptv_panel_catch_up), null)
                if (category != null) GuideInfoChip(category.uppercase(), null)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            if ("title" !in hidden) MuiText(marks?.title ?: channel.name, Modifier.weight(1f, fill = false).padding(end = 6.dp).testTag("modern-show-title"),
                size = if (small) 21 else 26, strong = true)
            chips()
        }
        if (program == null) {
            MuiText(stringResource(Res.string.mui_no_guide_for_this_channel), size = if (small) 14 else 15, color = Mui.Dim)
            return@Column
        }
        val meta = listOfNotNull(
            program.episode?.takeIf { it.isNotBlank() && settings.showEpisodeNumbers },
            if ("time" !in hidden) (if (otherDay) "${guideDayLabel(program.startMs, now)} " else "") +
                "${formatClock(program.startMs, settings.use24HourClock)} – ${formatClock(program.stopMs, settings.use24HourClock)}" else null,
            if (live && "left" !in hidden) stringResource(Res.string.livetv_tv_guide_minutes_left, muiMinutesLeft(program, now)) else null,
            category,
            // The small header has no channel line, so the channel goes here.
            channel.name.takeIf { small && "channel" !in hidden },
            playlist.takeIf { small && "channel" !in hidden },
        ).joinToString(" · ")
        if (meta.isNotBlank()) MuiText(meta, size = if (small) 14 else 15, color = Mui.Text.copy(alpha = .82f))
        if (live && "progress" !in hidden) MuiProgress(program.progress(now), Modifier.width(300.dp).padding(top = 2.dp), height = 4.dp)
        if ("description" !in hidden) program.descriptionText?.takeIf { it.isNotBlank() }?.let { text ->
            // Last, in as many lines as the room left holds.
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                val size = if (small) 13 else 14
                val line = with(LocalDensity.current) { (size * 1.3f).sp.toDp() }
                val lines = (maxHeight / line).toInt()
                if (lines >= 1) androidx.compose.material3.Text(text, color = Mui.Dim, fontSize = size.sp, lineHeight = (size * 1.3f).sp,
                    maxLines = lines, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun GuideInfoChip(text: String, color: Color?) {
    Box(Modifier.clip(RoundedCornerShape(5.dp)).background(color?.copy(alpha = 0.18f) ?: Mui.Raised).padding(horizontal = 7.dp, vertical = 2.dp)) {
        MuiText(text, size = 11, color = color ?: Mui.Text)
    }
}

/** The button that shows or puts away the group list (the TV app slides it with the remote instead). */
@Composable
private fun GuideGroupsToggle(label: org.jetbrains.compose.resources.StringResource, onClick: () -> Unit) {
    MuiFocusBox(Modifier.testTag("modern-guide-groups-toggle"), shape = RoundedCornerShape(14.dp), scale = 1f, onClick = onClick) { focused ->
        Box(Modifier.size(40.dp).background(if (focused) Mui.Focus else Mui.Sheer, RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
            Icon(Icons.AutoMirrored.Filled.List, stringResource(label), Modifier.size(20.dp), tint = if (focused) Mui.Text else Mui.Dim)
        }
    }
}

/** The groups beside the guide: Search level with the times, then tiles the height of the guide's rows. */
@Composable
private fun GuideGroupColumn(groups: List<ChannelGroup>, selected: String?, names: Map<String, String>, settings: LiveTvSettings,
    rulerHeight: Dp, modifier: Modifier, onGroup: (String) -> Unit, onHide: () -> Unit) {
    var collapsed by rememberSaveable(saver = listSaver({ it.value.toList() }, { mutableStateOf(it.toSet()) })) { mutableStateOf(emptySet<String>()) }
    val headings = settings.groupPlaylistHeadings
    val entries = remember(groups, names, headings, collapsed) { muiGroupEntries(groups, headings, collapsed, names) }
    val scroll = rememberLazyListState((entries.indexOfFirst { it.key == selected } - 3).coerceAtLeast(0))
    val search = LocalMuiLiveTvHost.current?.search
    val shape = RoundedCornerShape(14.dp)
    Column(modifier) {
        Row(Modifier.fillMaxWidth().height(rulerHeight).padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Bottom) {
            if (search == null) Spacer(Modifier.weight(1f))
            else MuiFocusBox(Modifier.weight(1f).height(40.dp).testTag("modern-guide-search"), shape = shape, scale = 1f, onClick = search) { focused ->
                Row(Modifier.fillMaxSize().background(if (focused) Mui.Focus else Mui.Sheer, shape).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Search, null, Modifier.size(20.dp), tint = if (focused) Mui.Text else Mui.Dim)
                    Spacer(Modifier.width(10.dp))
                    MuiText(stringResource(Res.string.mui_search), size = 16, color = if (focused) Mui.Text else Mui.Dim)
                }
            }
            GuideGroupsToggle(Res.string.livetv_tv_guide_hide_groups, onHide)
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth().guideEdgeFade(scroll, right = null), state = scroll) {
            items(entries, key = { it.key }) { e ->
                val tile = Modifier.padding(horizontal = 2.dp, vertical = 4.dp)
                val group = e.group
                if (group == null) {
                    val source = e.source.orEmpty()
                    MuiPlaylistHeading(e, folded = source in collapsed, holdsSelected = groups.any { it.id == selected && it.sourceId == source },
                        height = RowHeight - 8.dp, modifier = tile) { collapsed = if (source in collapsed) collapsed - source else collapsed + source }
                } else {
                    val picked = group.id == selected
                    MuiFocusBox(tile.fillMaxWidth().height(RowHeight - 8.dp).testTag("modern-category:${group.id}").semantics { this.selected = picked },
                        shape = shape, scale = 1f, onClick = { onGroup(group.id) }) { focused ->
                        val lit = focused || picked
                        Row(Modifier.fillMaxSize().guideSurface(focused, false, null, if (picked) Mui.accent.copy(alpha = 0.14f) else Mui.Sheer).padding(horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            if (settings.groupIcons) {
                                MuiGroupIcon(group, lit)
                                Spacer(Modifier.width(15.dp))
                            }
                            MuiText(if (group.id == ChannelGroup.RECENT) stringResource(Res.string.mui_recents) else group.title, Modifier.weight(1f),
                                size = 17, color = if (lit) Mui.Text else Mui.Dim, marquee = focused)
                            if (group.locked) Icon(Icons.Filled.Lock, null, Modifier.padding(start = 6.dp).size(15.dp), tint = Mui.Dim)
                            if (settings.showGroupCounts) MuiText("${group.count}", Modifier.padding(start = 10.dp), size = 16, color = Mui.Dim)
                        }
                    }
                }
            }
        }
    }
}

/** The group list's width: its longest name with its icon and count, 210 to 330 dp. */
@Composable
private fun guideRailWidth(groups: List<ChannelGroup>, settings: LiveTvSettings, available: Dp): Dp {
    val measure = rememberTextMeasurer()
    val density = LocalDensity.current
    val font = MaterialTheme.typography.bodyMedium.fontFamily
    val max = minOf(330.dp, available * .42f)
    return remember(groups, settings.groupIcons, settings.showGroupCounts, max, density, font, measure) {
        val extra = 56.dp + (if (settings.groupIcons) 39.dp else 0.dp) + (if (settings.showGroupCounts) 56.dp else 0.dp)
        var width = minOf(210.dp, max)
        for (group in groups) {
            if (width >= max) break
            val text = measure.measure(group.title, TextStyle(fontSize = 17.sp, fontFamily = font), maxLines = 1)
            width = maxOf(width, with(density) { text.size.width.toDp() } + extra)
        }
        width.coerceAtMost(max)
    }
}

/** A small LIVE / NEW tag after a show's title. */
@Composable
internal fun GuideTitleTag(text: String, color: Color) {
    Box(Modifier.padding(start = 8.dp).clip(RoundedCornerShape(5.dp)).background(color.copy(alpha = 0.18f)).padding(horizontal = 6.dp, vertical = 1.dp)) {
        MuiText(text, size = 11, color = color)
    }
}

@Composable
internal fun guideDayLabel(day: Long, now: Long): String {
    val zone = ZoneId.systemDefault()
    val date = archiveDay(day, zone)
    val today = archiveDay(now, zone)
    return when (date) {
        today -> stringResource(Res.string.calendar_today)
        today.minusDays(1) -> stringResource(Res.string.calendar_yesterday)
        today.plusDays(1) -> stringResource(Res.string.calendar_tomorrow)
        else -> date.format(DateTimeFormatter.ofPattern("EEE, MMM d"))
    }
}

@Composable
private fun GuideDayHeading(day: Long, now: Long) {
    MuiText(guideDayLabel(day, now), Modifier.testTag("modern-guide-day"), color = Mui.Text, size = 15, strong = true)
}

@Composable
private fun MuiGuideShowMenu(channel: LiveChannel, program: EpgProgram, onClose: () -> Unit, onDetails: () -> Unit, onReplay: (() -> Unit)?) {
    MuiProgramInfoDialog(channel, program, onClose, onDetails, onReplay)
}
