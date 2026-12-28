package com.nuvio.app.features.livetv.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Text
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import com.nuvio.app.UiThreadRule
import com.nuvio.app.oneThreadScene
import com.nuvio.app.pointerInput
import com.nuvio.app.keyInput
import com.nuvio.app.draw
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.nuvio.app.core.ui.AppTheme
import com.nuvio.app.core.ui.LocalScreenActive
import com.nuvio.app.core.ui.NuvioScreen
import com.nuvio.app.core.ui.NuvioScreenHeader
import com.nuvio.app.core.ui.NuvioTheme
import com.nuvio.app.core.ui.nuvio
import com.nuvio.app.features.livetv.mui.*
import com.nuvio.app.features.livetv.data.M3uParser
import com.nuvio.app.features.livetv.data.NowNext
import com.nuvio.app.features.livetv.data.XmltvParser
import com.nuvio.app.features.livetv.model.CatchupInfo
import com.nuvio.app.features.livetv.model.ChannelGroup
import com.nuvio.app.features.livetv.model.EpgProgram
import com.nuvio.app.features.livetv.model.LiveChannel
import com.nuvio.app.features.livetv.model.LiveTvSettings
import com.nuvio.app.features.livetv.model.PlaylistSource
import kotlinx.coroutines.flow.MutableStateFlow
import com.nuvio.app.features.livetv.model.LiveUserState
import com.nuvio.app.features.livetv.sports.FollowedTeam
import com.nuvio.app.features.livetv.sports.GameState
import com.nuvio.app.features.livetv.sports.League
import com.nuvio.app.features.livetv.sports.Side
import com.nuvio.app.features.livetv.sports.Sport
import com.nuvio.app.features.livetv.sports.SportsDates
import com.nuvio.app.features.livetv.sports.SportsEvent
import com.nuvio.app.features.livetv.sports.SportsFollows
import com.nuvio.app.features.livetv.sports.SportsSettings
import com.nuvio.app.features.livetv.sports.TeamInfo
import com.nuvio.app.features.livetv.ui.sports.AllEventsTab
import com.nuvio.app.features.livetv.ui.sports.PickYourTeamsSheet
import com.nuvio.app.features.livetv.ui.sports.SportsActions
import com.nuvio.app.features.livetv.ui.sports.SportsSearchBar
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import org.jetbrains.skia.EncodedImageFormat
import java.nio.file.Files
import java.nio.file.Path
import java.time.ZoneId
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/** Offscreen, no video, downloads, credentials or provider network needed. Set NUVIO_LAYOUT_RENDER_DIR to also write PNGs. */
@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class LiveTvDesktopRenderTest {
    @get:org.junit.Rule val uiThread = UiThreadRule()

    private val output = (System.getenv("SPORTS_RENDER_DIR") ?: System.getenv("NUVIO_LAYOUT_RENDER_DIR"))?.let(Path::of)
    private val now = Instant.parse("2026-02-14T16:20:00Z").toEpochMilli()
    private val hour = 3_600_000L
    private val start = (now / hour) * hour - hour
    private val end = start + 12 * hour
    private val names = listOf("Metro News", "World Report", "City Desk", "Business Today", "Weather Central", "Public Media", "News Extra", "Market Watch", "Global Dispatch", "Current Affairs", "Metro Sports", "Court Vision", "Arena One", "Stadium Network", "Fieldhouse", "Culture Line", "Cinema Select", "Arts Now")
    private val channels = M3uParser.parse(buildString {
        appendLine("#EXTM3U")
        names.forEachIndexed { i, name ->
            appendLine("""#EXTINF:-1 tvg-id="station-$i" group-title="${when (i) { in 0..9 -> "News & Local"; in 10..14 -> "Sports"; else -> "Entertainment" }}",$name""")
            appendLine("https://fixture.invalid/channel-$i.m3u8")
        }
    }).entries.mapIndexed { i, entry ->
        LiveChannel("channel-$i", "fixture", "Sample IPTV", entry.name, entry.tvgId, entry.tvgName, null, "fixture:${entry.group}", entry.group.orEmpty(), i + 1, entry.url)
    }
    private val sections = LiveTvViewState.build(channels, LiveUserState(), LiveTvSettings(), hasSources = true).sections
    private val news = sections.first { it.group.title == "News & Local" }
    private val guide = run {
        val clock = DateTimeFormatter.ofPattern("yyyyMMddHHmmss Z").withZone(ZoneOffset.UTC)
        val titles = listOf("Headlines", "The Afternoon Brief", "Across the City", "Community Desk", "News at Five", "Studio Live", "Evening Edition", "The Late Report")
        val xml = buildString {
            append("<tv>")
            channels.forEach { append("<channel id=\"${it.tvgId}\"><display-name>${it.name}</display-name></channel>") }
            channels.forEachIndexed { row, channel ->
                var begin = start
                repeat(18) { i ->
                    val stop = begin + ((i + row) % 3 + 1) * hour / 3
                    append("<programme start=\"${clock.format(Instant.ofEpochMilli(begin))}\" stop=\"${clock.format(Instant.ofEpochMilli(stop))}\" channel=\"${channel.tvgId}\">")
                    append("<title>${titles[(i + row) % titles.size]}</title><desc>Headlines and local stories, with interviews from the studio.</desc></programme>")
                    begin = stop
                }
            }
            append("</tv>")
        }
        val parsed = XmltvParser.parse(xml, start, end) { it.keys }
        channels.associate { it.key to parsed.programs[it.tvgId].orEmpty() }
    }
    private val schedule = guide.mapValues { (_, programs) ->
        NowNext(programs.find { it.isLive(now) }, programs.firstOrNull { it.startMs > now })
    }

    @Test
    fun wideBrowserAndContextMenu() {
        for ((width, height) in wideSizes) {
            var menu by mutableStateOf<LiveChannel?>(null)
            var plays = 0
            scene(width, height) {
                MuiLiveTvScreen(guide = false, switchTab = {}, actions = listOf(LiveTvModernAction(Icons.Filled.Search, "Search channels") {})) {
                    val categories = listOf(LiveGroupSection(ChannelGroup(ChannelGroup.ALL, "All channels", channels.size, special = true), channels)) +
                        sections.map { if (it.group.id == news.group.id) it.copy(group = it.group.copy(title = "Canada | News & Local")) else it }
                    MuiBrowse(categories, news, null, setOf(channels.first().key), now, 0, rememberLazyListState(),
                        mapOf("fixture" to "Sample IPTV"), onGroup = {}, onGroupActions = {}, onPickFavorites = {},
                        onPlay = { _, _ -> plays++ }, onChannelActions = { menu = it },
                        onReplay = { _, _ -> }, onRefresh = null, listingFor = { key, _, _ -> schedule[key] })
                }
                menu?.let { ChannelActionsSheet(it, true, emptyList(), onDismiss = { menu = null }, onPlay = {}, onOpenGuide = {}) }
            }.withScene {
                val channel = tagged("modern-browser-channel:${channels.first().key}")
                text("Channels"); text("All channels")
                assertTrue(channel.boundsInRoot.left > text("Canada | News & Local").boundsInRoot.left)
                png("livetv", width, height)
                click(channel.boundsInRoot.center, PointerButton.Secondary)
                png("channel-context", width, height)
                text("Remove from favorites")
                assertTrue(text("Hide channel").boundsInWindow.width < 540)
                key(Key.Escape)
                val notFavorite = tagged("modern-browser-channel:${channels[1].key}")
                click(notFavorite.boundsInRoot.center, PointerButton.Secondary)
                text("Add to favorites")
                text("Hide channel")
                key(Key.Escape)
                pointerInput(PointerEventType.Move, channel.boundsInRoot.center, type = PointerType.Mouse)
                renderFrame()
                click(tagged("modern-browser-options").boundsInRoot.center)
                text("Hide channel")
                click(text("More actions").boundsInRoot.center)
                assertEquals(channels.first().key, menu?.key)
                assertEquals(0, plays)
            }
        }
    }

    @Test
    fun guideCategoryOptionsDrawerCoversChrome() {
        for ((width, height) in wideSizes) {
            scene(width, height) {
                MuiLiveTvScreen(guide = false, switchTab = {}) {
                    MuiBrowse(sections, news, null, emptySet(), now, 0, rememberLazyListState(), mapOf("fixture" to "Sample IPTV"),
                        onGroup = {}, onGroupActions = {}, onPickFavorites = {}, onPlay = { _, _ -> }, onChannelActions = {},
                        onReplay = { _, _ -> }, onRefresh = null, listingFor = { key, _, _ -> schedule[key] })
                }
            }.withScene {
                click(tagged("modern-category:${news.group.id}").boundsInRoot.center, PointerButton.Secondary)
                assertTrue(text("Category options").boundsInRoot.top < 110f)
                text("Sort categories")
                png("guide-category-options", width, height)
                key(Key.Escape)
            }
        }
    }

    @Test
    fun guideFocusPlaybackAndScroll() {
        val snappedStart = now - now % LiveTvGuideHalfHourMs
        val snappedOffset = ((snappedStart - start) / LiveTvGuideHalfHourMs).toInt() * 108
        val firstChannel = channels.first().copy(catchup = CatchupInfo("default", "https://fixture.invalid/archive/{utc}", 3))
        val guideChannels = listOf(firstChannel) + channels.drop(1)
        val onNow = guide.getValue(firstChannel.key).first { it.isLive(now) }
        val next = guide.getValue(firstChannel.key).first { it.startMs >= onNow.stopMs }
        for ((width, height) in wideSizes) {
            val played = mutableListOf<String>()
            val opened = mutableListOf<Pair<String, EpgProgram>>()
            val menus = mutableListOf<String>()
            val olderStart = start - 24 * hour
            val earlierShow = EpgProgram(olderStart, olderStart + hour, "Earlier Headline", "An invented archive episode")
            val archiveGrid = guide + (channels[5].key to emptyList()) + (firstChannel.key to (listOf(earlierShow) + guide.getValue(firstChannel.key)))
            val scroll = ScrollState(snappedOffset + 24 * 216)
            scene(width, height) {
                MuiLiveTvScreen(guide = true, switchTab = {}, actions = listOf(LiveTvModernAction(Icons.Filled.Search, "Search channels") {})) {
                    MuiGuide(guideChannels, archiveGrid, setOf(firstChannel.key), olderStart, end, now,
                        scroll, rememberLazyListState(), emptyList(), null, emptyMap(), {},
                        onPlay = { played += it.key }, onProgram = { channel, p -> opened += channel.key to p },
                        onOptions = { menus += it.key }, onReplay = { _, _ -> }, modifier = Modifier.weight(1f),
                        corner = { MuiText("Sample playlists") }, loadDetails = { _, _ -> null })
                }
            }.withScene {
                val title = tagged("modern-show-title")
                val first = tagged("modern-guide-channel:${firstChannel.key}")
                val cell = tagged("modern-guide-cell:${firstChannel.key}:${onNow.startMs}")
                val nextCell = tagged("modern-guide-cell:${firstChannel.key}:${next.startMs}")
                assertEquals(onNow.title, title.config.getOrNull(SemanticsProperties.Text)?.firstOrNull()?.text)
                text("Headlines and local stories, with interviews from the studio.")
                assertTrue(nodes().any { node -> node.config.getOrNull(SemanticsProperties.Text)?.any { "ON NOW" in it.text } == true })
                tagged("modern-guide-empty:${channels[5].key}")
                assertTrue(text("Sample playlists").boundsInRoot.bottom <= first.boundsInRoot.top)
                assertTrue(title.boundsInRoot.bottom < first.boundsInRoot.top)
                assertTrue(first.boundsInRoot.right <= cell.boundsInRoot.left)
                assertTrue(cell.boundsInRoot.width > 40)
                png("guide-tv", width, height)

                pointerInput(PointerEventType.Move, cell.boundsInRoot.center, type = PointerType.Mouse)
                pointerInput(PointerEventType.Move, nextCell.boundsInRoot.center, type = PointerType.Mouse)
                renderFrame()
                assertEquals(next.title, tagged("modern-show-title").config.getOrNull(SemanticsProperties.Text)?.firstOrNull()?.text)
                assertTrue(opened.isEmpty(), "Hover previews details without opening a dialog")
                click(cell.boundsInRoot.center)
                assertEquals(listOf(firstChannel.key to onNow), opened)
                key(Key.Enter)
                assertEquals(listOf(firstChannel.key), played, "Enter tunes a live show")
                key(Key.DirectionRight)
                assertEquals(next.title, tagged("modern-show-title").config.getOrNull(SemanticsProperties.Text)?.firstOrNull()?.text)
                key(Key.Enter)
                assertEquals(firstChannel.key to next, opened.last(), "Enter opens details on a future show")
                click(first.boundsInRoot.center, PointerButton.Secondary)
                assertTrue(text("More actions").boundsInRoot.width > 0)
                click(text("More actions").boundsInRoot.center)
                assertEquals(listOf(firstChannel.key), menus)

                pointerInput(PointerEventType.Scroll, nextCell.boundsInRoot.center, type = PointerType.Mouse, scrollDelta = Offset(3f, 0f))
                renderFrame()
                assertTrue(scroll.value > snappedOffset + 24 * 216, "Trackpad/wheel input moves the shared time axis")
                assertEquals(first.boundsInRoot.left, tagged("modern-guide-channel:${firstChannel.key}").boundsInRoot.left)

                click(tagged("modern-tools-button").boundsInRoot.center)
                png("guide-tools", width, height)
                click(text("Live TV display").boundsInRoot.center)
                text("Info panel parts")
                png("guide-display", width, height)
                click(tagged("modern-display-tab:GROUPS").boundsInRoot.center)
                text("Country flags on categories"); text("Built-in groups")
                png("guide-display-groups", width, height)
                click(tagged("modern-display-builtin").boundsInRoot.center)
                text("All channels")
                key(Key.Escape)
                click(tagged("modern-display-tab:LOOK").boundsInRoot.center)
                text("Interface size"); tagged("modern-display-language"); tagged("modern-display-listings")
                png("guide-display-look", width, height)
                key(Key.Escape)
                assertTrue(semanticsOwners.flatMap { it.getAllSemanticsNodes(mergingEnabled = false) }
                    .none { it.config.getOrNull(SemanticsProperties.TestTag) == "modern-display-size" })
                val before = scroll.value
                click(description("Calendar").boundsInRoot.center)
                val yesterday = archiveDay(olderStart, ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("EEEE, MMM d"))
                click(text(yesterday).boundsInRoot.center)
                repeat(3) { renderFrame() }
                assertTrue(scroll.value < before, "Day picker moves the grid to the preceding day")
                text("Earlier Headline")
                png("guide-earlier-day", width, height)
                click(description("Now").boundsInRoot.center)
                repeat(3) { renderFrame() }
                assertTrue(scroll.value >= snappedOffset + 24 * 216 - 1, "Now returns from the preceding day")
            }
        }
    }

    @Test
    fun guidePastShowsUsesCatchup() {
        val fixture = channels.first().copy(catchup = CatchupInfo("default", "https://fixture.invalid/archive/{utc}", 3))
        val archived = EpgProgram(now - 2 * hour, now - hour, "Yesterday's Replay", "An invented programme")
        for ((width, height) in wideSizes) {
            var replay: EpgProgram? = null
            scene(width, height) {
                MuiLiveTvScreen(guide = true, switchTab = {}) {
                    MuiLiveTvOverlay {
                        MuiArchiveSheet(fixture, now, onClose = {}, onReplay = { replay = it }, load = { _, _, _ -> listOf(archived) + (1..6).map { i ->
                            archived.copy(title = "Archive show $i", startMs = archived.startMs - i * hour, stopMs = archived.stopMs - i * hour)
                        } })
                    }
                }
            }.withScene {
                val programme = text(archived.title)
                png("guide-past-shows", width, height)
                click(programme.boundsInRoot.center)
                assertEquals(archived, replay)
            }
        }
    }

    @Test
    fun guideRailSelectsGroupsAtTheWideBreakpoint() {
        val all = ChannelGroup(ChannelGroup.ALL, "All channels", channels.size, special = true)
        val groups = listOf(all) + sections.map { it.group }
        val sports = sections.first { it.group.title == "Sports" }
        var selected by mutableStateOf(all.id)
        scene(900, 600) {
            val rows = sections.firstOrNull { it.group.id == selected }?.channels ?: channels
            MuiLiveTvScreen(guide = true, switchTab = {}) {
                MuiGuide(rows, guide, emptySet(), start, end, now, remember { ScrollState(0) }, rememberLazyListState(),
                    groups, selected, mapOf("fixture" to "Sample IPTV"), onGroup = { selected = it }, onPlay = {},
                    onProgram = { _, _ -> }, onOptions = {}, onReplay = { _, _ -> }, modifier = Modifier.weight(1f),
                    loadDetails = { _, _ -> null })
            }
        }.withScene {
            val rail = tagged("modern-guide-group-rail")
            val allRow = tagged("modern-category:${all.id}")
            val sportsRow = tagged("modern-category:${sports.group.id}")
            assertEquals(true, allRow.config.getOrNull(SemanticsProperties.Selected))
            assertTrue(allRow.boundsInRoot.top < sportsRow.boundsInRoot.top)
            assertTrue(rail.boundsInRoot.right < tagged("modern-guide-channel:${channels.first().key}").boundsInRoot.left)
            click(sportsRow.boundsInRoot.center)
            assertEquals(true, tagged("modern-category:${sports.group.id}").config.getOrNull(SemanticsProperties.Selected))
            tagged("modern-guide-channel:${sports.channels.first().key}")
            png("guide-tv-rail", 900, 600)
        }
    }

    @Test
    fun productionGuideOpensAndFollowsLiveAcrossRangeChanges() = withProductionGuide { fixture ->
        assertGuideDay("Today")
        tagged("modern-guide-cell:${fixture.station.key}:${fixture.programmes[1].startMs}")
        text("Evening Report — today")
        tagged("modern-guide-playlist")
        tagged("modern-guide-empty:${fixture.emptyChannel.key}")
        val group = tagged("modern-category:${fixture.group.id}")
        val count = text("16685", last = true)
        val label = text(fixture.group.title)
        assertTrue(count.boundsInRoot.left - label.boundsInRoot.right >= 5f)
        assertTrue(count.boundsInRoot.right <= group.boundsInRoot.right)
        png("production-guide-live", 1000, 650)
        fixture.settings.value = fixture.settings.value.copy(epgPastHours = 48)
        renderFrame()
        assertGuideDay("Today")
        text("Evening Report — today")
        fixture.now.value += 30 * 60_000L
        renderFrame()
        assertGuideDay("Today")
        fixture.now.value = fixture.local("2026-12-23T00:01:00")
        renderFrame()
        assertGuideDay("Today")
        text("Midnight Report")
    }

    @Test
    fun productionGuideKeepsCalendarAnchorAndNowReturns() = withProductionGuide { fixture ->
        click(description("Calendar").boundsInRoot.center)
        val date = java.time.LocalDate.parse("2026-12-21").format(DateTimeFormatter.ofPattern("EEEE, MMM d"))
        click(text(date).boundsInRoot.center)
        assertGuideDay("Yesterday")
        text("No information")
        val archiveTag = "modern-guide-cell:${fixture.station.key}:${fixture.programmes.first().startMs}"
        val old = text("Evening Report — yesterday")
        pointerInput(PointerEventType.Move, old.boundsInRoot.center, type = PointerType.Mouse)
        renderFrame()
        pointerInput(PointerEventType.Move, tagged("modern-guide-playlist").boundsInRoot.center, type = PointerType.Mouse)
        renderFrame()
        assertEquals(true, tagged(archiveTag).config.getOrNull(SemanticsProperties.Selected))
        assertTrue(nodes().any { node -> node.config.getOrNull(SemanticsProperties.Text)?.any { it.text.startsWith("Yesterday ") } == true })
        png("production-guide-yesterday", 1000, 650)
        fixture.settings.value = fixture.settings.value.copy(epgPastHours = 48)
        renderFrame()
        assertGuideDay("Yesterday")
        text("Evening Report — yesterday")
        fixture.now.value += 30 * 60_000L
        renderFrame()
        text("Evening Report — yesterday")
        fixture.now.value = fixture.local("2026-12-23T00:01:00")
        renderFrame()
        assertGuideDay("Mon, Dec 21")
        text("Evening Report — yesterday")
        click(description("Now").boundsInRoot.center)
        assertGuideDay("Today")
        text("Midnight Report")
    }

    @Test
    fun productionGuideRestoresEntryThatLeftBeforePositioning() = withProductionGuide(startConstrained = true) { fixture ->
        fixture.onScreen = false
        renderFrame()
        fixture.constrained = false
        fixture.onScreen = true
        renderFrame()
        assertGuideDay("Today")
        text("Evening Report — today")
    }

    @Test
    fun productionGuideFillsALargeWindow() = withProductionGuide(width = 1580, height = 910, extraChannels = 40) { fixture ->
        assertGuideDay("Today")
        text("Evening Report — today")
        tagged("modern-guide-channel:${fixture.rows[6].key}")
        png("production-guide-large", 1580, 910)
    }

    private class GuideFixture(extraChannels: Int = 0) {
        val zone: ZoneId = ZoneId.systemDefault()
        fun local(iso: String) = java.time.LocalDateTime.parse(iso).atZone(zone).toInstant().toEpochMilli()
        val now = MutableStateFlow(local("2026-12-22T17:31:00"))
        val settings = MutableStateFlow(LiveTvSettings(groupIcons = false, showProgramTimes = true, showQualityBadges = false,
            showAllChannelsGroup = false, showPreview = false))
        var constrained by mutableStateOf(false)
        var onScreen by mutableStateOf(true)
        val source = PlaylistSource("modern-guide-fixture", "Regional Cable — North Coast", "https://fixture.invalid/list")
        val group = ChannelGroup("modern-guide-fixture:regional", "Regional Broadcast Networks | North Coast and International", 16685, sourceId = source.id)
        val otherGroup = ChannelGroup("modern-guide-fixture:news", "Headline News and International Public Media", 12437, sourceId = source.id)
        fun channel(id: String, label: String, number: Int) = LiveChannel(id, source.id, source.name, label, id, label, null,
            group.id, group.title, number, "https://fixture.invalid/$id")
        val station = channel("region-news", "Regional News", 483).copy(catchup = CatchupInfo("default", "https://fixture.invalid/archive/{utc}", 4))
        val emptyChannel = channel("region-empty", "North Coast Community", 484)
        val programmes = listOf(
            EpgProgram(local("2026-12-21T17:30:00"), local("2026-12-21T18:30:00"), "Evening Report — yesterday", "An invented archive listing."),
            EpgProgram(local("2026-12-22T17:30:00"), local("2026-12-22T18:30:00"), "Evening Report — today", "An invented live listing."),
            EpgProgram(local("2026-12-22T19:00:00"), local("2026-12-22T20:00:00"), "Coast at Night", "An invented future listing."),
            EpgProgram(local("2026-12-23T00:00:00"), local("2026-12-23T01:00:00"), "Midnight Report", "An invented midnight listing."),
        )
        val extras = List(extraChannels) { channel("region-extra-$it", listOf("Harbour One", "Metro Sport (Backup)", "Coastal Documentary Channel", "Kids Hour")[it % 4] + " ${it + 1}", 485 + it) }
        val extraShows = extras.mapIndexed { i, channel ->
            val length = listOf(30, 45, 60, 100)[i % 4] * 60_000L
            channel.key to List(40) { n ->
                val start = local("2026-12-22T14:00:00") + n * length
                EpgProgram(start, start + length, listOf("The Harbour Kitchen: Winter Special", "Local Update", "Championship Classics", "Lives of the Lighthouse Keepers")[(i + n) % 4], "Invented.")
            }
        }.toMap()
        val rows = listOf(station, emptyChannel) + extras
        val sourceData = ModernGuideInputs(LiveTvListState(listOf(LiveGroupSection(group, rows), LiveGroupSection(otherGroup, rows)), rows),
            settings, now, listOf(source)) { keys, from, to ->
            (extraShows + (station.key to programmes)).filterKeys { it in keys }
                .mapValues { (_, shows) -> shows.filter { it.startMs < to && it.stopMs > from } }
        }
    }

    private fun withProductionGuide(startConstrained: Boolean = false, width: Int = 1000, height: Int = 650, extraChannels: Int = 0, assertions: ImageComposeScene.(GuideFixture) -> Unit) {
        val fixture = GuideFixture(extraChannels).also { it.constrained = startConstrained }
        scene(width, height, appTheme = AppTheme.VIOLET) {
            val entries = rememberSaveableStateHolder()
            CompositionLocalProvider(LocalModernGuideInputs provides fixture.sourceData) {
                if (fixture.onScreen) entries.SaveableStateProvider("guide-entry") {
                    Box(if (fixture.constrained) Modifier.width(0.dp) else Modifier.fillMaxSize()) {
                        LiveTvGuideScreen(onBack = {}, onPlayChannel = { _, _ -> })
                    }
                }
            }
        }.withScene { assertions(fixture) }
    }

    private fun ImageComposeScene.nodes() = semanticsOwners.flatMap { it.getAllSemanticsNodes(mergingEnabled = false) }

    private fun ImageComposeScene.assertGuideDay(expected: String) = assertEquals(expected,
        tagged("modern-guide-day").config.getOrNull(SemanticsProperties.Text)?.singleOrNull()?.text)

    @Test
    fun retinaGuideUsesLogicalWindowWidthRatherThanPixelsOrThemeScale() {
        for (width in listOf(900, 1000, 1250)) {
            scene(width, 600, pixelScale = 2, desktopUiScale = 1.18f) {
                MuiLiveTvScreen(guide = true, switchTab = {}) {
                    MuiGuide(channels, guide, emptySet(), start, end, now, remember { ScrollState(0) }, rememberLazyListState(),
                        sections.map { it.group }, news.group.id, mapOf("fixture" to "Sample IPTV"), onGroup = {}, onPlay = {},
                        onProgram = { _, _ -> }, onOptions = {}, onReplay = { _, _ -> }, modifier = Modifier.weight(1f),
                        loadDetails = { _, _ -> null })
                }
            }.withScene {
                val rail = tagged("modern-guide-group-rail")
                val details = tagged("modern-tv-guide-details")
                assertTrue(rail.boundsInRoot.width in 100f..(width * 0.55f))
                assertTrue(details.boundsInRoot.width > width)
                assertTrue(details.boundsInRoot.width <= width * 2f)
            }
        }
    }

    @Test
    fun compactGuideUsesSharedLayout() {
        scene(420, 800) {
            Column(Modifier.fillMaxSize()) {
                LiveTvGuideGrid(channels, guide, emptySet(), start, end, now, ScrollState(0),
                    rememberLazyListState(), wide = isWideLiveTvWindow(), onPlay = {}, onProgram = { _, _ -> },
                    modifier = Modifier.weight(1f))
            }
        }.withScene {
            text("Headlines")
            assertTrue(semanticsOwners.flatMap { it.getAllSemanticsNodes(mergingEnabled = false) }
                .none { it.config.getOrNull(SemanticsProperties.TestTag) == "desktop-tv-guide" })
        }
    }

    @Test
    fun sportsGamesReflowAndSearchStaysConstrained() {
        val day = SportsDates.dayStart(0)
        val settings = SportsSettings(region = "US")
        val demoNow = day + 16 * hour
        val games = buildList {
            val teams = listOf("Falcons", "Wolves", "Otters", "Bears", "Foxes", "Hawks", "Ravens", "Stars", "Comets", "Kings", "Jets", "Knights", "Pioneers", "Royals", "Eagles", "Giants")
            repeat(8) { index ->
                val league = if (index < 4) "basketball/nba" else "hockey/nhl"
                fun side(i: Int, home: Boolean): Side {
                    val name = teams[i]
                    val team = TeamInfo(league, "fixture-$i", name, name, name.take(3).uppercase(), null, if (home) 0xFF385C9BL else 0xFF9B4738L, null, null)
                    return Side(team, if (index < 2) if (home) "68" else "61" else null, null, false, home)
                }
                add(SportsEvent("game-$index", league, demoNow + (index - 2) * hour / 2, true,
                    if (index < 2) GameState.LIVE else GameState.PRE, "Fixture game", null, if (index < 2) "3rd · 4:12" else null,
                    side(index * 2, false), side(index * 2 + 1, true)))
            }
        }
        for ((width, height) in wideSizes) {
            scene(width, height) {
                Column(Modifier.fillMaxSize()) {
                    NuvioScreenHeader("Sports", includeStatusBarPadding = false, modifier = Modifier.padding(horizontal = 8.dp))
                    SportsSearchBar("", {}, Modifier.padding(horizontal = 12.dp, vertical = 4.dp))
                    AllEventsTab(games, games, SportsFollows(), settings, emptyMap(), demoNow, false, false,
                        SportsActions({ _, _ -> }, { _, _ -> }, {}, {}), {})
                }
            }.withScene {
                assertTrue(text("Search games, teams, leagues…").boundsInRoot.width < 470)
                text("LIVE") // A clipped hero rail hid the status row at initial scroll position (desktop skin badge).
                // The last occurrence is in the league grid, after the featured rail.
                assertTrue(text("Wolves", last = true).boundsInRoot.left < text("Bears", last = true).boundsInRoot.left)
                assertEquals(text("Wolves", last = true).boundsInRoot.top, text("Bears", last = true).boundsInRoot.top, 2f)
                png("sports", width, height)
            }
        }
    }

    @Test
    fun compactLiveTvUsesPhoneLayout() {
        scene(420, 900) {
            val wide = isWideLiveTvWindow()
            assertTrue(!wide)
            // Exercise the real compact list/header and empty state without the process-wide playlist store.
            NuvioScreen {
                stickyHeader {
                    Column(Modifier.background(MaterialTheme.nuvio.colors.background)) {
                        NuvioScreenHeader("Live TV")
                        LiveTvHeaderActions(wide = wide, searching = false, showOnDemand = false, sportsOn = true,
                            showRecordings = false, isRecording = false, onSearch = {}, onOpenGuide = {},
                            onOpenMultiview = {}, onOpenCalendar = {}, onOpenOnDemand = {}, onOpenSports = {}, onOpenRecordings = {}, onOpenSettings = {})
                    }
                }
                item { EmptyLiveTv(onAddPlaylist = {}, wide = wide) }
            }
        }.withScene {
            png("livetv-compact", 420, 900)
            assertTrue(text("Add a playlist").boundsInRoot.center.x in 190f..230f)
        }
    }

    @Test
    fun teamPickerReflowsAndTogglesFollows() {
        val leagues = listOf(
            League("tsdb/fixture-pro", Sport.BASKETBALL, "National Basketball League", "NBL"),
            League("tsdb/fixture-college", Sport.BASKETBALL, "College Basketball", "College"),
            League("tsdb/fixture-hockey", Sport.HOCKEY, "National Hockey League", "NHL"),
            League("tsdb/fixture-soccer", Sport.FOOTBALL, "Premier League", "EPL"),
            League("tsdb/fixture-baseball", Sport.BASEBALL, "Major League Baseball", "MLB"),
            League("tsdb/fixture-rugby", Sport.RUGBY, "Super Rugby", "SR"),
        )
        val teamNames = listOf(
            "Boston Harbors", "Brooklyn Towers", "Chicago Flyers", "Cleveland Captains", "Dallas Outlaws",
            "Denver Summits", "Detroit Foundry", "Golden State Tides", "Houston Comets", "Indiana Racers",
            "Los Angeles Stars", "Memphis Kings", "Miami Palms", "Milwaukee Herd", "Minnesota North Stars",
            "New York Knights", "Oklahoma City Cyclones", "Orlando Suns", "Philadelphia Liberty", "Phoenix Firebirds",
            "Portland Pioneers", "Sacramento Gold", "San Antonio Arrows", "Toronto Owls", "Utah Peaks", "Washington Generals",
        )
        val colors = listOf(0xFF177149L, 0xFF71539BL, 0xFF9B353FL, 0xFF2A5EADL, 0xFF9C4C35L, 0xFF286A8EL)
        val proTeams = teamNames.mapIndexed { i, name ->
            TeamInfo(leagues[0].id, "team-$i", name, name, name.take(3).uppercase(), null,
                colors[i % colors.size], null, null, "${20 + i}–${10 + i}")
        }
        val collegeTeam = TeamInfo(leagues[1].id, "college", "Riverside Owls", "Riverside Owls", "RIV", null, colors[2], null, null)
        val hockeyTeam = TeamInfo(leagues[2].id, "hockey", "Halifax Icebreakers", "Halifax Icebreakers", "HAL", null, colors[3], null, null)
        fun TeamInfo.asFollow() = FollowedTeam(leagueId, id, name, abbr, color, logo)
        for ((width, height) in listOf(1280 to 800, 420 to 900)) {
            var follows by mutableStateOf(SportsFollows(teams = listOf(proTeams[0].asFollow(), proTeams[5].asFollow())))
            var open by mutableStateOf(true)
            scene(width, height) {
                if (open) PickYourTeamsSheet(leagues, follows, teamsFor = { league ->
                    when (league) {
                        leagues[0] -> proTeams
                        leagues[1] -> listOf(collegeTeam)
                        leagues[2] -> listOf(hockeyTeam)
                        else -> emptyList()
                    }
                }, onToggle = { team ->
                    val old = follows.followedTeam(team)
                    follows = follows.copy(teams = if (old == null) follows.teams + team.asFollow() else follows.teams - old)
                }, onDismiss = { open = false }, onToggleLeague = { league ->
                    follows = follows.copy(pins = if (league.id in follows.pins) follows.pins - league.id else follows.pins + league.id)
                })
            }.withScene {
                text("Pick your teams")
                text("Search teams across all leagues")
                val first = text(proTeams[0].fullName)
                val second = text(proTeams[1].fullName)
                val sport = text("🏀  Basketball")
                val league = text(leagues[0].name)
                if (width == 1280) {
                    assertTrue(sport.boundsInWindow.right < league.boundsInWindow.left)
                    assertTrue(first.boundsInWindow.right <= second.boundsInWindow.left)
                    assertEquals(first.boundsInWindow.top, second.boundsInWindow.top)
                } else {
                    assertTrue(sport.boundsInWindow.bottom <= league.boundsInWindow.top)
                    assertTrue(first.boundsInWindow.bottom <= second.boundsInWindow.top)
                }
                assertTrue(league.boundsInWindow.bottom <= first.boundsInWindow.top)
                png("sports-picker", width, height)
                click(second.boundsInWindow.center)
                assertNotNull(follows.followedTeam(proTeams[1]))
                val toggle = generateSequence(text(proTeams[1].fullName)) { it.parent }
                    .firstNotNullOfOrNull { it.config.getOrNull(SemanticsProperties.ToggleableState) }
                assertEquals(ToggleableState.On, toggle)
                click(second.boundsInWindow.center)
                assertEquals(null, follows.followedTeam(proTeams[1]))
                // The whole league can be followed too, as on TV.
                click(text("☆  Follow ${leagues[0].name}").boundsInWindow.center)
                assertTrue(leagues[0].id in follows.pins)
                text("★  ${leagues[0].name}")
                click(text("★  Following ${leagues[0].name}").boundsInWindow.center)
                assertTrue(leagues[0].id !in follows.pins)
                click(text(leagues[1].name).boundsInWindow.center)
                text(collegeTeam.fullName)
                click(text("🏒  Hockey").boundsInWindow.center)
                text(hockeyTeam.fullName)
                click(text("Done").boundsInWindow.center)
                assertEquals(false, open)
            }
        }
    }

    private fun scene(
        width: Int,
        height: Int,
        pixelScale: Int = 1,
        desktopUiScale: Float = 1f,
        appTheme: AppTheme = AppTheme.WHITE,
        content: @Composable () -> Unit,
    ): ImageComposeScene {
        val window = object : WindowInfo {
            override val isWindowFocused = true
            override val containerSize = IntSize(width * pixelScale, height * pixelScale)
            override val containerDpSize = DpSize(width.dp, height.dp)
        }
        return oneThreadScene(window.containerSize.width, window.containerSize.height, Density(pixelScale.toFloat())) {
            CompositionLocalProvider(LocalWindowInfo provides window, LocalScreenActive provides false) {
                NuvioTheme(darkTheme = true, desktopUiScale = desktopUiScale, appTheme = appTheme) {
                    Column(Modifier.fillMaxSize().background(MaterialTheme.nuvio.colors.background)) { content() }
                }
            }
        }
    }

    private fun ImageComposeScene.withScene(block: ImageComposeScene.() -> Unit) {
        try {
            renderFrame()
            block()
        } finally {
            close()
        }
    }

    private var frameTime = System.nanoTime()

    private fun ImageComposeScene.renderFrame() {
        // Long enough for an opened panel to take the keyboard (40 ms) and a closed one to finish leaving.
        repeat(24) {
            frameTime += 32_000_000L
            draw(frameTime).close()
            Thread.sleep(5)
        }
    }

    private fun ImageComposeScene.png(name: String, width: Int, height: Int) {
        renderFrame()
        val dir = output ?: return
        Files.createDirectories(dir)
        draw(frameTime).use { image ->
            assertEquals(width, image.width)
            assertEquals(height, image.height)
            assertNotNull(image.encodeToData(EncodedImageFormat.PNG)).use { data ->
                Files.write(dir.resolve("$name-${width}x$height.png"), data.bytes)
            }
        }
    }

    private fun ImageComposeScene.tagged(tag: String): SemanticsNode = assertNotNull(
        semanticsOwners.flatMap { it.getAllSemanticsNodes(mergingEnabled = false) }
            .firstOrNull { it.config.getOrNull(SemanticsProperties.TestTag) == tag },
        "Visible node: $tag",
    )

    private fun ImageComposeScene.description(value: String): SemanticsNode = assertNotNull(
        semanticsOwners.flatMap { it.getAllSemanticsNodes(mergingEnabled = false) }
            .firstOrNull { node -> node.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(value) == true },
        "Visible description: $value",
    )

    private fun ImageComposeScene.text(value: String, last: Boolean = false, below: Float = 0f): SemanticsNode {
        val matches = semanticsOwners.flatMap { it.getAllSemanticsNodes(mergingEnabled = false) }
            .filter { node -> node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == value } == true &&
                node.boundsInRoot.width > 0 && node.boundsInRoot.top >= below }
        return assertNotNull(if (last) matches.maxByOrNull { it.boundsInRoot.top } else matches.firstOrNull(), "Visible text: $value")
    }

    private fun ImageComposeScene.click(position: Offset, button: PointerButton = PointerButton.Primary) {
        pointerInput(PointerEventType.Move, position, type = PointerType.Mouse)
        pointerInput(PointerEventType.Press, position, type = PointerType.Mouse, button = button,
            buttons = PointerButtons(isPrimaryPressed = button == PointerButton.Primary, isSecondaryPressed = button == PointerButton.Secondary))
        pointerInput(PointerEventType.Release, position, type = PointerType.Mouse, button = button)
        renderFrame()
    }

    private fun ImageComposeScene.key(key: Key) {
        keyInput(KeyEvent(key, KeyEventType.KeyDown))
        keyInput(KeyEvent(key, KeyEventType.KeyUp))
        renderFrame()
    }

    private val wideSizes = listOf(1440 to 900, 1000 to 650)
}
