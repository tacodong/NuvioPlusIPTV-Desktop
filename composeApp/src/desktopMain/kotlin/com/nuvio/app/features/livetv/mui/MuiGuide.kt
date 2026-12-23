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
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.platform.LocalDensity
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
    val chromeCovered = LocalMuiLiveTvCovered.current
    Box(modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxSize().testTag("modern-tv-guide").onPointerEvent(PointerEventType.Move) {
            lastActivity[0] = System.currentTimeMillis()
        }, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (settings.showProgramDetails) GuideInfoPanel(selection, channels.firstOrNull(), programs, now, settings,
                loadDetails, preview.takeIf { previewOn }, onPlay = ::play, onOptions = { channelMenu = it })
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val available = maxWidth
                val railWidth = if (groups.isNotEmpty() && showGroups) guideRailWidth(groups, settings, available) else 0.dp
                val gridWidth = (available - (if (railWidth > 0.dp) railWidth + 8.dp else 0.dp)).coerceAtLeast(1.dp)
                val nameWidth = when {
                    !settings.showChannelNames -> (30.dp + (if (settings.showChannelNumbers) 56.dp else 0.dp) +
                        (if (settings.showChannelLogos) 92.dp else 0.dp) + 44.dp +
                        (if (settings.showQualityBadges) 52.dp else 0.dp)).coerceAtLeast(90.dp)
                    settings.detailedGuideRows -> (available * 0.34f).coerceIn(230.dp, 420.dp)
                    else -> (available * 0.26f).coerceIn(190.dp, 330.dp)
                }.coerceAtMost(gridWidth * 0.52f)
                // The group list stays open here (TV slides it away), so show about two and a half hours
                // instead of TV's three and a quarter to keep half-hour titles readable.
                val minuteWidth = ((gridWidth - nameWidth - 9.dp) / 150f).coerceIn(3.4.dp, 6.5.dp)
                val drawPxPerMs = with(density) { minuteWidth.toPx() } / Minute
                val wheel = Modifier.onDesktopHorizontalWheel { pan(it * scrollPxPerMs / drawPxPerMs) }
                val drag = Modifier.draggable(rememberDraggableState { delta -> pan(-delta * scrollPxPerMs / drawPxPerMs) }, Orientation.Horizontal)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (groups.isNotEmpty() && showGroups) {
                        MuiCategoryList(groups, group, names, Modifier.width(railWidth).testTag("modern-guide-group-rail"), onGroup, guide = true, settingsOverride = settings)
                    }
                    Column(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(16.dp))) {
                        Row(Modifier.fillMaxWidth().background(Mui.Card).padding(horizontal = 6.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (groups.isNotEmpty()) MuiTopRound(Icons.AutoMirrored.Filled.List, stringResource(
                                if (showGroups) Res.string.livetv_tv_guide_hide_groups else Res.string.livetv_tv_guide_show_groups),
                                modifier = Modifier.testTag("modern-guide-groups-toggle")) { showGroups = !showGroups }
                            CompositionLocalProvider(com.nuvio.app.features.livetv.ui.LocalGuidePlaylistTrigger provides { label, open, rename ->
                                MuiGuidePlaylistPill(label, open, rename)
                            }) { corner() }
                            Spacer(Modifier.weight(1f))
                            MuiTopRound(Icons.Filled.CalendarMonth, stringResource(Res.string.livetv_calendar)) { showDates = true }
                            MuiTopRound(Icons.Filled.Schedule, stringResource(Res.string.livetv_guide_now)) {
                                selection.value = selection.value?.let { GuideSelection(it.channel, null) }
                                moveTo(liveSlot, follow = true)
                            }
                            MuiTopRound(Icons.Filled.ChevronLeft, stringResource(Res.string.livetv_tv_guide_earlier)) { page(-1) }
                            MuiTopRound(Icons.Filled.ChevronRight, stringResource(Res.string.livetv_tv_guide_later)) { page(1) }
                        }
                        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().onPreviewKeyEvent { e ->
                            if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            when (e.key) {
                                Key.PageUp -> { moveTo(guideJumpTime(timeAt(scroll.value), false)); true }
                                Key.PageDown -> { moveTo(guideJumpTime(timeAt(scroll.value), true)); true }
                                else -> false
                            }
                        }) {
                            val area = (maxWidth - nameWidth - 9.dp).coerceAtLeast(10.dp)
                            val span = (area.value / minuteWidth.value * Minute).toLong()
                            val scrollRange = pixelAt(gridEnd - span)
                            // Horizontal state is shared with Jump to Now and archive loading. Its real width is virtual.
                            val rulerWidth = with(density) { scrollRange.toDp() }
                            Box(Modifier.width(1.dp).height(0.dp).horizontalScroll(scroll, enabled = false)) {
                                Box(Modifier.width(rulerWidth + 1.dp).height(0.dp))
                            }
                            if (positionOnOpen) LaunchedEffect(scroll, gridStart, scrollRange, scrollPxPerMs, liveSlot, maxWidth) {
                                if (maxWidth <= nameWidth + 9.dp) return@LaunchedEffect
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
                            Column(Modifier.fillMaxSize().padding(end = 9.dp)) {
                                Row(Modifier.fillMaxWidth().height(if (settings.smallHeader) 42.dp else 46.dp)) {
                                    Box(Modifier.width(nameWidth).fillMaxHeight().padding(start = 12.dp), contentAlignment = Alignment.CenterStart) {
                                        GuideDayHeading(window, now)
                                    }
                                    BoxWithConstraints(Modifier.weight(1f).fillMaxHeight().clipToBounds().then(wheel).then(drag)) {
                                        val widthPx = constraints.maxWidth
                                        val measure = rememberTextMeasurer()
                                        val font = MaterialTheme.typography.bodyMedium.fontFamily
                                        val left = timeAt(scroll.value)
                                        val zone = ZoneId.systemDefault()
                                        val nowX = ((now - left) * drawPxPerMs).roundToInt()
                                        val nowLabel = clock(now)
                                        val nowSize = measure.measure(nowLabel, TextStyle(fontSize = 15.sp, fontFamily = font), maxLines = 1).size.width + with(density) { 22.dp.roundToPx() }
                                        val nowVisible = nowX in 0 until widthPx
                                        val chipStart = (nowX - nowSize / 2).coerceIn(0, (widthPx - nowSize).coerceAtLeast(0))
                                        var labelEnd = -with(density) { 6.dp.roundToPx() }
                                        val labelGap = with(density) { 6.dp.roundToPx() }
                                        for (t in window..end step Slot) {
                                            val date = archiveDay(t, zone)
                                            val midnight = java.time.Instant.ofEpochMilli(t).atZone(zone).toLocalTime() == java.time.LocalTime.MIDNIGHT
                                            val label = if (midnight) "${date.format(DateTimeFormatter.ofPattern("EEE"))} ${clock(t)}" else clock(t)
                                            val size = measure.measure(label, TextStyle(fontSize = 15.sp, fontFamily = font), maxLines = 1).size.width
                                            val x = ((t - left) * drawPxPerMs).roundToInt()
                                            if (x >= labelEnd + labelGap && x + size <= widthPx &&
                                                (!nowVisible || x + size + labelGap <= chipStart || x >= chipStart + nowSize + labelGap)) {
                                                labelEnd = x + size
                                                Box(Modifier.align(Alignment.CenterStart).offset { androidx.compose.ui.unit.IntOffset(x, 0) }
                                                    .then(if (midnight) Modifier.background(Mui.Focus, RoundedCornerShape(6.dp)) else Modifier)) {
                                                    MuiText(label, size = 15, color = if (midnight) Mui.Text else Mui.Dim)
                                                }
                                            }
                                        }
                                        if (nowVisible && nowSize <= widthPx) Box(Modifier.align(Alignment.CenterStart)
                                            .offset { androidx.compose.ui.unit.IntOffset(chipStart, 0) }
                                            .background(Mui.Live, RoundedCornerShape(8.dp)).padding(horizontal = 9.dp, vertical = 2.dp)) {
                                            MuiText(nowLabel, size = 15, color = Color.White, strong = true)
                                        }
                                    }
                                }
                                Box(Modifier.weight(1f).fillMaxWidth()) {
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
                                                    shape = RoundedCornerShape(14.dp), ring = false,
                                                    fill = Mui.Focus, onClick = { selection.value = GuideSelection(channel, live); choose(channel) }, onLong = { channelMenu = channel },
                                                    onFocusChange = { if (it) selection.value = GuideSelection(channel, live) }) { focused ->
                                                    GuideNameCell(channel, settings, channel.key in favorites, guideQuality(channel, user.channelQuality, settings.showQualityBadges), pickedRow, focused)
                                                }
                                                Box(Modifier.weight(1f).fillMaxHeight().clipToBounds().then(wheel).then(drag)) {
                                                    val loading = channel.key !in loadedKeys && shows.isNullOrEmpty()
                                                    val emptyRow = !loading && eligible.isEmpty()
                                                    if (emptyRow) {
                                                        MuiFocusBox(Modifier.fillMaxSize().padding(horizontal = 3.dp, vertical = 4.dp).testTag("modern-guide-empty:${channel.key}"),
                                                            shape = RoundedCornerShape(14.dp), scale = 1f, ring = false,
                                                            onClick = { selection.value = GuideSelection(channel, null); choose(channel) },
                                                            onFocusChange = { if (it) selection.value = GuideSelection(channel, null) },
                                                            onLong = { channelMenu = channel }) { focused ->
                                                            Box(Modifier.fillMaxSize().guideSurface(focused, pickedRow, null).padding(horizontal = 16.dp),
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
                                                                if (cellWidth > 120.dp) MuiText(stringResource(if (loading) Res.string.mui_guide_loading_rows else Res.string.livetv_guide_no_info),
                                                                    Modifier.padding(horizontal = 16.dp), size = 15, color = Mui.Dim.copy(alpha = 0.72f))
                                                            }
                                                        } else {
                                                            val progress = if (program.isLive(now)) ((now - cell.start).toFloat() / (cell.stop - cell.start)).coerceIn(0f, 1f) else null
                                                            GuideCell(program, now, settings, clock, place, cellWidth, pickedStart == program.startMs, progress,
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
                                    val fadeColor = Mui.Bg.copy(alpha = .55f)
                                Box(Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(24.dp).drawBehind {
                                    if (scroll.canScrollForward) drawRect(Brush.horizontalGradient(listOf(Color.Transparent, fadeColor)))
                                })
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
private fun GuideNameCell(channel: LiveChannel, settings: LiveTvSettings, favorite: Boolean, quality: String?, picked: Boolean, focused: Boolean) {
    val color = if (picked || focused) Mui.Text else Mui.Text.copy(alpha = .86f)
    val numberAside = settings.showChannelNumbers && (!settings.showChannelNames || (settings.twoLineChannelNames && !settings.detailedGuideRows))
    Row(Modifier.fillMaxSize().guideSurface(focused, false, null, if (picked) Mui.Focus else Color.Transparent).padding(start = 8.dp, end = 10.dp),
        verticalAlignment = Alignment.CenterVertically) {
        if (numberAside) MuiText(channel.number.toString(), Modifier.width(if (settings.showChannelNames) 46.dp else 56.dp), color = Mui.Dim, size = 15)
        if (settings.showChannelLogos) {
            if (settings.showChannelNames) {
                MuiLogo(channel.logo, 44.dp, wide = 1.5f, name = channel.name)
                Spacer(Modifier.width(13.dp))
            } else MuiLogo(channel.logo, 46.dp, wide = 2f, name = channel.name)
        }
        if (settings.showChannelNames || (!settings.showChannelNumbers && !settings.showChannelLogos)) Column(Modifier.weight(1f)) {
            MuiText(channel.name, size = if (settings.twoLineChannelNames || settings.detailedGuideRows) 16 else 17, color = color,
                maxLines = if (settings.twoLineChannelNames && !settings.detailedGuideRows) 2 else 1, marquee = focused)
            if (settings.showChannelNumbers && !numberAside) MuiText(channel.number.toString(), size = 15, color = Mui.Dim)
        } else Spacer(Modifier.weight(1f))
        Box(Modifier.padding(start = 6.dp).size(16.dp)) { if (favorite) Icon(Icons.Filled.Star, null, Modifier.fillMaxSize(), tint = Mui.Star) }
        Box(Modifier.padding(start = 6.dp).size(16.dp)) { if (channel.catchup != null) Icon(Icons.Filled.History, null, Modifier.fillMaxSize(), tint = if (picked) Mui.Text else Mui.Dim) }
        if (settings.showQualityBadges) Box(Modifier.padding(start = 6.dp).width(46.dp)) { quality?.let { MuiQualityBadge(it, picked) } }
    }
}

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
private fun GuideCell(program: EpgProgram, now: Long, settings: LiveTvSettings, clock: (Long) -> String,
    modifier: Modifier, width: Dp, picked: Boolean, progress: Float?, replayable: Boolean, onFocus: () -> Unit, onClick: () -> Unit, onEnter: () -> Unit, onLong: () -> Unit) {
    val live = program.isLive(now)
    val requester = remember { FocusRequester() }
    MuiFocusBox(modifier.semantics { selected = picked }.onPointerEvent(PointerEventType.Enter) { onFocus() }.onPreviewKeyEvent {
        when (it.key) {
            Key.Enter, Key.NumPadEnter -> { if (it.type == KeyEventType.KeyUp) onEnter(); true }
            Key.Spacebar -> { if (it.type == KeyEventType.KeyUp) onClick(); true }
            else -> false
        }
    }, shape = RoundedCornerShape(14.dp), scale = 1f, ring = false, requester = requester, onFocusChange = { if (it) onFocus() },
        onClick = { requester.requestFocus(); onClick() }, onLong = onLong) { focused ->
        Column(Modifier.fillMaxSize().guideSurface(focused, picked, progress).padding(horizontal = if (width < 90.dp) 8.dp else 16.dp),
            verticalArrangement = Arrangement.Center) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (replayable && width >= 96.dp) Icon(Icons.Filled.Replay, null, Modifier.size(16.dp), tint = if (focused) Mui.accent else Mui.Dim)
                MuiText(RecordingRules.shownTitle(program.title), Modifier.weight(1f, fill = false), size = 17, marquee = focused,
                    color = if (live || picked || focused || program.startMs > now) Mui.Text else Mui.Dim)
                if (width >= 145.dp && program.title.startsWith("Live:", ignoreCase = true) && program.stopMs > now) {
                    GuideTitleTag(stringResource(Res.string.livetv_tv_guide_live_tag), Mui.Live)
                }
            }
            if (width > 90.dp && (settings.showProgramTimes || settings.detailedGuideRows)) MuiText(
                if (width < 165.dp) clock(program.startMs) else "${clock(program.startMs)} – ${clock(program.stopMs)}", size = 13, color = Mui.Dim)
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
        Column(Modifier.weight(1f)) { MuiShowText(channel, programme, now, detailsLines = if (settings.smallHeader) 1 else 3, guideSettings = settings) }
        MuiTopRound(Icons.Filled.PlayArrow, stringResource(Res.string.livetv_tv_guide_watch_channel)) { onPlay(channel) }
        MuiTopRound(Icons.Filled.MoreHoriz, stringResource(Res.string.mui_options)) { onOptions(channel) }
        if (preview != null) DesktopGuidePreviewWindow(preview)
    }
}

@Composable
private fun guideRailWidth(groups: List<ChannelGroup>, settings: LiveTvSettings, available: Dp): Dp {
    val measure = rememberTextMeasurer()
    val density = LocalDensity.current
    val font = MaterialTheme.typography.bodyMedium.fontFamily
    val max = (available * .25f).coerceIn(210.dp, 330.dp).coerceAtMost(available * .42f)
    return remember(groups, settings.groupIcons, settings.showGroupCounts, max, density, font, measure) {
        val extra = 56.dp + (if (settings.groupIcons) 39.dp else 0.dp) + (if (settings.showGroupCounts) 58.dp else 0.dp)
        var width = minOf(210.dp, max)
        for (group in groups) {
            if (width >= max) break
            val text = measure.measure(group.title, TextStyle(fontSize = 17.sp, fontFamily = font), maxLines = 1)
            width = maxOf(width, with(density) { text.size.width.toDp() } + extra)
        }
        width.coerceAtMost(max)
    }
}

@Composable
private fun MuiGuidePlaylistPill(label: String, open: () -> Unit, rename: (() -> Unit)?) {
    MuiFocusBox(Modifier.widthIn(max = 258.dp).height(36.dp).testTag("modern-guide-playlist"),
        shape = RoundedCornerShape(50), scale = 1f, fill = Mui.Focus, onClick = open, onLong = rename) { focused ->
        Row(Modifier.background(if (focused) Mui.Focus else Mui.Raised, RoundedCornerShape(50)).padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            MuiText(label, Modifier.weight(1f, fill = false), size = 14)
            Icon(Icons.Filled.ExpandMore, null, Modifier.size(16.dp), tint = Mui.Dim)
        }
    }
}

@Composable
internal fun GuideTitleTag(text: String, color: Color) {
    Box(Modifier.clip(RoundedCornerShape(4.dp)).background(color.copy(alpha = 0.16f)).padding(horizontal = 5.dp, vertical = 2.dp)) {
        MuiText(text, size = 11, strong = true, color = color)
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

private fun guideQuality(channel: LiveChannel, played: Map<String, String>, on: Boolean): String? =
    if (on) played[ChannelPlacement.baseKeyOf(channel.key)] else null

@Composable
private fun MuiGuideShowMenu(channel: LiveChannel, program: EpgProgram, onClose: () -> Unit, onDetails: () -> Unit, onReplay: (() -> Unit)?) {
    MuiProgramInfoDialog(channel, program, onClose, onDetails, onReplay)
}
