// Ported from Nuvio + IPTV for Android TV: livetv/mui/MuiGuideDisplay.kt (GPL-3.0-only).
package com.nuvio.app.features.livetv.mui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nuvio.app.features.livetv.data.LiveTvPreferences
import com.nuvio.app.features.livetv.data.LiveTvRepository
import com.nuvio.app.features.livetv.ui.LiveTvViewState
import com.nuvio.app.features.livetv.model.GuideCoverageFilter
import com.nuvio.app.features.livetv.model.LiveTvSettings
import com.nuvio.app.features.livetv.model.OpenGroup
import com.nuvio.app.features.livetv.modern.ModernPrefs
import com.nuvio.app.features.livetv.ui.DesktopGuidePreviewSetting
import com.nuvio.app.features.livetv.ui.GuideBackdrops
import com.nuvio.app.features.livetv.ui.GuideFilterSelection
import com.nuvio.app.features.livetv.ui.LiveTvGuideFilters
import com.nuvio.app.features.livetv.ui.rememberGuideChannelLanguages
import com.nuvio.app.features.player.languageLabelResForCode
import kotlinx.coroutines.delay
import nuvio.composeapp.generated.resources.*
import org.jetbrains.compose.resources.stringResource

private val TileShape = RoundedCornerShape(12.dp)

/** Any tile of the panel: its name, an optional note under it, and what it is set to on the right. */
@Composable
private fun Tile(label: String, note: String?, modifier: Modifier, requester: FocusRequester?, onClick: () -> Unit, trailing: @Composable () -> Unit) {
    MuiFocusBox(modifier, shape = TileShape, scale = 1f, requester = requester, fill = Mui.Focus, onClick = onClick) { focused ->
        Row(
            Modifier.fillMaxWidth().height(58.dp).clip(TileShape)
                .then(if (focused) Modifier else Modifier.background(Mui.Raised.copy(alpha = 0.7f))).padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                MuiText(label, size = 14, marquee = focused)
                if (note != null) MuiText(note, size = 12, color = Mui.Dim, marquee = focused)
            }
            Spacer(Modifier.width(8.dp))
            trailing()
        }
    }
}

/** One switch, in the accent colour when on. */
@Composable
private fun SwitchTile(label: String, note: String?, on: Boolean, modifier: Modifier, requester: FocusRequester? = null, onClick: () -> Unit) {
    Tile(label, note, modifier, requester, onClick) {
        Box(Modifier.width(40.dp).height(22.dp).clip(RoundedCornerShape(50)).background(if (on) Mui.accent else Mui.Track)) {
            Box(Modifier.padding(3.dp).size(16.dp).clip(CircleShape).background(if (on) Mui.onAccent else Mui.Text)
                .align(if (on) Alignment.CenterEnd else Alignment.CenterStart))
        }
    }
}

/** A tile that shows its current choice ("Guide ›"); a click steps to the next choice or opens what it names. */
@Composable
private fun ValueTile(label: String, value: String, modifier: Modifier, requester: FocusRequester? = null, note: String? = null, onClick: () -> Unit) {
    Tile(label, note, modifier, requester, onClick) {
        // A long value gives way to the name before it.
        MuiText("$value ›".trim(), Modifier.widthIn(max = 160.dp), size = if (value.length > 20) 12 else 13, color = Mui.Text.copy(alpha = 0.85f))
    }
}

// Guide filter dropdown contributed by ghbarker (2026) for Nuvio + IPTV.
// https://github.com/homelessbrian/NuvioPlusIPTV/pull/379
@Composable
private fun <T> FilterDropdown(label: String, selected: T, choices: List<T>, nameOf: @Composable (T) -> String, modifier: Modifier, onSelect: (T) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    var restoreFocus by remember { mutableStateOf(false) }
    var anchorWidth by remember { mutableIntStateOf(0) }
    val anchor = remember { FocusRequester() }
    val selectedItem = remember { FocusRequester() }
    fun close() { restoreFocus = true; expanded = false }
    LaunchedEffect(expanded) {
        if (!expanded && restoreFocus) {
            delay(100)
            runCatching { anchor.requestFocus() }
            restoreFocus = false
        }
    }
    Box(modifier.onSizeChanged { anchorWidth = it.width }) {
        ValueTile(label, nameOf(selected), Modifier.fillMaxWidth(), requester = anchor) { expanded = true }
        val guideDensity = LocalDensity.current
        DropdownMenu(
            expanded = expanded, onDismissRequest = ::close,
            // Popup content can have a different density from the scaled page: the anchor's width is kept in pixels.
            modifier = Modifier.layout { measurable, constraints ->
                val width = anchorWidth.coerceIn(constraints.minWidth, constraints.maxWidth)
                val child = measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
                layout(width, child.height) { child.placeRelative(0, 0) }
            }.heightIn(max = 300.dp),
            containerColor = Mui.Card, shape = RoundedCornerShape(14.dp),
        ) {
            LaunchedEffect(Unit) { muiTakeFocus(selectedItem, firstDelayMs = 0) }
            CompositionLocalProvider(LocalDensity provides guideDensity) {
                Column(Modifier.muiInput()) {
                    choices.forEach { choice ->
                        val checked = choice == selected
                        MuiFocusBox(
                            Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 3.dp).height(42.dp), shape = RoundedCornerShape(8.dp),
                            scale = 1f, requester = selectedItem.takeIf { checked }, fill = Mui.Focus, onClick = { onSelect(choice); close() },
                        ) {
                            Row(Modifier.fillMaxSize().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                                MuiText(nameOf(choice), Modifier.weight(1f), size = 15)
                                if (checked) MuiText("✓", size = 15, color = Mui.accent)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Heading(text: String, note: String? = null) {
    Row(Modifier.padding(start = 2.dp, top = 12.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        MuiText(text.uppercase(), size = 12, color = Mui.Dim)
        if (note != null) MuiText(" · $note", size = 12, color = Mui.Dim.copy(alpha = 0.8f))
    }
}

/** Tiles in two equal columns, in reading order. */
@Composable
private fun Tiles(vararg tiles: (@Composable (Modifier) -> Unit)?) {
    tiles.filterNotNull().chunked(2).forEach { pair ->
        Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            pair.forEach { it(Modifier.weight(1f)) }
            if (pair.size == 1) Spacer(Modifier.weight(1f))
        }
    }
}

/** A switch for one saved Live TV setting. */
@Composable
private fun Toggle(label: String, on: Boolean, modifier: Modifier, note: String? = null, requester: FocusRequester? = null, change: (LiveTvSettings) -> LiveTvSettings) =
    SwitchTile(label, note, on, modifier, requester) { LiveTvPreferences.updateSettings(change) }

/** Which page of the Live TV display panel is shown. */
internal enum class MuiDisplayTab { GROUPS, GUIDE, LOOK }

private enum class SubPage { BUILT_IN, PARTS }

/** The parts of the guide's info panel (the saved keys of [LiveTvSettings.guideInfoHidden]). [Poster] is its own tile. */
private const val Poster = "poster"
private val InfoParts = listOf("channel", "tags", "title", "time", "left", "category", "progress", "description")
private val OpenTabs = listOf("channels", "guide", "last")
private val InterfaceSizes = listOf("compact", "default", "large", "xlarge")

private fun <T> next(all: List<T>, current: T): T = all[(all.indexOf(current) + 1) % all.size]

internal fun muiHiddenParts(saved: String): Set<String> = saved.split(',').filter { it.isNotBlank() }.toSet()

/**
 * "Live TV display", opened from Tools on both tabs. Three pages: Groups & channels, Guide, Look & filters. Every tile
 * writes the Live TV setting that Settings > Live TV uses, and the change shows behind the panel straight away.
 */
@Composable
internal fun MuiGuideDisplayPanel(onClose: () -> Unit, startTab: MuiDisplayTab = MuiDisplayTab.GUIDE, onSettings: (() -> Unit)? = null) {
    val settings by LiveTvPreferences.settings.collectAsStateWithLifecycle()
    var tab by remember { mutableStateOf(startTab) }
    // A page inside a page: Back goes up to the page first.
    var sub by remember { mutableStateOf<SubPage?>(null) }
    val first = remember { FocusRequester() }
    val tabs = remember { MuiDisplayTab.entries.associateWith { FocusRequester() } }
    val hidden = remember(settings.guideInfoHidden) { muiHiddenParts(settings.guideInfoHidden) }
    fun flip(part: String) = LiveTvPreferences.updateSettings {
        val now = muiHiddenParts(it.guideInfoHidden)
        it.copy(guideInfoHidden = (if (part in now) now - part else now + part).joinToString(","))
    }
    fun openSub(page: SubPage?) { sub = page }
    // The page's own tiles go with it, so the highlight moves along (Back needs it somewhere in the panel).
    var opened by remember { mutableStateOf(false) }
    LaunchedEffect(sub) {
        if (sub != null) { opened = true; muiTakeFocus(first) } else if (opened) tabs[tab]?.let { muiTakeFocus(it) }
    }
    MuiSidePanel(
        stringResource(Res.string.mui_disp_title), stringResource(Res.string.mui_disp_subtitle), onClose, width = 620.dp,
        onBack = { if (sub != null) { sub = null } else onClose() }, first = tabs[startTab],
    ) {
        item {
            Column(Modifier.fillMaxWidth()) {
                when (sub) {
                    SubPage.BUILT_IN -> BuiltInGroups(settings, first)
                    SubPage.PARTS -> InfoPanelParts(hidden, first, ::flip)
                    null -> {
                        Row(Modifier.padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(
                                MuiDisplayTab.GROUPS to stringResource(Res.string.mui_disp_tab_groups),
                                MuiDisplayTab.GUIDE to stringResource(Res.string.mui_guide),
                                MuiDisplayTab.LOOK to stringResource(Res.string.mui_disp_tab_look),
                            ).forEach { (page, label) ->
                                MuiPill(label, selected = tab == page, modifier = Modifier.testTag("modern-display-tab:${page.name}"), requester = tabs[page],
                                    height = 36.dp, off = Mui.Raised, onClick = { tab = page })
                            }
                        }
                        when (tab) {
                            MuiDisplayTab.GROUPS -> { OpeningTiles(settings); GroupsPage(settings) { openSub(SubPage.BUILT_IN) } }
                            MuiDisplayTab.GUIDE -> { OpeningTiles(settings); GuidePage(settings, hidden, ::flip) { openSub(SubPage.PARTS) } }
                            MuiDisplayTab.LOOK -> LookPage(settings, onSettings?.let { open -> { onClose(); open() } })
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BuiltInGroups(settings: LiveTvSettings, first: FocusRequester) {
    Heading(stringResource(Res.string.mui_disp_builtin))
    Tiles(
        { m -> Toggle(stringResource(Res.string.iptv_settings_favorites), settings.showFavoritesGroup, m, requester = first) { it.copy(showFavoritesGroup = !it.showFavoritesGroup) } },
        { m -> Toggle(stringResource(Res.string.mui_recents), settings.showRecentGroup, m) { it.copy(showRecentGroup = !it.showRecentGroup) } },
        { m -> Toggle(stringResource(Res.string.mui_disp_all_channels), settings.showAllChannelsGroup, m) { it.copy(showAllChannelsGroup = !it.showAllChannelsGroup) } },
    )
}

@Composable
private fun InfoPanelParts(hidden: Set<String>, first: FocusRequester, flip: (String) -> Unit) {
    Heading(stringResource(Res.string.mui_disp_parts))
    val names = mapOf(
        "channel" to stringResource(Res.string.mui_disp_part_channel), "tags" to stringResource(Res.string.mui_disp_part_tags),
        "title" to stringResource(Res.string.mui_disp_part_title), "time" to stringResource(Res.string.mui_disp_part_time),
        "left" to stringResource(Res.string.mui_disp_part_left), "category" to stringResource(Res.string.mui_disp_part_category),
        "progress" to stringResource(Res.string.mui_disp_part_progress), "description" to stringResource(Res.string.mui_disp_part_description),
    )
    val tagsNote = stringResource(Res.string.mui_disp_part_tags_note)
    Tiles(*InfoParts.mapIndexed<String, @Composable (Modifier) -> Unit> { i, part ->
        { m -> SwitchTile(names.getValue(part), tagsNote.takeIf { part == "tags" }, part !in hidden, m, first.takeIf { i == 0 }) { flip(part) } }
    }.toTypedArray())
}

/** The first row of Groups & channels and Guide. */
@Composable
private fun OpeningTiles(settings: LiveTvSettings) {
    val openTab = settings.openLiveTvTab.takeIf { it in OpenTabs } ?: "channels"
    Tiles(
        { m -> ValueTile(stringResource(Res.string.mui_set_open_tab), stringResource(when (openTab) {
            "guide" -> Res.string.mui_guide
            "last" -> Res.string.mui_set_open_tab_last
            else -> Res.string.mui_channels
        }), m.testTag("modern-display-open-tab")) { LiveTvPreferences.updateSettings { it.copy(openLiveTvTab = next(OpenTabs, openTab)) } } },
        { m -> ValueTile(stringResource(Res.string.mui_disp_open_group), stringResource(when (settings.openGroup) {
            OpenGroup.LAST -> Res.string.iptv_settings_open_group_last
            OpenGroup.FAVORITES -> Res.string.iptv_settings_favorites
            OpenGroup.DEFAULT -> Res.string.iptv_settings_open_group_default
        }), m.testTag("modern-display-open-group")) {
            LiveTvPreferences.updateSettings {
                val group = next(OpenGroup.entries, it.openGroup)
                it.copy(openGroup = group, rememberLastGroup = group == OpenGroup.LAST)
            }
        } },
    )
}

@Composable
private fun GroupsPage(settings: LiveTvSettings, openBuiltIn: () -> Unit) {
    val bothTabs = stringResource(Res.string.mui_disp_both_tabs)
    val builtIns = listOfNotNull(
        stringResource(Res.string.iptv_settings_favorites).takeIf { settings.showFavoritesGroup },
        stringResource(Res.string.mui_recents).takeIf { settings.showRecentGroup },
        stringResource(Res.string.mui_disp_all_short).takeIf { settings.showAllChannelsGroup },
    ).joinToString(", ").ifEmpty { stringResource(Res.string.mui_disp_off) }
    Heading(stringResource(Res.string.mui_disp_group_list), bothTabs)
    Tiles(
        { m -> Toggle(stringResource(Res.string.mui_set_group_icons), settings.groupIcons, m, stringResource(Res.string.mui_disp_group_icons_note)) { it.copy(groupIcons = !it.groupIcons) } },
        { m -> Toggle(stringResource(Res.string.mui_disp_counts), settings.showGroupCounts, m, stringResource(Res.string.mui_disp_counts_note)) { it.copy(showGroupCounts = !it.showGroupCounts) } },
        { m -> Toggle(stringResource(Res.string.mui_disp_by_playlist), settings.groupPlaylistHeadings, m, stringResource(Res.string.mui_disp_by_playlist_note)) { it.copy(groupPlaylistHeadings = !it.groupPlaylistHeadings) } },
        { m -> ValueTile(stringResource(Res.string.mui_disp_builtin), builtIns, m.testTag("modern-display-builtin"), onClick = openBuiltIn) },
        // Desktop only.
        { m -> SwitchTile(stringResource(Res.string.iptv_settings_modern_flags), null, ModernPrefs.flags, m.testTag("modern-display-flags")) { ModernPrefs.flags = !ModernPrefs.flags } },
    )
    Heading(stringResource(Res.string.mui_disp_channel_rows), bothTabs)
    Tiles(
        { m -> Toggle(stringResource(Res.string.mui_disp_numbers), settings.showChannelNumbers, m) { it.copy(showChannelNumbers = !it.showChannelNumbers) } },
        { m -> Toggle(stringResource(Res.string.mui_disp_sequential), settings.sequentialNumbers, m, stringResource(Res.string.mui_disp_sequential_note)) { it.copy(sequentialNumbers = !it.sequentialNumbers) } },
        { m -> Toggle(stringResource(Res.string.mui_disp_logos), settings.showChannelLogos, m) { it.copy(showChannelLogos = !it.showChannelLogos) } },
        { m -> Toggle(stringResource(Res.string.mui_disp_names), settings.showChannelNames, m, stringResource(Res.string.mui_disp_names_note)) { it.copy(showChannelNames = !it.showChannelNames) } },
        { m -> Toggle(stringResource(Res.string.mui_disp_two_line), settings.twoLineChannelNames, m, stringResource(Res.string.mui_disp_two_line_note)) { it.copy(twoLineChannelNames = !it.twoLineChannelNames) } },
        { m -> Toggle(stringResource(Res.string.mui_disp_quality), settings.showQualityBadges, m, stringResource(Res.string.mui_disp_quality_note)) { it.copy(showQualityBadges = !it.showQualityBadges) } },
    )
}

@Composable
private fun GuidePage(settings: LiveTvSettings, hidden: Set<String>, flip: (String) -> Unit, openParts: () -> Unit) {
    val shown = InfoParts.count { it !in hidden }
    Heading(stringResource(Res.string.mui_disp_info_panel))
    Tiles(
        { m -> Toggle(stringResource(Res.string.mui_disp_show_info), settings.showProgramDetails, m, stringResource(Res.string.mui_disp_show_info_note)) { it.copy(showProgramDetails = !it.showProgramDetails) } },
        { m -> SwitchTile(stringResource(Res.string.mui_disp_artwork), stringResource(Res.string.mui_disp_artwork_note), Poster !in hidden, m) { flip(Poster) } },
        { m -> Toggle(stringResource(Res.string.mui_disp_24h), settings.use24HourClock, m) { it.copy(use24HourClock = !it.use24HourClock) } },
        { m -> Toggle(stringResource(Res.string.mui_disp_poster), settings.showPosters, m, stringResource(Res.string.mui_disp_poster_note)) { it.copy(showPosters = !it.showPosters) } },
        { m -> Toggle(stringResource(Res.string.mui_disp_smaller_top), settings.smallHeader, m, stringResource(Res.string.mui_disp_smaller_top_note)) { it.copy(smallHeader = !it.smallHeader) } },
        { m -> ValueTile(stringResource(Res.string.mui_disp_parts), if (shown == InfoParts.size) stringResource(Res.string.mui_disp_all_8) else "$shown / ${InfoParts.size}",
            m.testTag("modern-display-parts"), onClick = openParts) },
    )
    Heading(stringResource(Res.string.mui_disp_layout))
    // The preview is this computer's own setting: it plays a second stream, so it stays off until it is turned on here.
    val preview = DesktopGuidePreviewSetting.enabled.collectAsState().value
    val previewTile: @Composable (Modifier) -> Unit = { m ->
        SwitchTile(stringResource(Res.string.mui_disp_preview), stringResource(Res.string.mui_disp_preview_note), preview, m.testTag("modern-display-preview")) {
            DesktopGuidePreviewSetting.set(!preview)
        }
    }
    Tiles(
        previewTile.takeIf { DesktopGuidePreviewSetting.supported },
        { m -> Toggle(stringResource(Res.string.mui_disp_detailed), settings.detailedGuideRows, m, stringResource(Res.string.mui_disp_detailed_note)) { it.copy(detailedGuideRows = !it.detailedGuideRows) } },
        { m -> Toggle(stringResource(Res.string.mui_disp_episodes), settings.showEpisodeNumbers, m, "S2 E5") { it.copy(showEpisodeNumbers = !it.showEpisodeNumbers) } },
        { m -> Toggle(stringResource(Res.string.mui_disp_playlist_name), settings.showPlaylistInInfo, m) { it.copy(showPlaylistInInfo = !it.showPlaylistInInfo) } },
        // Desktop only.
        { m -> Toggle(stringResource(Res.string.livetv_tv_guide_display_times), settings.showProgramTimes, m) { it.copy(showProgramTimes = !it.showProgramTimes) } },
        { m -> Toggle(stringResource(Res.string.livetv_tv_guide_display_now_line), settings.showNowLine, m) { it.copy(showNowLine = !it.showNowLine) } },
    )
    if (DesktopGuidePreviewSetting.supported) MuiText("${stringResource(Res.string.mui_disp_preview)}: ${stringResource(Res.string.livetv_tv_guide_preview_warning)}",
        Modifier.padding(horizontal = 2.dp), size = 12, color = Mui.Dim, maxLines = 2)
}

@Composable
private fun LookPage(settings: LiveTvSettings, onSettings: (() -> Unit)?) {
    val bothTabs = stringResource(Res.string.mui_disp_both_tabs)
    val backdrop = GuideBackdrops.normalize(settings.guideBackdrop)
    Heading(stringResource(Res.string.mui_disp_look), bothTabs)
    Tiles(
        { m -> ValueTile(stringResource(Res.string.mui_disp_background), stringResource(when (backdrop) {
            "onyx" -> Res.string.iptv_settings_backdrop_onyx
            "original" -> Res.string.iptv_settings_backdrop_original
            "arctic" -> Res.string.iptv_settings_backdrop_arctic
            "emerald" -> Res.string.iptv_settings_backdrop_emerald
            "rose" -> Res.string.iptv_settings_backdrop_rose
            "copper" -> Res.string.iptv_settings_backdrop_copper
            "graphite" -> Res.string.iptv_settings_backdrop_graphite
            else -> Res.string.iptv_settings_backdrop_match_theme
        }), m) { LiveTvPreferences.updateSettings { it.copy(guideBackdrop = next(GuideBackdrops.all, backdrop)) } } },
        // Desktop only.
        { m -> ValueTile(stringResource(Res.string.iptv_settings_modern_size), stringResource(when (ModernPrefs.size) {
            "compact" -> Res.string.iptv_settings_modern_size_compact
            "large" -> Res.string.iptv_settings_modern_size_large
            "xlarge" -> Res.string.iptv_settings_modern_size_xlarge
            else -> Res.string.iptv_settings_modern_size_default
        }), m.testTag("modern-display-size")) { ModernPrefs.size = next(InterfaceSizes, ModernPrefs.size) } },
    )
    val filters by LiveTvGuideFilters.selection.collectAsStateWithLifecycle()
    val channels by LiveTvRepository.channels.collectAsStateWithLifecycle()
    val list by LiveTvViewState.list.collectAsStateWithLifecycle()
    val languages = rememberGuideChannelLanguages(channels, list)
    val codes = remember(languages, filters.language) { languages.orEmpty().values.flatten().toSet() + setOfNotNull(filters.language) }
    val named = codes.map { code -> code to (languageLabelResForCode(code)?.let { stringResource(it) } ?: code) }
    val names = named.toMap()
    val choices = listOf<String?>(null) + named.sortedBy { it.second.lowercase() }.map { it.first }
    Heading(stringResource(Res.string.livetv_guide_filters), bothTabs)
    Tiles(
        { m -> FilterDropdown(stringResource(Res.string.mui_disp_language), filters.language, choices,
            { it?.let(names::getValue) ?: stringResource(Res.string.mui_disp_all_short) }, m.testTag("modern-display-language")) {
            LiveTvGuideFilters.apply(filters.copy(language = it))
        } },
        { m -> FilterDropdown(stringResource(Res.string.livetv_guide_filter_listings), filters.coverage, GuideCoverageFilter.entries, {
            stringResource(when (it) {
                GuideCoverageFilter.ALL -> Res.string.mui_disp_all_short
                GuideCoverageFilter.HAS_LISTINGS -> Res.string.livetv_guide_filter_has_listings
                GuideCoverageFilter.NO_LISTINGS -> Res.string.livetv_guide_filter_no_listings
                GuideCoverageFilter.PLACEHOLDER_ONLY -> Res.string.livetv_guide_filter_placeholder
            })
        }, m.testTag("modern-display-listings")) { LiveTvGuideFilters.apply(filters.copy(coverage = it)) } },
        { m -> SwitchTile(stringResource(Res.string.mui_disp_include_unknown), stringResource(Res.string.mui_disp_unknown_note), filters.includeUnknown, m) {
            LiveTvGuideFilters.apply(filters.copy(includeUnknown = !filters.includeUnknown))
        } },
        { m -> ValueTile(stringResource(Res.string.livetv_guide_filter_clear), if (filters == GuideFilterSelection()) "" else stringResource(Res.string.mui_disp_on), m) {
            LiveTvGuideFilters.apply(GuideFilterSelection())
        } },
    )
    if (onSettings != null) {
        Spacer(Modifier.height(6.dp))
        ValueTile(stringResource(Res.string.iptv_settings_guide_display_all_live_tv_settings), "", Modifier.fillMaxWidth(), onClick = onSettings)
    }
}
