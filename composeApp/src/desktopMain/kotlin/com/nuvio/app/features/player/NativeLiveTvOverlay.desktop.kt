// Web adaptation of Android TV livetv/mui/MuiPlayer.kt and livetv/ui/ModernPlayBar.kt.
package com.nuvio.app.features.player

import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nuvio.app.features.livetv.parental.ParentalControls
import com.nuvio.app.features.livetv.data.LiveTvPreferences
import com.nuvio.app.features.livetv.data.LiveTvRepository
import com.nuvio.app.features.livetv.data.NowNext
import com.nuvio.app.features.livetv.model.*
import com.nuvio.app.features.livetv.modern.ModernPrefs
import com.nuvio.app.features.livetv.mui.Mui
import com.nuvio.app.features.livetv.mui.MuiSyncColors
import com.nuvio.app.features.livetv.player.LiveTvCatchup
import com.nuvio.app.features.livetv.player.LiveTvPlayback
import com.nuvio.app.features.livetv.player.matchLiveChannelNumber
import com.nuvio.app.features.livetv.record.LiveTvRecorder
import com.nuvio.app.features.livetv.reminders.LiveTvReminders
import com.nuvio.app.features.livetv.sports.SportsAddonSource
import com.nuvio.app.features.livetv.sports.SportsCatalog
import com.nuvio.app.features.livetv.sports.SportsEvent
import com.nuvio.app.features.livetv.sports.Sport
import com.nuvio.app.features.livetv.ui.*
import com.nuvio.app.features.player.desktop.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import nuvio.composeapp.generated.resources.*
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource
import java.util.concurrent.atomic.AtomicInteger

internal actual val nativeLiveTvOverlayRenderer: NativeLiveTvOverlayRenderer? = NativeLiveTvOverlayRenderer { runtime, data, enabled, multiview, goLive ->
    ModernLiveTvOverlay(runtime, data, enabled, multiview, goLive)
}

private val tokenCounter = AtomicInteger()
private fun wireToken() = tokenCounter.incrementAndGet()
private fun Color.css() = "#%06x".format(toArgb() and 0xffffff)

@Composable
private fun ModernLiveTvOverlay(runtime: PlayerScreenRuntime, data: LiveTvOverlayContent, enabled: Boolean,
    multiview: (() -> Unit)?, goLive: (() -> Unit)?) {
    val owner by LiveTvPreferences.activeProfileGenerationFlow.collectAsStateWithLifecycle()
    val overlayScope = rememberCoroutineScope()
    val sleepTimer = remember(runtime, owner) {
        ModernLiveTvSleepTimer(overlayScope, owner, { LiveTvPreferences.activeProfileGeneration }) { runtime.shouldPlay = false }
    }
    DisposableEffect(sleepTimer) { onDispose { sleepTimer.stop() } }
    val controller = runtime.playerController.nativePlayerController() ?: return
    MuiSyncColors()
    val user by LiveTvPreferences.userState.collectAsStateWithLifecycle()
    val settings by LiveTvPreferences.settings.collectAsStateWithLifecycle()
    val unlocked by ParentalControls.unlocked.collectAsStateWithLifecycle()
    val visible by LiveTvViewState.list.collectAsStateWithLifecycle()
    val all by LiveTvRepository.displayChannels.collectAsStateWithLifecycle()
    val recordings by LiveTvRecorder.recordings.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { LiveTvRecorder.ensureLoaded() }
    DisposableEffect(controller) { onDispose { controller.updateModernLiveTv(null) } }

    val key = runtime.activeVideoId
    val source = runtime.activeSourceUrl
    val caughtUp = LiveTvPlayback.isCatchup(source)
    val current = (all.firstOrNull { it.key == key } ?: LiveTvPlayback.continuousChannel(source))
        ?.let { safeModernLiveTvChannel(it, user, settings, unlocked) }
    val sections = remember(data.sections, user, settings, unlocked) {
        data.sections.mapNotNull { s ->
            val channels = s.channels.filter { safeModernLiveTvChannel(it, user, settings, unlocked) != null }
            s.copy(channels = channels).takeIf { channels.isNotEmpty() }
        }
    }
    val sectionById = remember(sections) { sections.associateBy { it.group.id } }
    val shortcuts = remember(settings, sectionById) { panelShortcuts(settings, sectionById.keys) }
    val categories = remember(sections, shortcuts) { shortcuts.mapNotNull(sectionById::get) + sections.filterNot { it.group.id in shortcuts } }
    var panel by remember(owner, controller) { mutableStateOf("") }
    var category by remember(owner) { mutableStateOf<String?>(null) }
    var quickCategory by remember(owner) { mutableStateOf<String?>(null) }
    var page by remember(owner) { mutableIntStateOf(0) }
    var categoryPage by remember(owner) { mutableIntStateOf(0) }
    LaunchedEffect(enabled) { if (!enabled) panel = "" }
    var optionGroupPage by remember(owner, key) { mutableIntStateOf(0) }
    val mayShowOptions = current != null && visible.sections.any { section -> section.channels.any { it.key == key } }
    val optionGroups = if (panel == "options" && mayShowOptions) visible.customGroups.filter { g ->
        !ParentalControls.isLocked(g.id, g.name, settings, user.lockedGroups)
    } else emptyList()
    val optionPage = optionGroupPage.coerceAtMost(((optionGroups.size - 1) / LIVE_TV_PAGE_SIZE).coerceAtLeast(0))
    val groupTokens = remember(owner, key, panel, optionPage, optionGroups.map { it.id }) {
        optionGroups.modernLiveTvPage(optionPage).associateBy { wireToken() }
    }
    val recent = sectionById[ChannelGroup.RECENT]?.channels ?: remember(user.recent, all, user, settings, unlocked) {
        val byKey = all.associateBy { it.key }
        user.recent.mapNotNull { byKey[it] }.filter { it.key !in user.hiddenChannels && safeModernLiveTvChannel(it, user, settings, unlocked) != null }
    }
    val selected = sectionById[category] ?: categories.firstOrNull()
    val keysSession = remember(owner, key, source) { wireToken() }.takeIf { runtime.isContinuousLivePlayback }
    var numberMatch by remember(keysSession) { mutableStateOf<ModernLiveTvNumberMatch?>(null) }
    val keysGroupId = category ?: key?.let(ChannelPlacement::groupOf)
        ?: user.lastGroupId?.takeIf { id -> sectionById[id]?.channels?.any { it.key == key } == true }
        ?: current?.groupId?.takeIf(sectionById::containsKey)
        ?: sections.firstOrNull { section -> section.channels.any { it.key == key } }?.group?.id
    val keysGroup = sectionById[keysGroupId]
    fun previousChannel(history: LiveUserState, group: LiveGroupSection?, channels: List<LiveChannel>): LiveChannel? {
        val previous = history.previousChannelKey?.takeUnless { key != null && ChannelPlacement.baseKeyOf(key) == it }
            ?: return null
        if (group != null && group.group.id.startsWith(ChannelGroup.CUSTOM_PREFIX)) {
            val spot = ChannelPlacement.keyFor(previous, group.group.id)
            group.channels.firstOrNull { it.key == spot || it.key == previous }?.let { return it }
        }
        return channels.firstOrNull { it.key == previous && !history.hidesPlaylistOf(it) }
    }
    val previous = if (keysSession == null) null else previousChannel(user, keysGroup, all)
        ?.let { safeModernLiveTvChannel(it, user, settings, unlocked) }
    val activeQuick = quickCategory?.takeIf { it in shortcuts } ?: openingShortcut(settings, sectionById.keys)
    val quickList = sectionById[activeQuick]?.channels.orEmpty().take(12)
    val backupRows = remember(data.backups, user, settings, unlocked) {
        data.backups.flatMap { b -> b.channels.mapNotNull { c ->
            safeModernLiveTvChannel(c, user, settings, unlocked)?.let { it to b.title }
        } }
    }
    val rows = when (panel) {
        "channels", "guide" -> selected?.channels.orEmpty()
        "recent" -> recent
        "backups" -> backupRows.map { it.first }
        else -> emptyList()
    }
    val currentPage = page.coerceAtMost((rows.size - LIVE_TV_PAGE_SIZE).coerceAtLeast(0))
    val pageRows = rows.modernLiveTvWindow(currentPage)
    val baseCategoryPage = categoryPage.coerceAtMost(((categories.size - 1) / LIVE_TV_PAGE_SIZE).coerceAtLeast(0))
    val categoryRows = if (panel == "channels" || panel == "guide") categories.modernLiveTvPage(baseCategoryPage) else emptyList()
    val identity = remember(owner, key, panel, currentPage, baseCategoryPage, categoryRows.map { it.group.id }, pageRows.map { it.key }, quickList.map { it.key }, shortcuts) {
        val channels = (pageRows + quickList).distinctBy { it.key }.associateBy { wireToken() }
        val groups = categoryRows.associateBy { wireToken() }.mapValues { it.value.group.id }
        val quicks = shortcuts.take(12).associateBy { wireToken() }
        Triple(channels, groups, quicks)
    }
    val revision = remember(identity, source) { wireToken() }
    val channelTokens = identity.first.entries.associate { (token, row) -> row.key to token }
    val listings by produceState(emptyMap<String, NowNext>(), owner, key, identity, data.now, data.generation) {
        value = emptyMap()
        value = LiveTvRepository.displayedNowNext((quickList + pageRows).map { it.key }.plus(listOfNotNull(current?.key)).distinct(), data.now)
    }
    @Composable fun wireRow(c: LiveChannel, heading: String? = null, quality: String? = null): ModernLiveTvRow {
        val listing = listings[c.key]
        val now = listing?.now
        val next = listing?.next
        return ModernLiveTvRow(channelTokens[c.key] ?: 0, c.number, c.name, c.logo,
            now?.title?.let { localizedGuideTitle(it) }, next?.title?.let { localizedGuideTitle(it) },
            now?.let { "${formatClock(it.startMs)} – ${formatClock(it.stopMs)}" }, next?.let { formatClock(it.startMs) }, now?.let { formatClock(it.startMs) },
            modernLiveProgress(now, data.now), now?.descriptionText?.take(1600), quality, heading, c.key == key)
    }
    val program = current?.let { listings[it.key]?.now }
    val upcoming = current?.let { listings[it.key]?.next }?.takeIf { it.startMs > data.now }
    val activeRecording = recordings.firstOrNull { it.channelKey == key && it.isRecording }
    val canRecord = current != null && !caughtUp && current.drm == null && current.stalker == null &&
        current.sourceId != SportsAddonSource.SOURCE_ID && source.isNotBlank()
    val canStart = !caughtUp && current != null && program != null && LiveTvCatchup.canWatchFromStart(current, program, data.now)
    val actions = buildSet {
        if (categories.isNotEmpty()) { add("channels"); add("guide") }
        if (recent.isNotEmpty()) add("recent")
        if (previous != null) add("previousChannel")
        if (upcoming != null && current != null) add("remind")
        if (current != null) { add("reload"); add("hide"); add("sleep") }
        if (mayShowOptions) add("options")
        if (controller.supportsAudioDelay) add("sync")
        if (backupRows.isNotEmpty()) add("backups")
        if (runtime.subtitleTracks.isNotEmpty() || runtime.addonSubtitles.isNotEmpty()) add("subtitles")
        if (runtime.audioTracks.isNotEmpty()) add("audio")
        if (current != null) add("favorite")
        if (current != null && (activeRecording != null || canRecord)) { add("record"); add("recordUntil") }
        if (canStart) add("startOver")
        if (current != null && (caughtUp || goLive != null)) add("goLive")
        if (current != null && multiview != null) add("multiview")
    }
    val labels = mapOf(
        "play" to stringResource(Res.string.action_play), "pause" to stringResource(Res.string.compose_action_pause),
        "goLive" to stringResource(Res.string.livetv_player_go_live), "startOver" to stringResource(Res.string.livetv_watch_from_start),
        "record" to stringResource(if (activeRecording == null) Res.string.livetv_rec_record_now else Res.string.livetv_rec_stop),
        "subtitles" to stringResource(Res.string.compose_player_subtitles), "audio" to stringResource(Res.string.compose_player_audio),
        "backups" to stringResource(Res.string.livetv_ui_backups), "multiview" to stringResource(Res.string.livetv_ui_multiview),
        "favorite" to stringResource(if (key in visible.favoriteKeys) Res.string.livetv_action_remove_favorite else Res.string.livetv_action_add_favorite),
        "channels" to stringResource(Res.string.livetv_player_channels), "more" to stringResource(Res.string.compose_player_more_actions),
        "close" to stringResource(Res.string.action_close), "nextPage" to stringResource(Res.string.action_next),
        "previousPage" to stringResource(Res.string.action_previous), "next" to stringResource(Res.string.action_next), "live" to stringResource(Res.string.livetv_sports_live), "replay" to stringResource(Res.string.livetv_replay),
        "previousChannel" to stringResource(Res.string.livetv_player_previous_channel),
        "guide" to stringResource(Res.string.livetv_player_guide), "recent" to stringResource(Res.string.home_rows_recent_title),
        "remind" to stringResource(if (upcoming != null && user.reminders.any { it.channelKey == key && it.startMs == upcoming.startMs }) Res.string.livetv_calendar_reminder_cancelled else Res.string.livetv_remind_me),
        "seekBack" to stringResource(Res.string.livetv_player_web_back30), "seekForward" to stringResource(Res.string.livetv_player_web_forward30),
        "options" to stringResource(Res.string.livetv_player_web_options),
        "rename" to stringResource(Res.string.livetv_action_rename), "number" to stringResource(Res.string.livetv_action_renumber),
        "groups" to stringResource(Res.string.livetv_player_web_groups), "newGroup" to stringResource(Res.string.livetv_group_new),
        "save" to stringResource(Res.string.action_save), "cancel" to stringResource(Res.string.action_cancel),
        "on" to stringResource(Res.string.compose_action_on),
        "reload" to stringResource(Res.string.livetv_player_web_reload), "hide" to stringResource(if (key in user.hiddenChannels) Res.string.livetv_player_web_show else Res.string.livetv_player_web_hide),
        "sleep" to stringResource(Res.string.livetv_player_web_sleep), "sync" to stringResource(Res.string.compose_player_audio_delay),
        "recordUntil" to stringResource(Res.string.livetv_player_web_record_until), "off" to stringResource(Res.string.livetv_ui_off),
        "minutes" to stringResource(Res.string.livetv_player_web_minutes, "{n}"), "untilEnd" to stringResource(Res.string.livetv_player_web_until_end),
        "syncEarlier" to stringResource(Res.string.livetv_player_web_earlier), "syncLater" to stringResource(Res.string.livetv_player_web_later),
        "syncReset" to stringResource(Res.string.livetv_player_web_reset),
        "empty" to stringResource(Res.string.livetv_guide_filter_no_listings), "details" to stringResource(Res.string.details_show_details),
        "style" to stringResource(Res.string.livetv_player_web_bar_style), "fade" to stringResource(Res.string.livetv_player_web_fade),
        "panel" to stringResource(Res.string.livetv_player_web_panel),
    )
    val goal = if (current == null) null else data.goal?.takeIf { it.event.id == data.score?.id || data.score == null }?.let { note ->
        val sport = SportsCatalog.league(note.event.leagueId)?.sport
        val title = if (sport == Sport.FOOTBALL || sport == Sport.HOCKEY || sport == Sport.HANDBALL) Res.string.livetv_goal_title else Res.string.livetv_score_title
        listOfNotNull(stringResource(title, note.team.name), scoreLine(note.event), note.event.status,
            note.place?.let { stringResource(Res.string.livetv_goal_table_place, note.team.name, it) })
    }
    val quality = runtime.playbackSnapshot.videoHeight.takeIf { it > 0 }?.let { "${it}p" }
    val state = ModernLiveTvState(enabled, panel, revision, ModernPrefs.fullBar, Mui.accent.css(), Mui.Card.css(), Mui.Bg.css(),
        current?.let { wireRow(it, quality = quality) }, labels, actions, quickList.map { wireRow(it) },
        identity.second.map { (token, group) -> ModernLiveTvTab(sectionById[group]?.group?.title.orEmpty(), token) },
        pageRows.map { c -> wireRow(c, if (panel == "backups") backupRows.firstOrNull { it.first.key == c.key }?.second else null, user.channelQuality[c.key]) },
        currentPage, LIVE_TV_PAGE_SIZE,
        identity.second.entries.firstOrNull { it.value == selected?.group?.id }?.key ?: 0,
        data.score?.takeIf { current != null }?.let(::scoreLine), goal, settings.overlayKeepOpen,
        baseCategoryPage, categories.size > (baseCategoryPage + 1) * LIVE_TV_PAGE_SIZE,
        identity.third.map { (token, group) -> ModernLiveTvTab(sectionById[group]?.group?.title.orEmpty(), token) },
        identity.third.entries.firstOrNull { it.value == activeQuick }?.key ?: 0, rows.size,
        program?.takeUnless { caughtUp }?.let {
            stringResource(Res.string.home_hero_min_left, ((it.stopMs - data.now) / 60_000L).coerceAtLeast(0).toInt())
        },
        sleepTimer.isOn,
        groupTokens.map { (token, group) -> ModernLiveTvGroup(token, group.name,
            key != null && (key in group.channelKeys || ChannelPlacement.keyFor(key, group.id) in group.channelKeys)) },
        optionGroups.size > (optionPage + 1) * LIVE_TV_PAGE_SIZE, optionPage,
        if (caughtUp) runtime.activeStreamTitle else null,
        keysSession, numberMatch,
    )
    SideEffect {
        controller.updateModernLiveTv(state) onCommand@{ (verb, arg, text) ->
            if (LiveTvPreferences.activeProfileGeneration != owner || runtime.activeVideoId != key || runtime.activeSourceUrl != source || runtime.playerControlsLocked) return@onCommand
            fun admits(c: LiveChannel) = safeModernLiveTvChannel(c, LiveTvPreferences.currentUserState(),
                LiveTvPreferences.currentSettings(), ParentalControls.unlocked.value) != null
            fun mayEdit(c: LiveChannel): Boolean = mayEditModernLiveTvChannel(c, owner, LiveTvPreferences.activeProfileGeneration,
                LiveTvViewState.list.value.sections.any { section -> section.channels.any { it.key == c.key } },
                LiveTvPreferences.currentUserState(), LiveTvPreferences.currentSettings(), ParentalControls.unlocked.value)
            if (panel == "options" && verb in setOf(ModernLiveTvVerb.Favorite, ModernLiveTvVerb.Record,
                    ModernLiveTvVerb.StartOver, ModernLiveTvVerb.Hide) && current?.let(::mayEdit) != true) return@onCommand
            fun tune(c: LiveChannel) {
                if (!admits(c)) return
                if (panel == "channels" || panel == "guide") selected?.group?.id?.takeIf { it != ChannelGroup.RECENT }
                    ?.let { LiveTvPlayback.browsedGroupId = it }
                if (!settings.overlayKeepOpen) panel = ""
                runtime.switchLiveChannel(c, listings[c.key]?.now?.title ?: data.backupGameTitle.takeIf { c.sourceId == SportsAddonSource.SOURCE_ID }, fromReplay = caughtUp)
            }
            fun record(minutes: Int? = null) {
                val c = current?.takeIf(::admits) ?: return
                val recording = LiveTvRecorder.recordings.value.firstOrNull { it.channelKey == key && it.isRecording }
                val now = LiveTvClock.nowMs()
                val stop = minutes?.takeIf { it > 0 }?.let { now + it * 60_000L }
                    ?: program?.stopMs?.takeIf { it > now } ?: (now + 60L * 60_000)
                if (recording != null) {
                    if (minutes == null) LiveTvRecorder.stop(recording.id) else LiveTvRecorder.extend(recording.id, stop)
                } else if (canRecord) runtime.scope.launch {
                    if (LiveTvPreferences.activeProfileGeneration != owner || runtime.activeSourceUrl != source || !admits(c)) return@launch
                    try {
                        LiveTvRecorder.start(c.copy(headers = runtime.activeSourceHeaders), source, program?.title ?: c.name,
                            program?.episode, program?.descriptionText, program?.startMs ?: 0L, program?.stopMs ?: 0L, stop)
                    } catch (e: CancellationException) { throw e }
                    catch (_: Exception) { runtime.modernLiveTvNotice(getString(Res.string.livetv_rec_failed_short)) }
                }
            }
            when (verb) {
                ModernLiveTvVerb.PreviousChannel, ModernLiveTvVerb.PreviewChannelNumber, ModernLiveTvVerb.TuneChannelNumber -> {
                    if (keysSession == null || !runtime.isContinuousLivePlayback || panel.isNotEmpty()) return@onCommand
                    val currentList = LiveTvViewState.list.value
                    val freshUser = LiveTvPreferences.currentUserState()
                    val group = currentList.sections.firstOrNull {
                        it.group.id == keysGroupId && !it.group.locked && !ParentalControls.isLocked(
                            it.group.id, it.group.title, LiveTvPreferences.currentSettings(), freshUser.lockedGroups,
                        )
                    }
                    if (verb == ModernLiveTvVerb.PreviousChannel) {
                        previousChannel(freshUser, group, LiveTvRepository.displayChannels.value)?.let(::tune)
                    } else {
                        val target = matchLiveChannelNumber(arg, group?.channels.orEmpty(), currentList.visible, ::admits)
                        if (verb == ModernLiveTvVerb.PreviewChannelNumber) {
                            numberMatch = target?.let { ModernLiveTvNumberMatch(arg, it.name) }
                        } else if (target != null) {
                            tune(target)
                        } else {
                            runtime.scope.launch {
                                val message = getString(Res.string.livetv_player_no_channel_number, arg)
                                if (LiveTvPreferences.activeProfileGeneration == owner && runtime.activeSourceUrl == source) {
                                    runtime.modernLiveTvNotice(message)
                                }
                            }
                        }
                    }
                }
                ModernLiveTvVerb.OpenChannels, ModernLiveTvVerb.Guide -> if ("channels" in actions) {
                    category = openingShortcut(settings, sectionById.keys) ?: selected?.group?.id
                    categoryPage = (categories.indexOfFirst { it.group.id == category }.coerceAtLeast(0)) / LIVE_TV_PAGE_SIZE
                    page = 0; panel = if (verb == ModernLiveTvVerb.Guide) "guide" else "channels"
                }
                ModernLiveTvVerb.OpenBackups -> if ("backups" in actions) { page = 0; panel = "backups" }
                ModernLiveTvVerb.Recent -> if (recent.isNotEmpty()) { page = 0; panel = "recent" }
                ModernLiveTvVerb.Close -> panel = ""
                ModernLiveTvVerb.More -> panel = "more"
                ModernLiveTvVerb.Category -> if (panel == "channels" || panel == "guide") identity.second[arg]?.let { category = it; page = 0 }
                ModernLiveTvVerb.Page -> if (arg <= (rows.size - LIVE_TV_PAGE_SIZE).coerceAtLeast(0)) page = arg
                ModernLiveTvVerb.CategoryPage -> if (arg <= (categories.size - 1) / LIVE_TV_PAGE_SIZE) categoryPage = arg
                ModernLiveTvVerb.Quick -> identity.third[arg]?.let { group ->
                    quickCategory = group
                    if (settings.panelRowOpens == "last" && settings.panelRowLists.isNotBlank()) LiveTvPreferences.updateSettings { it.copy(panelRowLast = group) }
                }
                ModernLiveTvVerb.Tune -> identity.first[arg]?.let(::tune)
                ModernLiveTvVerb.Favorite -> current?.takeIf(::admits)?.let { LiveTvPreferences.toggleFavorite(it.key) }
                ModernLiveTvVerb.Record -> record()
                ModernLiveTvVerb.RecordUntil -> if (arg in setOf(0, 15, 30, 60, 120)) record(arg)
                ModernLiveTvVerb.Remind -> if (upcoming != null && current != null && admits(current) && upcoming.startMs > LiveTvClock.nowMs()) {
                    LiveTvReminders.toggle(Reminder(current.key, current.name, upcoming.title, upcoming.startMs))
                }
                ModernLiveTvVerb.Options -> if (current?.let(::mayEdit) == true) { panel = "options"; optionGroupPage = 0 }
                ModernLiveTvVerb.OptionGroupPage -> if (panel == "options" && current?.let(::mayEdit) == true && arg <= (optionGroups.size - 1) / LIVE_TV_PAGE_SIZE) optionGroupPage = arg
                ModernLiveTvVerb.OptionGroup -> if (panel == "options" && current != null && mayEdit(current)) {
                    val id = groupTokens[arg]?.id ?: return@onCommand
                    val freshUser = LiveTvPreferences.currentUserState()
                    val group = LiveTvViewState.list.value.customGroups.firstOrNull { it.id == id } ?: return@onCommand
                    if (ParentalControls.isLocked(id, group.name, LiveTvPreferences.currentSettings(), freshUser.lockedGroups)) return@onCommand
                    if (current.key in group.channelKeys || ChannelPlacement.keyFor(current.key, id) in group.channelKeys) {
                        LiveTvPreferences.removeFromCustomGroup(id, current.key)
                    } else LiveTvPreferences.addToCustomGroup(id, current.key)
                }
                ModernLiveTvVerb.Rename, ModernLiveTvVerb.Number, ModernLiveTvVerb.NewGroup -> {
                    if (panel != "options" || arg != revision || text == null || current == null || !mayEdit(current)) return@onCommand
                    when (verb) {
                        ModernLiveTvVerb.Rename -> LiveTvPreferences.setChannelName(current.key, text.takeIf { it.isNotBlank() && it != current.name })
                        ModernLiveTvVerb.Number -> {
                            val base = ChannelPlacement.baseKeyOf(current.key)
                            val original = LiveTvRepository.channels.value.firstOrNull { it.key == base }?.number
                            LiveTvPreferences.setChannelNumber(current.key, text.toIntOrNull()?.takeIf { it != original })
                        }
                        ModernLiveTvVerb.NewGroup -> {
                            if (ParentalControls.isLocked("", text, LiveTvPreferences.currentSettings(), LiveTvPreferences.currentUserState().lockedGroups)) return@onCommand
                            LiveTvPreferences.addToCustomGroup(LiveTvPreferences.createCustomGroup(text), current.key)
                        }
                        else -> Unit
                    }
                }
                ModernLiveTvVerb.Reload -> if (current?.let(::admits) == true) runtime.reopenLiveSource()
                ModernLiveTvVerb.Hide -> current?.takeIf(::admits)?.let {
                    LiveTvPreferences.setChannelHidden(it.key, it.key !in LiveTvPreferences.currentUserState().hiddenChannels)
                }
                ModernLiveTvVerb.Sleep -> if (arg in setOf(0, 15, 30, 60, 120)) {
                    sleepTimer.set(arg * 60_000L)
                }
                ModernLiveTvVerb.Sync -> if (controller.supportsAudioDelay && arg in 0..2) {
                    runtime.setAudioDelay(if (arg == 2) 0 else runtime.audioDelayMs + if (arg == 0) -50 else 50)
                }
                ModernLiveTvVerb.StartOver -> if (canStart && current != null && program != null && admits(current)) runtime.modernStartOver(current, program)
                ModernLiveTvVerb.GoLive -> current?.takeIf(::admits)?.let { if (caughtUp) tune(it) else goLive?.invoke() }
                ModernLiveTvVerb.Multiview -> if (current?.let(::admits) == true) multiview?.invoke()
                ModernLiveTvVerb.Style -> if (panel == "more") ModernPrefs.fullBar = if (ModernPrefs.fullBar == "panel") "fade" else "panel"
            }
        }
    }
}

internal fun modernLiveProgress(program: EpgProgram?, now: Long): Float =
    if (program == null || program.stopMs <= program.startMs) 0f else
        ((now - program.startMs).toDouble() / (program.stopMs - program.startMs)).coerceIn(0.0, 1.0).toFloat()

private fun scoreLine(event: SportsEvent): String {
    val sport = SportsCatalog.league(event.leagueId)?.sport
    return (sport?.let { event.ordered(it) } ?: event.sides).joinToString("  –  ") { "${it.team.abbr.ifBlank { it.team.name }} ${it.score.orEmpty()}".trim() }
}

private fun PlayerScreenRuntime.modernLiveTvNotice(message: String) {
    playerNotificationMessage = message
    playerNotificationToken++
}

private fun PlayerScreenRuntime.modernStartOver(channel: LiveChannel, program: EpgProgram) {
    val playbackKey = activePlaybackKey
    val generation = livePlaybackGeneration
    cancelLiveEndReconnect(resetAttempts = true)
    credentialRefreshJob?.cancel()
    credentialRefreshJob = scope.launch {
        val launch = try {
            LiveTvPlayback.prepareCatchup(channel, program, profileId)?.let { id ->
                PlayerLaunchStore.get(id).also { PlayerLaunchStore.remove(id) }
            }
        } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
        if (playbackKey != activePlaybackKey || generation != livePlaybackGeneration) return@launch
        if (launch == null) { modernLiveTvNotice(getString(Res.string.livetv_catchup_unavailable)); return@launch }
        flushWatchProgress()
        errorMessage = null
        activeSourceUrl = launch.sourceUrl
        activeSourceAudioUrl = null
        activeSourceHeaders = sanitizePlaybackHeaders(launch.sourceHeaders)
        activeStalkerMediaPolicy = launch.stalkerMediaPolicy
        activeSourceResponseHeaders = sanitizePlaybackResponseHeaders(null)
        activeStreamType = launch.streamType
        activeSourceIdentityKey = "url:${launch.sourceUrl}"
        activeSourceFilename = null
        activeStreamFilename = sourceFilenameFromUrl(launch.sourceUrl)
        activeInitialPositionMs = launch.initialPositionMs
        activeInitialProgressFraction = null
        shouldPlay = true
    }
}
