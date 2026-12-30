package com.nuvio.app.features.livetv.ui

import nuvio.composeapp.generated.resources.live_guide_catchup_icon
import androidx.compose.material.icons.filled.History
import com.nuvio.app.features.livetv.reminders.askForNotices
import nuvio.composeapp.generated.resources.livetv_guide_filtered
import com.nuvio.app.features.player.languageLabelResForCode
import androidx.compose.material.icons.outlined.FilterAlt
import com.nuvio.app.features.livetv.record.matchesGuideAiring
import com.nuvio.app.features.livetv.record.optionalGuideDetails
import com.nuvio.app.features.livetv.model.descriptionText
import com.nuvio.app.features.livetv.model.subTitle
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import coil3.compose.AsyncImage
import com.nuvio.app.core.ui.NuvioInputField
import com.nuvio.app.core.ui.NuvioProgressBar
import nuvio.composeapp.generated.resources.livetv_search_hint
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.Role
import com.nuvio.app.core.ui.NuvioDesktopHorizontalScrollbar
import com.nuvio.app.core.ui.NuvioDesktopVerticalScrollbar
import com.nuvio.app.core.ui.onDesktopSecondaryClick
import com.nuvio.app.core.ui.onDesktopHorizontalWheel
import nuvio.composeapp.generated.resources.livetv_guide_search_channels
import nuvio.composeapp.generated.resources.livetv_guide_search_shows
import nuvio.composeapp.generated.resources.livetv_guide_search_type_more
import nuvio.composeapp.generated.resources.livetv_guide_search_no_shows
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nuvio.app.controller.ControllerFocusZone
import com.nuvio.app.controller.controllerFocusable
import com.nuvio.app.core.ui.Chip
import com.nuvio.app.core.ui.DialogButton
import com.nuvio.app.core.ui.DialogButtonStyle
import com.nuvio.app.core.ui.DialogButtons
import com.nuvio.app.core.ui.DialogSurface
import com.nuvio.app.core.ui.NuvioScreenHeader
import com.nuvio.app.core.ui.NuvioTokens
import com.nuvio.app.core.ui.nuvio
import com.nuvio.app.core.ui.nuvioSafeBottomPadding
import com.nuvio.app.features.livetv.data.LiveTvRepository
import com.nuvio.app.features.livetv.model.ChannelGroup
import com.nuvio.app.features.livetv.model.EpgProgram
import com.nuvio.app.features.livetv.data.CatchupUrlBuilder
import com.nuvio.app.features.livetv.model.LiveChannel
import com.nuvio.app.features.livetv.model.GuideQuality
import com.nuvio.app.features.livetv.model.LiveTvSettings
import com.nuvio.app.features.livetv.model.LiveTvClock
import com.nuvio.app.features.livetv.model.PlaylistSource
import com.nuvio.app.features.livetv.model.GuideCoverage
import com.nuvio.app.features.livetv.model.GuideCoverageFilter
import com.nuvio.app.features.livetv.model.guideCoverage
import com.nuvio.app.features.livetv.model.isGuidePlaceholder
import com.nuvio.app.features.livetv.player.LiveTvCatchup
import com.nuvio.app.features.livetv.record.LiveTvRecordingScheduler
import com.nuvio.app.features.livetv.reminders.LiveTvReminders
import com.nuvio.app.features.livetv.calendar.CalendarRepository
import com.nuvio.app.features.livetv.calendar.CalendarSources
import com.nuvio.app.features.livetv.model.Reminder
import com.nuvio.app.features.livetv.player.LiveTvPlayback
import com.nuvio.app.features.livetv.data.LiveTvPreferences
import com.nuvio.app.core.ui.NuvioLoadingIndicator
import com.nuvio.app.core.ui.NuvioToastController
import kotlinx.coroutines.CancellationException
import com.nuvio.app.features.livetv.sports.SportsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.livetv_recordings
import nuvio.composeapp.generated.resources.livetv_settings
import nuvio.composeapp.generated.resources.livetv_ui_multiview
import nuvio.composeapp.generated.resources.livetv_update_now
import com.nuvio.app.features.livetv.multiview.isMultiviewSupported
import nuvio.composeapp.generated.resources.livetv_guide_check_action
import nuvio.composeapp.generated.resources.action_close
import nuvio.composeapp.generated.resources.action_play
import nuvio.composeapp.generated.resources.livetv_guide
import nuvio.composeapp.generated.resources.livetv_guide_all
import nuvio.composeapp.generated.resources.livetv_guide_event_estimated_end
import nuvio.composeapp.generated.resources.livetv_guide_event_schedule
import nuvio.composeapp.generated.resources.livetv_guide_filter_empty
import nuvio.composeapp.generated.resources.livetv_guide_filter_guide_unavailable
import nuvio.composeapp.generated.resources.livetv_guide_filter_loading_guide
import nuvio.composeapp.generated.resources.livetv_guide_filter_loading_languages
import nuvio.composeapp.generated.resources.livetv_guide_filters
import nuvio.composeapp.generated.resources.livetv_guide_no_info
import nuvio.composeapp.generated.resources.livetv_guide_now
import nuvio.composeapp.generated.resources.livetv_select_channels
import nuvio.composeapp.generated.resources.livetv_rec_cancel
import nuvio.composeapp.generated.resources.livetv_rec_record
import nuvio.composeapp.generated.resources.livetv_rec_series
import nuvio.composeapp.generated.resources.livetv_rec_series_new_only
import nuvio.composeapp.generated.resources.livetv_replay
import nuvio.composeapp.generated.resources.livetv_remind_me
import nuvio.composeapp.generated.resources.livetv_find_in_nuvio
import nuvio.composeapp.generated.resources.livetv_fix_match
import nuvio.composeapp.generated.resources.livetv_fix_match_guide_scope
import nuvio.composeapp.generated.resources.livetv_find_in_nuvio_finding
import nuvio.composeapp.generated.resources.livetv_find_in_nuvio_pick
import nuvio.composeapp.generated.resources.livetv_reminder_set
import nuvio.composeapp.generated.resources.livetv_ui_groups
import nuvio.composeapp.generated.resources.livetv_watch_from_start
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.pluralStringResource

private val ChannelColumnWidth = 92.dp
private val RowGap = 6.dp
private val HourWidth = 240.dp
private const val HOUR_MS = 60L * 60L * 1000L
private const val SLOT_MS = LiveTvGuideHalfHourMs

internal fun interface LiveTvModernGuide {
    @Composable
    fun Render(channels: List<LiveChannel>, programs: Map<String, List<EpgProgram>>, favoriteKeys: Set<String>,
        gridStart: Long, gridEnd: Long, now: Long, hScroll: ScrollState, listState: LazyListState,
        groups: List<ChannelGroup>, groupId: String?, playlistNames: Map<String, String>, onGroup: (String) -> Unit,
        onPlay: (LiveChannel) -> Unit, onProgram: (LiveChannel, EpgProgram) -> Unit, onChannelActions: (LiveChannel) -> Unit,
        onReplay: (LiveChannel, EpgProgram) -> Unit, modifier: Modifier, emptyMessage: String?,
        onViewport: (Long) -> Unit, loadedKeys: Set<String>, settings: LiveTvSettings, corner: @Composable () -> Unit)
}

internal expect val platformLiveTvModernGuide: LiveTvModernGuide?

/** Replace the guide's live inputs in an offscreen scene without starting playlist imports. */
internal class ModernGuideInputs(
    val list: LiveTvListState,
    val settings: kotlinx.coroutines.flow.StateFlow<LiveTvSettings>,
    val now: kotlinx.coroutines.flow.StateFlow<Long>,
    val playlists: List<PlaylistSource>,
    val programsIn: (List<String>, Long, Long) -> Map<String, List<EpgProgram>>,
)

internal val LocalModernGuideInputs = androidx.compose.runtime.compositionLocalOf<ModernGuideInputs?> { null }

/**
 * The TV guide: a time grid, channels down the side, hours across. Tap a show for its details,
 * a channel's logo to play it; "Now" jumps the grid back to the current time.
 */
@Composable
fun LiveTvGuideScreen(
    onBack: () -> Unit,
    onPlayChannel: (LiveChannel, nowTitle: String?) -> Unit,
    modifier: Modifier = Modifier,
    /** Replay a show from the provider's catch-up (a past show, or the one on now from its start). */
    onPlayCatchup: (LiveChannel, EpgProgram) -> Unit = { _, _ -> },
    /** Find in Nuvio: the show's movie or series page ("movie"/"series", TMDB id, name). */
    onOpenTitle: ((type: String, tmdbId: Int, title: String) -> Unit)? = null,
    /** Recordings, from the wide desktop guide's info panel (null: no button). */
    onOpenRecordings: (() -> Unit)? = null,
    /** The Modern guide's Tools drawer (null: not listed there). */
    onOpenSettings: (() -> Unit)? = null,
    onOpenMultiview: (() -> Unit)? = null,
) {
    val tokens = MaterialTheme.nuvio
    val modern = platformLiveTvModernChrome
    val modernGuide = platformLiveTvModernGuide
    val modernState = if (modernGuide != null) rememberSaveableStateHolder() else null
    val inputs = LocalModernGuideInputs.current.takeIf { modernGuide != null }
    val wide = modernGuide != null || isWideLiveTvWindow()
    val desktopGuide = modernGuide != null || (wide && platformLiveTvGuideRenderer != null)
    val channelWidth = if (wide) LiveTvWideGuideChannelWidth else ChannelColumnWidth
    val hourWidth = if (wide) LiveTvWideGuideHourWidth else HourWidth
    val state = inputs?.list ?: remember {
        LiveTvRepository.ensureLoaded()
        LiveTvViewState.list
    }.collectAsStateWithLifecycle().value
    val generation by LiveTvRepository.guideGeneration.collectAsStateWithLifecycle()
    val settings by (inputs?.settings ?: LiveTvPreferences.settings).collectAsStateWithLifecycle()
    val tickMs = if (desktopGuide) 60_000L else 30_000L
    val now = inputs?.now?.collectAsStateWithLifecycle()?.value ?: produceState(LiveTvClock.nowMs(), tickMs) {
        while (true) { value = LiveTvClock.nowMs(); delay(tickMs) }
    }.value
    val playlists = inputs?.playlists ?: LiveTvPreferences.playlists.collectAsStateWithLifecycle().value
    val renameSources = remember(playlists) { playlists.associateBy { it.id } }
    val savedPlaylist by PlaylistFilter.selected.collectAsStateWithLifecycle()
    val allSections = remember(state.sections) { state.sections.filter { it.channels.isNotEmpty() || it.group.locked } }
    val playlistGroupCounts = remember(allSections, playlists) {
        playlists.mapNotNull { p ->
            val n = allSections.count { it.group.sourceId == p.id }
            if (n > 0) p to n else null
        }
    }
    val playlistChoices = playlistGroupCounts.map { (p, n) -> PlaylistChoice(p.id, p.name, pluralStringResource(Res.plurals.livetv_ui_groups, n, n)) }
    val playlistId = PlaylistFilter.effective(savedPlaylist, playlistChoices.map { it.id })
    // Playlists with nothing in the guide because they're hidden: shown dimmed in the menu (not ones whose groups are only locked).
    val hiddenPlaylists = rememberHiddenPlaylists(playlists, remember(state.sections) { state.sections.mapNotNullTo(HashSet()) { it.group.sourceId } })
    val sections = if (playlistId == null) allSections else allSections.filter { it.group.sourceId == null || it.group.sourceId == playlistId }
    // Saved, so backing out of a channel returns to the same group and spot in the guide.
    val profileId by LiveTvPreferences.activeProfile.collectAsStateWithLifecycle()
    // A locked group has its button, but is never the one showing.
    val openSections = sections.filterNot { it.group.locked }
    var unlockGroup by remember { mutableStateOf<ChannelGroup?>(null) }
    val allowAll = settings.showAllChannelsGroup || openSections.isEmpty()
    var compactGroupId by rememberSaveable(profileId) {
        mutableStateOf(LiveTvOpening.group(settings.openGroup) { LiveTvPreferences.currentUserState().lastGroupId })
    }
    fun selectCompactGroup(id: String) {
        compactGroupId = id
        if (settings.rememberLastGroup) LiveTvPreferences.setLastGroup(id)
    }
    val groupPreference = if (desktopGuide) remember { GuideGroupPreference() } else null
    if (modernGuide != null) LaunchedEffect(Unit) { LiveTvOpening.rememberTab(guide = true) }
    // Saved, so coming back from a channel stays in the group you were in even when the guide opens on another one.
    var rememberedGroupId by rememberSaveable(profileId, playlistId) {
        mutableStateOf(LiveTvOpening.group(settings.openGroup) { groupPreference?.load(profileId, playlistId) })
    }
    val guideGroups = remember(sections, desktopGuide) { if (desktopGuide) sections.map { it.group } else emptyList() }
    val selectedGroupId = when {
        desktopGuide -> resolveGuideGroup(rememberedGroupId, openSections.map { it.group }, settings.showAllChannelsGroup)
        openSections.isEmpty() -> ChannelGroup.ALL
        else -> compactGroupId.takeUnless { it == ChannelGroup.ALL && !allowAll }
    }
    // The player's channel up and down go on in the group you were in here.
    val playChannel: (LiveChannel, String?) -> Unit = { channel, title ->
        LiveTvPlayback.browsedGroupId = selectedGroupId
        onPlayChannel(channel, title)
    }
    fun selectGuideGroup(id: String) {
        val locked = guideGroups.firstOrNull { it.id == id && it.locked }
        if (locked != null) unlockGroup = locked else {
            rememberedGroupId = id
            groupPreference?.select(profileId, playlistId, id)
        }
    }
    val selected = openSections.firstOrNull { it.group.id == selectedGroupId } ?: openSections.firstOrNull()
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    // Back from search: closes it, back to the group you were in (not out of Live TV).
    com.nuvio.app.core.ui.PlatformBackHandler(enabled = searching) { searching = false; query = "" }
    val playlistChannels = remember(state.visible, playlistId) {
        if (playlistId == null) state.visible else state.visible.filter { it.sourceId == playlistId }
    }
    // Search: channels by name, or every airing of a show in the guide.
    var searchShows by rememberSaveable { mutableStateOf(false) }
    val allRows = if ((desktopGuide && settings.showAllChannelsGroup) || selectedGroupId == ChannelGroup.ALL) {
        remember(state, playlistChannels) { state.guideRows(playlistChannels) }
    } else emptyList()
    val allGroupTitle = stringResource(Res.string.livetv_guide_all)
    val railGroups = remember(guideGroups, desktopGuide, settings.showAllChannelsGroup, allRows.size, allGroupTitle) {
        if (desktopGuide && settings.showAllChannelsGroup) {
            listOf(ChannelGroup(ChannelGroup.ALL, allGroupTitle, allRows.size, special = true)) + guideGroups
        } else guideGroups
    }
    val found = rememberChannelSearch(playlistChannels, if (searching) query else "")
    val eligibleChannels = when {
        // Until the first answer arrives the group stays on screen.
        searching && query.isNotBlank() && found != null -> found
        selectedGroupId == ChannelGroup.ALL -> allRows
        else -> selected?.channels.orEmpty()
    }

    unlockGroup?.let { g ->
        UnlockGroupDialog(g.id, g.title, onDismiss = { unlockGroup = null }, onUnlocked = { if (desktopGuide) selectGuideGroup(g.id) else selectCompactGroup(g.id) })
    }

    var showFilters by rememberSaveable { mutableStateOf(false) }
    val filterSelection by LiveTvGuideFilters.selection.collectAsStateWithLifecycle()
    val (language, includeUnknown, coverageFilter) = filterSelection
    val languageActive = language != null || !includeUnknown
    val coverageActive = coverageFilter != GuideCoverageFilter.ALL
    val rawChannels by LiveTvRepository.channels.collectAsStateWithLifecycle()
    val languagesByKey = rememberGuideChannelLanguages(rawChannels, state, enabled = showFilters || languageActive)
    val languageChannels = remember(eligibleChannels, languagesByKey, language, includeUnknown) {
        if (!languageActive) eligibleChannels else languagesByKey?.let { known ->
            eligibleChannels.filter { channel ->
                val labels = known[channel.key]
                if (labels == null) includeUnknown else language == null || language in labels
            }
        }.orEmpty()
    }

    // The grid goes back as far as the "Guide hours back" setting (so catch-up shows can be
    // picked from it) and 24 hours ahead of now.
    val density = LocalDensity.current
    val pastHours = minOf(settings.epgPastHours.coerceAtLeast(1), maxGuideHoursBack(with(density) { hourWidth.toPx() }))
    val gridStart = remember(now / HOUR_MS, pastHours) { (now / SLOT_MS) * SLOT_MS - pastHours * HOUR_MS }
    val gridEnd = (now / SLOT_MS) * SLOT_MS + (if (modernGuide != null) settings.epgFutureDays.coerceAtLeast(1) else 1) * 24 * HOUR_MS
    val listState = rememberLazyListState()
    val hScroll = rememberScrollState()
    if (desktopGuide) {
        val groupScope = Triple(profileId, playlistId, selectedGroupId)
        var previousGroupScope by remember { mutableStateOf(groupScope) }
        LaunchedEffect(groupScope) {
            if (previousGroupScope != groupScope) listState.scrollToItem(0)
            previousGroupScope = groupScope
        }
    }
    val scope = rememberCoroutineScope()

    // Coverage only needs a classification per channel. Read a bounded batch at a time
    // instead of retaining a day of programmes for every channel in a large playlist.
    val coverageStart = remember(gridEnd, coverageActive) { now }
    val status by LiveTvRepository.status.collectAsStateWithLifecycle()
    val canCheckCoverage = coverageActive && status.loadedOnce && !status.loading
    var coverageByKey by remember(canCheckCoverage, languageChannels, rawChannels, generation, coverageStart) {
        mutableStateOf<Map<String, GuideCoverage>?>(null)
    }
    var guideReadFailed by remember(canCheckCoverage, languageChannels, rawChannels, generation, coverageStart) {
        mutableStateOf(false)
    }
    LaunchedEffect(canCheckCoverage, languageChannels, rawChannels, generation, coverageStart) {
        if (canCheckCoverage) {
            try {
                coverageByKey = withContext(Dispatchers.Default) {
                    val originals = rawChannels.associateBy { it.key }
                    val end = coverageStart + 24 * HOUR_MS
                    val coverage = HashMap<String, GuideCoverage>(languageChannels.size)
                    for (batch in languageChannels.chunked(150)) {
                        val listings = LiveTvRepository.guideCoverageListings(batch.map { it.key }, coverageStart, end)
                        for (channel in batch) {
                            coverage[channel.key] = guideCoverage(
                                originals[channel.key] ?: channel, listings[channel.key].orEmpty(), coverageStart, end,
                            )
                        }
                    }
                    coverage
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                guideReadFailed = true
            }
        }
    }
    val channels = remember(languageChannels, coverageByKey, coverageFilter) {
        val desired = coverageFilter.coverage
        if (desired == null) languageChannels else coverageByKey?.let { coverage ->
            languageChannels.filter { coverage[it.key] == desired }
        }.orEmpty()
    }

    var nearby by remember(desktopGuide, profileId, channels, generation, gridStart, gridEnd) {
        mutableStateOf<List<LiveChannel>>(emptyList())
    }
    var cachedPrograms by remember(desktopGuide, profileId, channels, generation, gridStart, gridEnd) { mutableStateOf<Map<String, List<EpgProgram>>>(emptyMap()) }
    var archivePrograms by remember(desktopGuide, profileId, channels, generation, gridStart, gridEnd) {
        mutableStateOf<Map<String, List<EpgProgram>>>(emptyMap())
    }
    val programs = remember(cachedPrograms, archivePrograms) {
        if (archivePrograms.isEmpty()) cachedPrograms else cachedPrograms.toMutableMap().apply {
            archivePrograms.forEach { (key, rows) -> this[key] = mergeGuideArchiveRows(this[key].orEmpty(), rows) }
        }
    }
    fun pxPerMs(): Float = with(density) { hourWidth.toPx() } / HOUR_MS
    var modernViewport by remember { mutableStateOf(0L) }
    // Phones keep the whole time axis for gap/replay calculations, but only for the current page and
    // adjacent rows; the Modern guide loads only the rows and hours on screen. Never interpret a
    // pending read as an empty schedule.
    LaunchedEffect(profileId, channels, generation, gridStart, gridEnd) {
        var lastTimeRange: Pair<Long, Long>? = null
        snapshotFlow {
            val first = listState.firstVisibleItemIndex
            val last = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index
            if (modernGuide != null) {
                val viewportStart = gridStart + (hScroll.value / pxPerMs()).toLong()
                val step = 2 * HOUR_MS
                val page = viewportStart - viewportStart.mod(step)
                val range = if (last == null) IntRange.EMPTY else first..minOf(last, channels.lastIndex)
                Triple(range, maxOf(gridStart, page - SLOT_MS), minOf(gridEnd, page + modernViewport + step + SLOT_MS))
            } else Triple(guideRowWindow(first, last ?: first + 9, channels.size), gridStart, gridEnd)
        }.distinctUntilChanged().collectLatest { (range, from, to) ->
            if (range.isEmpty() || (modernGuide != null && modernViewport <= 0)) return@collectLatest
            val visible = range.map { channels[it] }
            val keys = visible.map { it.key }
            val timeRange = from to to
            val keep = if (modernGuide != null && lastTimeRange == timeRange) cachedPrograms else emptyMap()
            val missing = keys.filterNot { it in keep }
            val rows = if (missing.isEmpty()) emptyMap() else inputs?.programsIn?.invoke(missing, from, to)
                ?: LiveTvRepository.programsIn(missing, from, to)
            currentCoroutineContext().ensureActive()
            nearby = visible
            cachedPrograms = if (modernGuide == null) rows else keys.associateWith { rows[it] ?: keep[it].orEmpty() }
            archivePrograms = archivePrograms.filterKeys { it in cachedPrograms }
            lastTimeRange = timeRange
        }
    }
    // Derived entries stay outside the provider cache and the guide coverage filters.
    val sportsEvents by SportsRepository.events.collectAsStateWithLifecycle()
    val sportsMatches by SportsRepository.matches.collectAsStateWithLifecycle()
    val userState by LiveTvPreferences.userState.collectAsStateWithLifecycle()
    val manualAssignments = userState.epgOverrides.keys
    val playlistUpdated = remember(playlists) { playlists.associate { it.id to it.lastUpdatedMs } }
    var scheduledPrograms by remember(channels, rawChannels, manualAssignments, playlistUpdated, generation) {
        mutableStateOf<Map<String, EpgProgram>>(emptyMap())
    }
    val scheduledChannels = nearby
    LaunchedEffect(scheduledChannels, rawChannels, sportsEvents, sportsMatches, manualAssignments, playlistUpdated, generation, now / SLOT_MS) {
        scheduledPrograms = try {
            withContext(Dispatchers.Default) {
                if (scheduledChannels.isEmpty()) return@withContext emptyMap()
                val needed = scheduledChannels.mapTo(HashSet()) { it.key }
                val rawByKey = rawChannels.asSequence().filter { it.key in needed }.associateBy { it.key }
                val guideChannels = scheduledChannels.map { rawByKey[it.key] ?: it }
                val candidates = EventGuidePrograms.forGuide(
                    guideChannels, sportsEvents, sportsMatches, manualAssignments, now, playlistUpdated,
                )
                val candidateChannels = guideChannels.filter { it.key in candidates }
                buildMap {
                    for (batch in candidateChannels.chunked(150)) {
                        val events = batch.map { candidates.getValue(it.key) }
                        // The grid's light read omits descriptions. Check the full stored rows
                        // before replacing a channel-name block that could be a real listing.
                        val listings = LiveTvRepository.guideCoverageListings(
                            batch.map { it.key }, events.minOf { it.startMs }, events.maxOf { it.stopMs },
                        )
                        for ((index, channel) in batch.withIndex()) {
                            val event = events[index]
                            val hasListing = listings[channel.key].orEmpty().any {
                                it.startMs < event.stopMs && it.stopMs > event.startMs && !isGuidePlaceholder(it, channel)
                            }
                            if (!hasListing) put(channel.key, event)
                        }
                    }
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            emptyMap()
        }
    }
    var detail by remember { mutableStateOf<Pair<LiveChannel, EpgProgram>?>(null) }
    var channelActions by remember { mutableStateOf<LiveChannel?>(null) }
    var stationToCheck by remember { mutableStateOf<LiveChannel?>(null) }
    LaunchedEffect(scheduledPrograms, programs, cachedPrograms, now) {
        val (channel, open) = detail ?: return@LaunchedEffect
        if (open.eventScheduleEstimatedEnd != null &&
            (open.stopMs <= now || (channel.key !in cachedPrograms && modernGuide == null) ||
                // The Modern guide keeps a show open after its row scrolls out of the loaded range.
                (channel.key in cachedPrograms && (scheduledPrograms[channel.key] != open ||
                    open !in EventGuidePrograms.merge(channel, programs[channel.key].orEmpty(), open))))
        ) detail = null
    }

    fun jumpToNow() {
        scope.launch {
            // Wide windows open on the current half-hour column, like a TV guide, so the time
            // header and the programs on air now are not cut off at the left edge.
            val offset = if (wide) (now - gridStart) - (now - gridStart).mod(SLOT_MS) else now - gridStart - 15 * 60_000L
            val target = (offset.coerceAtLeast(0) * pxPerMs()).toInt()
            hScroll.animateScrollTo(target)
        }
    }
    // Jump to now only on first open; coming back from a channel keeps the guide where it was.
    var jumpedToNow by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) { if (modernGuide == null && !jumpedToNow) { jumpedToNow = true; jumpToNow() } }
    // The grid's start moves each hour: scroll by the same amount, so the times on screen stay put.
    var scrolledFor by rememberSaveable { mutableStateOf(gridStart) }
    LaunchedEffect(gridStart) {
        val moved = gridStart - scrolledFor
        scrolledFor = gridStart
        // The Modern guide has its own time scale and keeps its own place.
        if (moved != 0L && modernGuide == null) hScroll.scrollTo((hScroll.value - (moved * pxPerMs()).toInt()).coerceAtLeast(0))
    }

    LaunchedEffect(channels, gridStart, gridEnd, generation, now / HOUR_MS) {
        snapshotFlow {
            val rows = listState.layoutInfo.visibleItemsInfo.mapNotNull { info ->
                channels.getOrNull(info.index)?.takeIf { it.key == info.key }
            }
            val offset = (hScroll.value / pxPerMs()).toLong()
            val width = (listState.layoutInfo.viewportSize.width - with(density) { channelWidth.toPx() }).coerceAtLeast(0f)
            val windowMs = if (modernGuide != null) modernViewport else if (desktopGuide) DesktopGuideWindowMs else (width / pxPerMs()).toLong()
            Triple(rows, (gridStart + offset) to minOf(gridEnd, gridStart + offset + windowMs),
                hScroll.isScrollInProgress || listState.isScrollInProgress || (if (modernGuide == null) !jumpedToNow else modernViewport <= 0))
        }.distinctUntilChanged().collectLatest { (visible, window, moving) ->
            if (moving || window.first >= minOf(window.second, LiveTvClock.nowMs())) return@collectLatest
            val keys = visible.filter { it.stalker != null }.map { it.key }
            if (keys.isEmpty()) return@collectLatest
            // Render the existing cache first. Only missing historical data of on-screen rows uses the portal API.
            val cached = LiveTvRepository.programsIn(keys, window.first, window.second)
            for (channel in visible.filter { it.stalker != null }) {
                val rows = cached[channel.key].orEmpty()
                val current = LiveTvRepository.channels.value.firstOrNull { it.key == channel.key }
                if (rows.isNotEmpty() && current?.stalker?.sourceIdentity == channel.stalker?.sourceIdentity && LiveTvRepository.isCurrentStalkerChannel(channel)) {
                    archivePrograms = archivePrograms + (channel.key to mergeGuideArchiveRows(archivePrograms[channel.key].orEmpty(), rows))
                }
            }
            val needed = archiveChannelsForViewport(visible, window.first, window.second, LiveTvClock.nowMs(), cached)
            for (channel in needed) {
                val history = LiveTvRepository.channelSchedule(channel.key, window.first, window.second)
                val current = LiveTvRepository.channels.value.firstOrNull { it.key == channel.key }
                if (current?.stalker?.sourceIdentity == channel.stalker?.sourceIdentity && LiveTvRepository.isCurrentStalkerChannel(channel)) {
                    archivePrograms = archivePrograms + (channel.key to mergeGuideArchiveRows(archivePrograms[channel.key].orEmpty(), history))
                    detail?.takeIf { it.first.key == channel.key }?.let { open ->
                        history.firstOrNull { it.startMs == open.second.startMs }?.let { detail = channel to it }
                    }
                }
            }
        }
    }

    val copyProfile by LiveTvPreferences.activeProfile.collectAsStateWithLifecycle()
    var selectingCopyChannels by remember(copyProfile, selectedGroupId, playlistId) { mutableStateOf(false) }
    val content: @Composable ColumnScope.() -> Unit = {
        if (modern == null) NuvioScreenHeader(
            title = stringResource(Res.string.livetv_guide),
            topPadding = MaterialTheme.nuvio.spacing.screenTop,
            onBack = onBack,
            modifier = Modifier.padding(horizontal = if (wide) tokens.spacing.screenHorizontal else NuvioTokens.Space.s8),
            actions = {
                if (channels.isNotEmpty() && !(searching && searchShows)) {
                    val selectLabel = stringResource(Res.string.livetv_select_channels)
                    GuideRoundButton(
                        icon = Icons.Filled.Checklist,
                        description = selectLabel,
                        onClick = { selectingCopyChannels = true },
                        modifier = Modifier.controllerFocusable(
                            id = "livetv_select_channels", zone = ControllerFocusZone.Content,
                            selectLabel = selectLabel, onSelect = { selectingCopyChannels = true },
                        ),
                    )
                    Spacer(Modifier.width(NuvioTokens.Space.s8))
                }
                GuideRoundButton(
                    icon = if (searching) Icons.Filled.Close else Icons.Filled.Search,
                    description = stringResource(Res.string.livetv_search_hint),
                    onClick = { searching = !searching; if (!searching) query = "" },
                )
                Spacer(Modifier.width(NuvioTokens.Space.s8))
                GuideRoundButton(
                    icon = Icons.Filled.Tune,
                    description = stringResource(Res.string.livetv_guide_filters),
                    onClick = { showFilters = true },
                    active = languageActive || coverageActive,
                )
                Spacer(Modifier.width(NuvioTokens.Space.s8))
                GuideRoundButton(icon = Icons.Filled.Schedule, description = stringResource(Res.string.livetv_guide_now), onClick = ::jumpToNow)
            },
        )
        val modernSearch = platformLiveTvModernSearch
        AnimatedVisibility(visible = searching) {
            if (modernSearch != null) modernSearch.Render(query, { query = it }, searchShows, { searchShows = it })
            else NuvioInputField(
                value = query,
                onValueChange = { query = it },
                placeholder = stringResource(Res.string.livetv_search_hint),
                modifier = Modifier.padding(horizontal = NuvioTokens.Space.s12, vertical = NuvioTokens.Space.s4).then(if (wide) Modifier.widthIn(max = 420.dp) else Modifier),
            )
        }
        if (!desktopGuide || (searching && modernSearch == null) || (modern == null && !searching && (languageActive || coverageActive))) {
            // Only the pills on screen are built: playlists can have hundreds of groups.
            val pills = rememberLazyListState()
            val tagged = !searching && (languageActive || coverageActive)
            val selectedPill = sections.indexOfFirst { it.group.id == selectedGroupId }
            // The open group is brought into view (coming back to the guide, or changing playlist).
            LaunchedEffect(searching, sections.size, selectedGroupId) {
                val index = selectedPill + if (tagged) 1 else 0
                if (!searching && selectedPill >= 0 && pills.layoutInfo.visibleItemsInfo.none { it.index == index }) pills.scrollToItem(index)
            }
            LazyRow(
                state = pills,
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = NuvioTokens.Space.s12, vertical = NuvioTokens.Space.s6),
            horizontalArrangement = Arrangement.spacedBy(NuvioTokens.Space.s8),
        ) {
            val searchingNow = searching && query.isNotBlank()
            if (searching && modernSearch == null) {
                item { SearchPill(stringResource(Res.string.livetv_guide_search_channels), selected = !searchShows) { searchShows = false } }
                item { SearchPill(stringResource(Res.string.livetv_guide_search_shows), selected = searchShows) { searchShows = true } }
            }
            // Channel filters on: a small tag first (tap to change them), so filtered-out channels don't look missing.
            if (tagged) item {
                val tagText = if (!coverageActive && language != null) languageLabelResForCode(language)?.let { stringResource(it) } ?: language
                    else stringResource(Res.string.livetv_guide_filtered)
                GuideFilteredTag(tagText) { showFilters = true }
            }
            if (!desktopGuide && !searching) items(sections.size) { i ->
                val s = sections[i]
                GroupPill(s.group, showCount = settings.showGroupCounts, selected = !searchingNow && selected?.group?.id == s.group.id && selectedGroupId != ChannelGroup.ALL) {
                    if (s.group.locked) unlockGroup = s.group
                    else { selectCompactGroup(s.group.id); searching = false; query = "" }
                }
            }
            if (!desktopGuide && !searching && allowAll) item {
                GroupPill(
                    ChannelGroup(ChannelGroup.ALL, allGroupTitle, 0, special = true),
                    selected = !searchingNow && selectedGroupId == ChannelGroup.ALL,
                ) { selectCompactGroup(ChannelGroup.ALL); searching = false; query = "" }
            }
        }
        }
        val displayPrograms = remember(programs, cachedPrograms, scheduledPrograms, scheduledChannels, now) {
            if (scheduledPrograms.isEmpty()) programs else programs.toMutableMap().apply {
                scheduledChannels.forEach { channel ->
                    val event = scheduledPrograms[channel.key]
                        ?.takeIf { channel.key in cachedPrograms && it.stopMs > now } ?: return@forEach
                    this[channel.key] = EventGuidePrograms.merge(channel, programs[channel.key].orEmpty(), event)
                }
            }
        }
        val emptyMessage = if (channels.isEmpty() && (languageActive || coverageActive)) stringResource(when {
            languageActive && languagesByKey == null -> Res.string.livetv_guide_filter_loading_languages
            coverageActive && guideReadFailed -> Res.string.livetv_guide_filter_guide_unavailable
            coverageActive && coverageByKey == null -> Res.string.livetv_guide_filter_loading_guide
            else -> Res.string.livetv_guide_filter_empty
        }) else null
        if (searching && searchShows) {
            GuideShowResults(
                query = query,
                channels = playlistChannels,
                fromMs = gridStart,
                toMs = now + settings.epgFutureDays.coerceAtLeast(1) * 24 * HOUR_MS,
                generation = generation,
                now = now,
                onOpen = { channel, program -> detail = channel to program },
            )
        } else {
            // A first load stores a big guide for minutes with nothing to show: say what's happening,
            // as the Live TV page does.
            if (status.loading && status.message != null &&
                ((settings.showImportProgress && !status.silent) || cachedPrograms.values.all { it.isEmpty() })
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = NuvioTokens.Space.s16, vertical = NuvioTokens.Space.s6),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(NuvioTokens.Space.s8),
                ) {
                    NuvioLoadingIndicator(size = NuvioTokens.Space.s16)
                    Text(status.message.orEmpty(), style = MaterialTheme.typography.bodySmall, color = tokens.colors.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            val corner: @Composable () -> Unit = {
                PlaylistDropdown(
                    choices = playlistChoices,
                    selectedId = playlistId,
                    allDetail = allSections.count { it.group.sourceId != null }.let { pluralStringResource(Res.plurals.livetv_ui_groups, it, it) },
                    onSelect = PlaylistFilter::select,
                    compact = true,
                    hidden = hiddenPlaylists,
                    trigger = if (modernGuide != null) LocalGuidePlaylistTrigger.current else null,
                    onRename = { choice, name ->
                        val expected = renameSources[choice.id]?.takeIf { it.name == choice.name }
                        expected != null && LiveTvRepository.renamePlaylist(expected, name)
                    },
                )
            }
            if (modernGuide != null) checkNotNull(modernState).SaveableStateProvider("guide-grid") { modernGuide.Render(
                channels, displayPrograms, state.favoriteKeys, gridStart, gridEnd, now, hScroll, listState,
                railGroups.takeUnless { searching }.orEmpty(), selectedGroupId, remember(playlists) { playlists.associate { it.id to it.name } },
                onGroup = ::selectGuideGroup,
                onPlay = { channel -> playChannel(channel, programs[channel.key]?.firstOrNull { it.isLive(now) }?.title) },
                onProgram = { channel, program -> detail = channel to program }, onChannelActions = { channelActions = it },
                onReplay = onPlayCatchup, modifier = Modifier.weight(1f), emptyMessage = emptyMessage,
                onViewport = { modernViewport = it }, loadedKeys = cachedPrograms.keys, settings = settings, corner = corner,
            ) } else LiveTvGuideGrid(
                channels = channels, programs = displayPrograms, favoriteKeys = state.favoriteKeys,
                gridStart = gridStart, gridEnd = gridEnd, now = now, hScroll = hScroll, listState = listState,
                wide = wide, onPlay = { channel -> playChannel(channel, programs[channel.key]?.firstOrNull { it.isLive(now) }?.title) },
                onProgram = { channel, program -> detail = channel to program },
                onChannelActions = if (wide) ({ channelActions = it }) else null,
                modifier = Modifier.weight(1f),
                onOpenRecordings = onOpenRecordings,
                emptyMessage = emptyMessage,
                loadedKeys = cachedPrograms.keys,
                groupRail = if (desktopGuide && !searching && railGroups.isNotEmpty()) ({ railModifier ->
                    WideGuideGroupRail(railGroups, selectedGroupId, onGroup = ::selectGuideGroup, modifier = railModifier)
                }) else null,
                corner = corner,
            )
        }
    }

    val root = modifier.fillMaxSize().statusBarsPadding().liveTvSideInsets()
    if (modern != null) {
        val actions = buildList {
            add(LiveTvModernAction(if (searching) Icons.Filled.Close else Icons.Filled.Search, stringResource(Res.string.livetv_search_hint), LiveTvModernAction.SEARCH) {
                searching = !searching; if (!searching) query = ""
            })
            add(LiveTvModernAction(Icons.Filled.Tune, stringResource(Res.string.livetv_guide_filters), LiveTvModernAction.FILTERS) { showFilters = true })
            if (channels.isNotEmpty() && !(searching && searchShows)) {
                add(LiveTvModernAction(Icons.Filled.Checklist, stringResource(Res.string.livetv_select_channels)) { selectingCopyChannels = true })
            }
            onOpenSettings?.let { add(LiveTvModernAction(Icons.Filled.Settings, stringResource(Res.string.livetv_settings), LiveTvModernAction.SETTINGS, it)) }
            onOpenRecordings?.let { add(LiveTvModernAction(Icons.Filled.FiberManualRecord, stringResource(Res.string.livetv_recordings), LiveTvModernAction.RECORDINGS, it)) }
            if (isMultiviewSupported) onOpenMultiview?.let {
                add(LiveTvModernAction(Icons.Filled.Dashboard, stringResource(Res.string.livetv_ui_multiview), LiveTvModernAction.MULTIVIEW, it))
            }
            if (state.hasSources) add(LiveTvModernAction(Icons.Filled.Schedule, stringResource(Res.string.livetv_update_now), LiveTvModernAction.REFRESH) {
                LiveTvRepository.refreshAll(force = true)
            })
        }
        modern.Render(root, true, onBack, actions, emptyList(), if (searching) ({ searching = false; query = "" }) else null,
            detail != null || channelActions != null || selectingCopyChannels || showFilters || stationToCheck != null, content)
    } else Column(root.background(tokens.colors.background), content = content)

    if (selectingCopyChannels) {
        SelectChannelsToCopyDialog(
            channels = channels,
            state = state,
            editProfile = copyProfile,
            onDismiss = { selectingCopyChannels = false },
        )
    }

    if (showFilters) {
        GuideFiltersDialog(languagesByKey, onDismiss = { showFilters = false })
    }

    channelActions?.let { channel ->
        val live = programs[channel.key]?.firstOrNull { it.isLive(now) }
        ChannelActionsSheet(
            channel = channel, isFavorite = channel.key in state.favoriteKeys, customGroups = state.customGroups,
            onDismiss = { channelActions = null }, onPlay = { playChannel(channel, live?.title) },
            onWatchFromStart = live?.takeIf { LiveTvCatchup.canWatchFromStart(channel, it, now) }
                ?.let { program -> { onPlayCatchup(channel, program) } },
        )
    }

    detail?.let { (channel, program) ->
        ProgramDetailsDialog(
            channel, program, now,
            onDismiss = { detail = null },
            onPlay = {
                detail = null
                playChannel(channel, program.title.takeIf { program.eventScheduleEstimatedEnd == null && program.isLive(now) })
            },
            onReplay = if (LiveTvCatchup.isReplayable(channel, program, now)) ({ detail = null; onPlayCatchup(channel, program) }) else null,
            onOpenTitle = onOpenTitle?.let { open -> { type, id, name -> detail = null; open(type, id, name) } },
            onCheckAlternatives = if (CurrentGuideStationProbeHost(channel.key).channels().size >= 2)
                ({ detail = null; stationToCheck = channel }) else null,
        )
    }
    stationToCheck?.let { station ->
        GuideStationChecksDialog(station, onDismiss = { stationToCheck = null }, onPlay = { selected ->
            stationToCheck = null
            playChannel(selected, programs[selected.key]?.firstOrNull { it.isLive(now) }?.title)
        })
    }
}

@Composable
internal fun LiveTvGuideGrid(
    channels: List<LiveChannel>,
    programs: Map<String, List<EpgProgram>>,
    favoriteKeys: Set<String>,
    gridStart: Long,
    gridEnd: Long,
    now: Long,
    hScroll: ScrollState,
    listState: LazyListState,
    wide: Boolean,
    onPlay: (LiveChannel) -> Unit,
    onProgram: (LiveChannel, EpgProgram) -> Unit,
    modifier: Modifier = Modifier,
    onChannelActions: ((LiveChannel) -> Unit)? = null,
    onOpenRecordings: (() -> Unit)? = null,
    emptyMessage: String? = null,
    groupRail: (@Composable (Modifier) -> Unit)? = null,
    loadedKeys: Set<String>? = null,
    corner: @Composable () -> Unit = {},
) {
    if (wide) platformLiveTvGuideRenderer?.let { renderer ->
        renderer.Render(channels, programs, favoriteKeys, gridStart, gridEnd, now, hScroll, listState,
            onPlay, onProgram, onChannelActions, modifier, corner, onOpenRecordings, emptyMessage, groupRail)
        return
    }
    val tokens = MaterialTheme.nuvio
    val density = LocalDensity.current
    val channelWidth = if (wide) LiveTvWideGuideChannelWidth else ChannelColumnWidth
    val hourWidth = if (wide) LiveTvWideGuideHourWidth else HourWidth
    val pxPerMs = { with(density) { hourWidth.toPx() } / HOUR_MS }
    val settings by LiveTvPreferences.settings.collectAsStateWithLifecycle()
    val userState by LiveTvPreferences.userState.collectAsStateWithLifecycle()
    Column(modifier) {
        // Time ruler, with the playlist menu in the corner above the channel column.
        Row(modifier = Modifier.fillMaxWidth().height(34.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(modifier = Modifier.width(channelWidth).padding(start = NuvioTokens.Space.s8, end = NuvioTokens.Space.s4)) {
                corner()
            }
            Box(modifier = Modifier.weight(1f).fillMaxHeight().then(if (wide) Modifier.padding(end = 9.dp) else Modifier).horizontalScroll(hScroll, enabled = false)) {
                Row(modifier = Modifier.fillMaxHeight(), verticalAlignment = Alignment.CenterVertically) {
                    var t = gridStart
                    while (t < gridEnd) {
                        val current = now >= t && now < t + SLOT_MS
                        Text(
                            text = formatClock(t),
                            style = MaterialTheme.typography.labelMedium,
                            color = if (current) tokens.colors.textPrimary else tokens.colors.textMuted,
                            fontWeight = if (current) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 1,
                            modifier = Modifier.width(hourWidth / 2).padding(start = NuvioTokens.Space.s6),
                        )
                        t += SLOT_MS
                    }
                }
                NowLine(gridStart, now, pxPerMs, height = 34.dp)
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize().then(if (wide) Modifier.padding(end = 9.dp) else Modifier),
                verticalArrangement = Arrangement.spacedBy(if (wide) 4.dp else RowGap),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(top = NuvioTokens.Space.s2, bottom = nuvioSafeBottomPadding(NuvioTokens.Space.s16)),
            ) {
                if (emptyMessage != null) item {
                    Text(emptyMessage, color = tokens.colors.textSecondary, modifier = Modifier.padding(NuvioTokens.Space.s16))
                }
                items(channels, key = { it.key }) { channel ->
                    val quality = if (settings.showQualityBadges) {
                        val measured = GuideQuality.lastPlayed(channel, userState.channelQuality)
                        remember(channel, measured) { GuideQuality.badge(channel, measured) }
                    } else null
                    GuideRow(
                        channel = channel,
                        settings = settings,
                        quality = quality,
                        isFavorite = channel.key in favoriteKeys,
                        programs = programs[channel.key].orEmpty(),
                        loaded = loadedKeys == null || channel.key in loadedKeys,
                        gridStart = gridStart,
                        gridEnd = gridEnd,
                        now = now,
                        hScroll = hScroll,
                        pxPerMs = pxPerMs,
                        onPlay = { onPlay(channel) },
                        onProgram = { onProgram(channel, it) },
                        onChannelActions = onChannelActions?.let { action -> { action(channel) } },
                        wide = wide,
                        channelWidth = channelWidth,
                    )
                }
            }
            if (wide) NuvioDesktopVerticalScrollbar(listState, Modifier.align(Alignment.CenterEnd).fillMaxHeight())
        }
        if (wide) NuvioDesktopHorizontalScrollbar(hScroll, Modifier.fillMaxWidth().padding(start = channelWidth, end = 9.dp).height(12.dp))
    }
}

@Composable
private fun NowLine(gridStart: Long, now: Long, pxPerMs: () -> Float, height: Dp) {
    // Settings > Live TV > Channel Display > Now line (shared with the TV app).
    val settings by LiveTvPreferences.settings.collectAsStateWithLifecycle()
    if (!settings.showNowLine) return
    val density = LocalDensity.current
    val x = with(density) { ((now - gridStart) * pxPerMs()).toDp() }
    if (x > 0.dp) {
        Box(modifier = Modifier.offset(x = x).width(2.dp).height(height).background(MaterialTheme.nuvio.colors.accent))
    }
}

@Composable
private fun GuideRow(
    channel: LiveChannel,
    settings: LiveTvSettings,
    quality: String?,
    isFavorite: Boolean,
    programs: List<EpgProgram>,
    loaded: Boolean,
    gridStart: Long,
    gridEnd: Long,
    now: Long,
    hScroll: androidx.compose.foundation.ScrollState,
    pxPerMs: () -> Float,
    onPlay: () -> Unit,
    onProgram: (EpgProgram) -> Unit,
    onChannelActions: (() -> Unit)?,
    wide: Boolean,
    channelWidth: Dp,
) {
    val tokens = MaterialTheme.nuvio
    val density = LocalDensity.current
    val rowHeight = when {
        settings.detailedGuideRows -> if (settings.twoLineProgramTitles) 96.dp else 88.dp
        settings.compactRows && !settings.twoLineChannelNames -> if (settings.twoLineProgramTitles) 56.dp else 52.dp
        settings.twoLineProgramTitles -> 76.dp
        wide -> 58.dp
        else -> 64.dp
    }
    Row(modifier = Modifier.fillMaxWidth().height(rowHeight)) {
        GuideChannelTile(
            channel = channel,
            settings = settings,
            quality = quality,
            isFavorite = isFavorite,
            onPlay = onPlay,
            wide = wide,
            onActions = onChannelActions,
            modifier = Modifier.width(channelWidth).fillMaxHeight().padding(start = NuvioTokens.Space.s8, end = NuvioTokens.Space.s6),
        )
        Box(modifier = Modifier.weight(1f).fillMaxHeight()
            .then(if (wide) Modifier.onDesktopHorizontalWheel { hScroll.dispatchRawDelta(it) } else Modifier)
            .horizontalScroll(hScroll)) {
            val totalWidth = with(density) { ((gridEnd - gridStart) * pxPerMs()).toDp() }
            Box(modifier = Modifier.width(totalWidth).fillMaxHeight()) {
                if (loaded && programs.isEmpty()) {
                    Box(
                        modifier = Modifier.fillMaxSize().padding(end = NuvioTokens.Space.s4).clip(RoundedCornerShape(NuvioTokens.Radius.lg)).background(tokens.colors.surface.copy(alpha = 0.6f)),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        Text(stringResource(Res.string.livetv_guide_no_info), style = MaterialTheme.typography.bodySmall, color = tokens.colors.textMuted, modifier = Modifier.padding(start = NuvioTokens.Space.s12))
                    }
                }
                // Already aired on a catch-up channel with nothing listed: an hour at a time, each
                // replayable by the clock (named after the channel). Portals replay listed shows only.
                if (loaded && channel.catchup != null && channel.stalker == null) {
                    pastGaps(programs, gridStart, minOf(now, gridEnd)).forEach { gap ->
                        if (!CatchupUrlBuilder.isAvailable(channel.catchup, gap.startMs, now)) return@forEach
                        val x = with(density) { ((gap.startMs - gridStart) * pxPerMs()).toDp() }
                        val w = with(density) { ((gap.stopMs - gap.startMs) * pxPerMs()).toDp() } - NuvioTokens.Space.s4
                        if (w <= 0.dp) return@forEach
                        val shape = RoundedCornerShape(NuvioTokens.Radius.lg)
                        Box(
                            modifier = Modifier
                                .offset(x = x)
                                .width(w)
                                .fillMaxHeight()
                                .clip(shape)
                                .background(tokens.colors.surface)
                                .border(1.dp, tokens.colors.textPrimary.copy(alpha = 0.06f), shape)
                                .clickable { onProgram(EpgProgram(startMs = gap.startMs, stopMs = gap.stopMs, title = channel.name)) },
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            Row(modifier = Modifier.padding(horizontal = NuvioTokens.Space.s10), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(NuvioTokens.Space.s4)) {
                                Icon(Icons.Filled.Replay, contentDescription = null, tint = tokens.colors.textMuted, modifier = Modifier.width(12.dp).height(12.dp))
                                Text(formatClock(gap.startMs), style = MaterialTheme.typography.labelSmall, color = tokens.colors.textMuted, maxLines = 1)
                            }
                        }
                    }
                }
                programs.forEach { p ->
                    val start = p.startMs.coerceAtLeast(gridStart)
                    val stop = p.stopMs.coerceAtMost(gridEnd)
                    if (stop <= start) return@forEach
                    val x = with(density) { ((start - gridStart) * pxPerMs()).toDp() }
                    val w = with(density) { ((stop - start) * pxPerMs()).toDp() } - NuvioTokens.Space.s4
                    if (w <= 0.dp) return@forEach
                    val fromSchedule = p.eventScheduleEstimatedEnd != null
                    val live = !fromSchedule && p.isLive(now)
                    val replayable = !live && LiveTvCatchup.isReplayable(channel, p, now)
                    val shape = RoundedCornerShape(NuvioTokens.Radius.lg)
                    val interaction = if (wide) remember(p.startMs) { MutableInteractionSource() } else null
                    val highlight = interaction?.isHoveredOrFocused() == true
                    Box(
                        modifier = Modifier
                            .offset(x = x)
                            .width(w)
                            .fillMaxHeight()
                            .clip(shape)
                            .background(when {
                                highlight -> tokens.colors.accent.copy(alpha = 0.32f).compositeOver(tokens.colors.surfaceCard)
                                live -> tokens.colors.accent.copy(alpha = 0.22f).compositeOver(tokens.colors.surfaceCard)
                                else -> tokens.colors.surface
                            })
                            .border(1.dp, if (highlight) tokens.colors.accent else if (live) tokens.colors.accent.copy(alpha = 0.4f) else tokens.colors.textPrimary.copy(alpha = 0.06f), shape)
                            .then(if (wide) Modifier.onDesktopSecondaryClick { onProgram(p) }.onPreviewKeyEvent {
                                if (it.key == Key.Enter || it.key == Key.NumPadEnter) {
                                    if (it.type == KeyEventType.KeyUp) onPlay()
                                    true
                                } else false
                            } else Modifier)
                            .clickable(interactionSource = interaction, role = if (wide) Role.Button else null) { onProgram(p) },
                    ) {
                        Column(modifier = Modifier.stayInView(hScroll, x).padding(horizontal = NuvioTokens.Space.s10, vertical = NuvioTokens.Space.s6)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(NuvioTokens.Space.s4)) {
                                if (replayable) {
                                    Icon(Icons.Filled.Replay, contentDescription = null, tint = tokens.colors.textMuted, modifier = Modifier.width(12.dp).height(12.dp))
                                }
                                Text(
                                    text = localizedGuideTitle(p.title) +
                                        (p.episode?.takeIf { settings.showEpisodeNumbers }?.let { "  ·  $it" } ?: ""),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = tokens.colors.textPrimary,
                                    fontWeight = if (live) FontWeight.SemiBold else FontWeight.Medium,
                                    maxLines = if (settings.twoLineProgramTitles) 2 else 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (settings.detailedGuideRows && w > 90.dp) {
                                (p.category ?: p.description)?.let {
                                    Text(it, style = MaterialTheme.typography.labelSmall, color = tokens.colors.textSecondary,
                                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                            if (w > 50.dp && (!settings.compactRows || fromSchedule)) {
                                if (!fromSchedule && w > 120.dp && isDayLong(p.startMs, p.stopMs)) {
                                    DayLongBlockTimes(p.startMs, p.stopMs, MaterialTheme.typography.labelSmall, tokens.colors.textMuted)
                                } else Text(
                                    text = when {
                                        fromSchedule -> stringResource(Res.string.livetv_guide_event_schedule)
                                        w > 120.dp -> programTimeSpan(p.startMs, p.stopMs)
                                        else -> formatClock(p.startMs)
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = tokens.colors.textMuted,
                                    maxLines = 1,
                                )
                            }
                        }
                        if (live && w > 70.dp) {
                            NuvioProgressBar(
                                progress = p.progress(now),
                                height = NuvioTokens.Space.s3,
                                fillColor = tokens.colors.accent,
                                modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(start = NuvioTokens.Space.s10, end = NuvioTokens.Space.s10, bottom = NuvioTokens.Space.s6),
                            )
                        }
                    }
                }
                NowLine(gridStart, now, pxPerMs, height = rowHeight)
            }
        }
    }
}

/** The channel's tile in the guide: logo, name and number, as the Channel Display settings say. */
@Composable
private fun GuideChannelTile(
    channel: LiveChannel,
    settings: LiveTvSettings,
    quality: String?,
    isFavorite: Boolean,
    onPlay: () -> Unit,
    modifier: Modifier = Modifier,
    wide: Boolean,
    onActions: (() -> Unit)?,
) {
    val tokens = MaterialTheme.nuvio
    val showLogo = settings.phoneChannelLogos
    val showName = wide || settings.phoneChannelNames
    val showNumber = settings.phoneChannelNumbers
    val shape = RoundedCornerShape(NuvioTokens.Radius.lg)
    if (wide) {
        val interaction = remember { MutableInteractionSource() }
        val highlight = interaction.isHoveredOrFocused()
        Box(modifier) {
            Row(
                modifier = Modifier.fillMaxSize().clip(shape)
                    .background(if (highlight) tokens.colors.surfaceCard else tokens.colors.surface)
                    .border(1.dp, if (highlight) tokens.colors.accent else tokens.colors.textPrimary.copy(alpha = 0.06f), shape)
                    .then(if (onActions != null) Modifier.onDesktopSecondaryClick(onActions) else Modifier)
                    .clickable(interactionSource = interaction, role = Role.Button, onClick = onPlay)
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (showLogo) ChannelLogo(channel, width = 42.dp, height = 30.dp, inset = 3.dp)
                Column(Modifier.weight(1f)) {
                    Text(channel.name, color = tokens.colors.textPrimary, style = MaterialTheme.typography.labelMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (showNumber) Text(channel.number.toString(), color = tokens.colors.textMuted, style = MaterialTheme.typography.labelSmall)
                }
            }
            if (isFavorite) FavoriteBadge(Modifier.align(Alignment.TopEnd).padding(3.dp))
        }
        return
    }
    Box(modifier = modifier) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .clip(shape)
                .background(tokens.colors.surface)
                .border(1.dp, tokens.colors.textPrimary.copy(alpha = 0.06f), shape)
                .clickable(onClick = onPlay)
                .padding(top = if (!showLogo && quality != null) NuvioTokens.Space.s12 else 0.dp)
                .padding(NuvioTokens.Space.s3),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            when {
                // Only logos: the logo fills the tile.
                showLogo && !showName && !showNumber -> LogoFill(channel, Modifier.fillMaxSize())
                showLogo -> {
                    LogoFill(channel, Modifier.fillMaxWidth().weight(1f))
                    val line = listOfNotNull(
                        channel.number.toString().takeIf { showNumber },
                        channel.name.takeIf { showName },
                    ).joinToString("  ")
                    Text(line, style = MaterialTheme.typography.labelSmall, color = tokens.colors.textSecondary, maxLines = if (settings.twoLineChannelNames) 2 else 1, overflow = TextOverflow.Ellipsis)
                }
                else -> {
                    if (showNumber) {
                        Text(
                            channel.number.toString(),
                            style = if (showName) MaterialTheme.typography.labelMedium else MaterialTheme.typography.titleMedium,
                            color = if (showName) tokens.colors.textMuted else tokens.colors.textPrimary,
                            fontWeight = if (showName) FontWeight.Normal else FontWeight.SemiBold,
                            maxLines = 1,
                        )
                    }
                    if (showName) {
                        Text(
                            channel.name,
                            style = MaterialTheme.typography.labelMedium,
                            color = tokens.colors.textPrimary,
                            fontWeight = FontWeight.Medium,
                            textAlign = TextAlign.Center,
                            maxLines = if (showNumber) 2 else 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
        if (quality != null) {
            Text(
                quality,
                modifier = Modifier.align(Alignment.TopStart).padding(NuvioTokens.Space.s3)
                    .background(Color.Black.copy(alpha = 0.78f), RoundedCornerShape(4.dp))
                    .padding(horizontal = NuvioTokens.Space.s3),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                maxLines = 1,
            )
        }
        // Favorites: a small star on the tile's corner.
        if (isFavorite && settings.showGuideFavoriteBadge) {
            FavoriteBadge(Modifier.align(Alignment.TopEnd).padding(NuvioTokens.Space.s3))
        }
        // Catch-up: a small clock on the opposite corner.
        if (channel.catchup != null && settings.showGuideCatchupBadge) {
            Box(
                modifier = Modifier.align(Alignment.BottomEnd).padding(NuvioTokens.Space.s3).size(16.dp)
                    .clip(RoundedCornerShape(NuvioTokens.Radius.full)).background(Color.Black.copy(alpha = 0.6f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Filled.History, contentDescription = stringResource(Res.string.live_guide_catchup_icon), tint = Color.White.copy(alpha = 0.85f), modifier = Modifier.size(11.dp))
            }
        }
    }
}

@Composable
private fun LogoFill(channel: LiveChannel, modifier: Modifier) {
    val tokens = MaterialTheme.nuvio
    val logo = channel.logo?.takeIf { it.isNotBlank() }
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        if (logo != null) {
            AsyncImage(model = logo, contentDescription = channel.name, modifier = Modifier.fillMaxSize().padding(NuvioTokens.Space.s2), contentScale = ContentScale.Fit)
        } else {
            Text(channel.name.trim().take(3).uppercase(), style = MaterialTheme.typography.labelLarge, color = tokens.colors.textMuted, fontWeight = FontWeight.Bold, maxLines = 1)
        }
    }
}

/** A group in the guide's top row (its name as written in the playlist): filled with the theme colour when picked. */
@Composable
private fun GroupPill(group: ChannelGroup, selected: Boolean, showCount: Boolean = false, onClick: () -> Unit) {
    val tokens = MaterialTheme.nuvio
    val shape = RoundedCornerShape(NuvioTokens.Radius.full)
    Row(
        modifier = Modifier
            .clip(shape)
            .background(if (selected) tokens.colors.accent else Color.Transparent)
            .border(1.dp, if (selected) tokens.colors.accent else tokens.colors.textPrimary.copy(alpha = 0.16f), shape)
            .clickable(onClick = onClick)
            .padding(horizontal = NuvioTokens.Space.s12, vertical = NuvioTokens.Space.s8),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(NuvioTokens.Space.s6),
    ) {
        val color = if (selected) tokens.colors.onAccent else tokens.colors.textSecondary
        if (group.locked) Icon(Icons.Filled.Lock, contentDescription = null, tint = color, modifier = Modifier.size(14.dp))
        val name = groupTitleWithFlag(group)
        Text(if (showCount && !group.locked) name + " · " + group.count else name, style = MaterialTheme.typography.labelLarge, color = color, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1)
    }
}

@Composable
private fun GuideFilteredTag(text: String, onClick: () -> Unit) {
    val tokens = MaterialTheme.nuvio
    val shape = RoundedCornerShape(NuvioTokens.Radius.full)
    Row(
        modifier = Modifier
            .clip(shape)
            .background(tokens.colors.accent.copy(alpha = 0.16f))
            .clickable(onClick = onClick)
            .padding(horizontal = NuvioTokens.Space.s12, vertical = NuvioTokens.Space.s8),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(NuvioTokens.Space.s4),
    ) {
        Icon(Icons.Outlined.FilterAlt, contentDescription = null, tint = tokens.colors.accent, modifier = Modifier.size(14.dp))
        Text(text, style = MaterialTheme.typography.labelLarge, color = tokens.colors.accent, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
private fun SearchPill(title: String, selected: Boolean, onClick: () -> Unit) {
    GroupPill(ChannelGroup("search:$title", title, 0, special = true), selected = selected, onClick = onClick)
}

/** The guide search's "Shows" list: every airing of a show (past, on now and ahead), soonest first. */
@Composable
private fun GuideShowResults(
    query: String,
    channels: List<LiveChannel>,
    fromMs: Long,
    toMs: Long,
    generation: Any?,
    now: Long,
    onOpen: (LiveChannel, EpgProgram) -> Unit,
) {
    val tokens = MaterialTheme.nuvio
    val byKey = remember(channels) { channels.associateBy { it.key } }
    val q = query.trim()
    val results by produceState<List<Pair<String, EpgProgram>>?>(null, q, byKey, fromMs / HOUR_MS, generation) {
        if (q.length < 3) { value = emptyList(); return@produceState }
        delay(250) // typing
        value = runCatching { LiveTvRepository.titleAirings(q, byKey.keys, fromMs, toMs) }.getOrDefault(emptyList())
    }
    val list = results
    when {
        q.length < 3 -> GuideSearchNote(stringResource(Res.string.livetv_guide_search_type_more))
        list == null -> Unit
        list.isEmpty() -> GuideSearchNote(stringResource(Res.string.livetv_guide_search_no_shows))
        else -> LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(RowGap),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                start = NuvioTokens.Space.s12, end = NuvioTokens.Space.s12,
                top = NuvioTokens.Space.s4, bottom = nuvioSafeBottomPadding(NuvioTokens.Space.s16),
            ),
        ) {
            items(list, key = { (ch, p) -> "$ch|${p.startMs}" }) { (key, p) ->
                val channel = byKey[key] ?: return@items
                val live = p.isLive(now)
                val replayable = !live && LiveTvCatchup.isReplayable(channel, p, now)
                val shape = RoundedCornerShape(NuvioTokens.Radius.lg)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(shape)
                        .background(if (live) tokens.colors.accent.copy(alpha = 0.22f).compositeOver(tokens.colors.surfaceCard) else tokens.colors.surface)
                        .clickable { onOpen(channel, p) }
                        .padding(NuvioTokens.Space.s8),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(NuvioTokens.Space.s10),
                ) {
                    ChannelLogo(channel, width = 56.dp, height = 36.dp)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            localizedGuideTitle(p.title),
                            style = MaterialTheme.typography.bodyMedium, color = tokens.colors.textPrimary,
                            fontWeight = if (live) FontWeight.SemiBold else FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            com.nuvio.app.features.livetv.sports.SportsDates.dayLabel(p.startMs) + " · " + formatClock(p.startMs) + " – " + formatClock(p.stopMs) + " · " + channel.name,
                            style = MaterialTheme.typography.labelSmall, color = tokens.colors.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (replayable) Icon(Icons.Filled.Replay, contentDescription = null, tint = tokens.colors.textMuted, modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}

@Composable
private fun GuideSearchNote(text: String) {
    Text(
        text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.nuvio.colors.textMuted,
        modifier = Modifier.fillMaxWidth().padding(NuvioTokens.Space.s16),
    )
}

@Composable
private fun GuideRoundButton(icon: ImageVector, description: String, onClick: () -> Unit, active: Boolean = false, modifier: Modifier = Modifier) {
    val tokens = MaterialTheme.nuvio
    Box(
        modifier = modifier.size(38.dp).clip(CircleShape).background(tokens.colors.surface).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon, contentDescription = description,
            tint = if (active) tokens.colors.accent else tokens.colors.textPrimary,
            modifier = Modifier.size(NuvioTokens.Icon.md),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ProgramDetailsDialog(
    channel: LiveChannel,
    program: EpgProgram,
    now: Long,
    onDismiss: () -> Unit,
    onPlay: () -> Unit,
    /** Set when the show can be replayed from catch-up. */
    onReplay: (() -> Unit)? = null,
    /** Find in Nuvio: opens the show's movie or series page ("movie"/"series", TMDB id, name). */
    onOpenTitle: ((type: String, tmdbId: Int, title: String) -> Unit)? = null,
    onCheckAlternatives: (() -> Unit)? = null,
) {
    val tokens = MaterialTheme.nuvio
    val fromSchedule = program.eventScheduleEstimatedEnd != null
    var full by remember(channel.key, program) { mutableStateOf(program) }
    val findable = !fromSchedule && onOpenTitle != null && NuvioTitleFind.canLookUp(program, channel.name)
    var finding by remember(program) { mutableStateOf(false) }
    var pickFor by remember(program) { mutableStateOf<EpgProgram?>(null) }
    /** Fix match open for this show: the pick is saved and used by Find in Nuvio (and Recordings). */
    var fixFor by remember(program) { mutableStateOf<EpgProgram?>(null) }
    val fixes by com.nuvio.app.features.livetv.data.TitleMatchFixes.fixes.collectAsStateWithLifecycle()
    val findScope = rememberCoroutineScope()
    fun openPick(c: com.nuvio.app.features.livetv.data.TitleMatchFixes.Candidate) {
        onOpenTitle?.invoke(if (c.series) "series" else "movie", c.tmdbId, c.name)
    }
    LaunchedEffect(channel.key, program) {
        if (!fromSchedule) {
            optionalGuideDetails { LiveTvRepository.programDetails(channel.key, program.startMs) }
                ?.takeIf { program.matchesGuideAiring(it) }?.let { full = it }
        }
    }
    val schedules by remember { LiveTvRecordingScheduler.start(); LiveTvRecordingScheduler.schedules }.collectAsStateWithLifecycle()
    val scheduled = remember(schedules, program) { LiveTvRecordingScheduler.isScheduled(channel.key, program) }
    val user by LiveTvPreferences.userState.collectAsStateWithLifecycle()
    val reminded = remember(user.reminders, program) { LiveTvReminders.isSet(channel.key, program.startMs) }
    val upcoming = !fromSchedule && program.startMs > now
    val calendarBell = rememberCalendarLiveBell(full, channel, enabled = !fromSchedule)
    // Record: a show still to come or on now; a past show too when the channel keeps it in catch-up.
    val recordable = !fromSchedule && !LiveTvRepository.isPlaceholderTitle(program.title) &&
        (program.stopMs > now || LiveTvCatchup.isReplayable(channel, program, now))
    val windowHeight = LocalWindowInfo.current.containerDpSize.height
    DialogSurface(
        onDismissRequest = onDismiss,
        modifier = if (com.nuvio.app.isDesktop && windowHeight > 0.dp) {
            Modifier.heightIn(max = (windowHeight - NuvioTokens.Space.s48).coerceAtLeast(0.dp))
        } else Modifier,
        title = com.nuvio.app.features.livetv.model.guideTitleWithSub(localizedGuideTitle(full.title), full.subTitle),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(tokens.spacing.listGap),
        ) {
            Text(
                text = channel.name + "  ·  " + programTimeSpan(full.startMs, full.stopMs) + (full.episode?.let { "  ·  $it" } ?: ""),
                style = MaterialTheme.typography.bodyMedium,
                color = tokens.colors.textSecondary,
            )
            if (fromSchedule) {
                Text(
                    text = stringResource(
                        if (program.eventScheduleEstimatedEnd == true) Res.string.livetv_guide_event_estimated_end
                        else Res.string.livetv_guide_event_schedule,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.colors.textMuted,
                )
            }
            if (com.nuvio.app.isDesktop && (recordable || upcoming)) {
                Text(desktopLiveTvStayOpenNote, style = MaterialTheme.typography.bodySmall, color = tokens.colors.textMuted)
            }
            if (recordable || upcoming || calendarBell != null || findable) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(NuvioTokens.Space.s8),
                    verticalArrangement = Arrangement.spacedBy(NuvioTokens.Space.s8),
                ) {
                    // One clear match: its page. Otherwise a short list of likely titles to pick from.
                    if (findable) Chip(
                        label = stringResource(if (finding) Res.string.livetv_find_in_nuvio_finding else Res.string.livetv_find_in_nuvio),
                        selected = false,
                        onClick = {
                            if (finding) return@Chip
                            finding = true
                            findScope.launch {
                                val match = NuvioTitleFind.clearMatch(full)
                                finding = false
                                if (match != null) openPick(match) else pickFor = full
                            }
                        },
                    )
                    // Find in Nuvio opens a different title with the same name: pick the right one.
                    if (findable) Chip(
                        label = stringResource(Res.string.livetv_fix_match),
                        selected = com.nuvio.app.features.livetv.data.TitleMatchFixes.recordingKey(full.title) in fixes,
                        onClick = { fixFor = full },
                    )
                    calendarBell?.let { CalendarLiveBellChip(it) }
                    if (upcoming) {
                        Chip(
                            label = stringResource(if (reminded) Res.string.livetv_reminder_set else Res.string.livetv_remind_me),
                            selected = reminded,
                            onClick = {
                                LiveTvReminders.start()
                                if (LiveTvReminders.toggle(Reminder(channel.key, channel.name, full.title, program.startMs))) askForNotices(onRefused = onDismiss)
                            },
                        )
                    }
                    if (recordable) Chip(
                        label = stringResource(if (scheduled) Res.string.livetv_rec_cancel else Res.string.livetv_rec_record),
                        selected = scheduled,
                        onClick = {
                            if (scheduled) LiveTvRecordingScheduler.cancel(channel.key, program.startMs)
                            else { LiveTvRecordingScheduler.add(channel, full, onResult = { NuvioToastController.show(it) }); askForNotices() }
                            onDismiss()
                        },
                    )
                    val series = LiveTvRecordingScheduler.seriesFor(channel.key, program.title)
                    if (recordable) Chip(
                        label = stringResource(Res.string.livetv_rec_series),
                        selected = series != null,
                        onClick = {
                            if (series != null) LiveTvRecordingScheduler.removeSeries(series.id)
                            else { LiveTvRecordingScheduler.addSeries(channel, full, onResult = { NuvioToastController.show(it) }); askForNotices() }
                            onDismiss()
                        },
                    )
                    // Only the airings the guide marks as NEW (no repeats).
                    if (recordable && series == null) Chip(
                        label = stringResource(Res.string.livetv_rec_series_new_only),
                        selected = false,
                        onClick = {
                            LiveTvRecordingScheduler.addSeries(channel, full, newOnly = true, onResult = { NuvioToastController.show(it) })
                            askForNotices()
                            onDismiss()
                        },
                    )
                }
            }
            full.category?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = tokens.colors.textMuted) }
            full.descriptionText?.takeIf { it.isNotBlank() }?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium, color = tokens.colors.textPrimary, maxLines = 12, overflow = TextOverflow.Ellipsis)
            }
            if (full.people.isNotEmpty()) {
                Text(full.people.joinToString(", "), style = MaterialTheme.typography.bodySmall, color = tokens.colors.textMuted, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
        }
        pickFor?.let { p ->
            val series = NuvioTitleFind.seriesHint(p)
            FixMatchSheet(
                title = channel.name,
                scopeNote = localizedGuideTitle(p.title),
                key = "",
                initialQuery = NuvioTitleFind.queryOf(p, series),
                initialSeries = series,
                initialYear = NuvioTitleFind.yearOf(p, series),
                onDismiss = { pickFor = null },
                heading = stringResource(Res.string.livetv_find_in_nuvio_pick),
                onPicked = { c -> pickFor = null; openPick(c) },
            )
        }
        fixFor?.let { p ->
            val series = NuvioTitleFind.seriesHint(p)
            FixMatchSheet(
                title = localizedGuideTitle(p.title),
                scopeNote = stringResource(Res.string.livetv_fix_match_guide_scope),
                key = com.nuvio.app.features.livetv.data.TitleMatchFixes.recordingKey(p.title),
                initialQuery = NuvioTitleFind.queryOf(p, series),
                initialSeries = series,
                initialYear = NuvioTitleFind.yearOf(p, series),
                onDismiss = { fixFor = null },
            )
        }
        DialogButtons {
            DialogButton(text = stringResource(Res.string.action_close), onClick = onDismiss)
            if (onCheckAlternatives != null) DialogButton(text = stringResource(Res.string.livetv_guide_check_action), onClick = onCheckAlternatives)
            if (onReplay != null) {
                DialogButton(
                    text = stringResource(if (program.isLive(now)) Res.string.livetv_watch_from_start else Res.string.livetv_replay),
                    style = if (program.isLive(now)) DialogButtonStyle.Secondary else DialogButtonStyle.Primary,
                    onClick = onReplay,
                )
            }
            if (program.isLive(now)) {
                DialogButton(text = stringResource(Res.string.action_play), style = DialogButtonStyle.Primary, onClick = onPlay)
            }
        }
    }
}

/** A stretch of the guide with nothing listed. */
private class GuideGap(val startMs: Long, val stopMs: Long)

/**
 * The times between [fromMs] and [toMs] (already aired) that no show in [programs] covers, each
 * cut at the hour so every part can be replayed on its own.
 */
private fun pastGaps(programs: List<EpgProgram>, fromMs: Long, toMs: Long): List<GuideGap> {
    if (toMs <= fromMs) return emptyList()
    val hour = 3_600_000L
    val out = ArrayList<GuideGap>()
    var t = fromMs
    fun addGap(a: Long, b: Long) {
        var s = a
        while (s < b) {
            val nextHour = s - ((s % hour) + hour) % hour + hour
            val e = minOf(nextHour, b)
            if (e - s >= 60_000L) out += GuideGap(s, e)
            s = e
        }
    }
    for (p in programs.sortedBy { it.startMs }) {
        if (p.stopMs <= t) continue
        if (p.startMs >= toMs) break
        if (p.startMs > t) addGap(t, p.startMs)
        t = maxOf(t, p.stopMs)
        if (t >= toMs) break
    }
    if (t < toMs) addGap(t, toMs)
    return out
}

/** Bucket by eight rows so a one-row scroll need not requery the database. */
internal fun guideRowWindow(first: Int, last: Int, size: Int): IntRange {
    if (size <= 0) return IntRange.EMPTY
    val start = first.coerceIn(0, size - 1)
    val end = last.coerceIn(start, size - 1)
    return (start / 8 * 8 - 8).coerceAtLeast(0) until minOf(size, end / 8 * 8 + 16)
}
