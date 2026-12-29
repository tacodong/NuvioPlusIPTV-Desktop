package com.nuvio.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nuvio.app.features.downloads.DownloadsRepository
import com.nuvio.app.features.downloads.MediaDownloads
import com.nuvio.app.features.livetv.calendar.CalendarKind
import com.nuvio.app.features.livetv.calendar.CalendarRepository
import com.nuvio.app.features.livetv.data.LiveTvPreferences
import com.nuvio.app.features.livetv.model.LiveTvSettings
import com.nuvio.app.features.livetv.record.LiveTvRecorder
import com.nuvio.app.features.livetv.record.LiveTvRecordingScheduler
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** What decides whether Calendar, Recordings and Downloads have something to show. */
internal data class DesktopMenuContent(
    val calendar: Boolean = false,
    val recordings: Boolean = false,
    val downloads: Boolean = false,
)

/**
 * The desktop menu, with Android TV's pages and rules (its SideMenuPages): Home first, Settings
 * last, the rest in the order saved in Menu & Features. Calendar, Recordings and Downloads join
 * once they have something to show, On Demand once a playlist's movies or series are imported.
 */
internal object DesktopMenu {
    private val DEFAULT_ORDER = listOf(
        MenuPage.Search, MenuPage.Library, MenuPage.Calendar, MenuPage.LiveTv, MenuPage.Sports,
        MenuPage.OnDemand, MenuPage.Recordings, MenuPage.Downloads, MenuPage.NuTube, MenuPage.Music,
    )

    /** The page's name in the saved menu settings, which are Android TV's. */
    private val MenuPage.savedId: String get() = if (this == MenuPage.NuTube) "videos" else id

    /** The tabs in the menu now, for the controller's previous / next page buttons. */
    var tabs: List<AppScreenTab> = desktopNavigationTabs
        private set

    fun shown(pages: List<MenuPage>) {
        tabs = pages.mapNotNull { it.desktopTab }
    }

    /** The saved order, with any page it doesn't mention after the one that usually comes before it. */
    fun order(saved: String): List<MenuPage> {
        val order = saved.split(',')
            .mapNotNull { id -> DEFAULT_ORDER.firstOrNull { it.savedId == id.trim() } }
            .distinct()
            .toMutableList()
        DEFAULT_ORDER.forEachIndexed { index, page ->
            if (page !in order) {
                val before = DEFAULT_ORDER.take(index).lastOrNull { it in order }
                order.add(if (before == null) 0 else order.indexOf(before) + 1, page)
            }
        }
        return order
    }

    /** [available]: the pages switched on, as [rememberVisibleMenuPages] gives them. */
    fun pages(available: Set<MenuPage>, settings: LiveTvSettings, content: DesktopMenuContent): List<MenuPage> {
        val hidden = settings.sideMenuHidden.split(',').map { it.trim() }.toSet()
        val middle = order(settings.sideMenuOrder).filter { page ->
            page in available && when (page) {
                MenuPage.Calendar -> page.savedId !in hidden && (content.calendar || settings.calendarInMenu)
                MenuPage.OnDemand -> settings.onDemandInSidebar
                MenuPage.Recordings -> page.savedId !in hidden && settings.recordingsInSidebar && content.recordings
                MenuPage.Downloads -> page.savedId !in hidden && content.downloads
                // Desktop has no menu editor, so a page it always showed can't be taken away from elsewhere.
                else -> true
            }
        }
        return listOf(MenuPage.Home) + middle + MenuPage.Settings
    }
}

/** The page's own tab on desktop, where the menu stays beside every page. NuTube and Music have none. */
internal val MenuPage.desktopTab: AppScreenTab?
    get() = when (this) {
        MenuPage.Calendar -> AppScreenTab.Calendar
        MenuPage.OnDemand -> AppScreenTab.OnDemand
        MenuPage.Recordings -> AppScreenTab.Recordings
        MenuPage.Downloads -> AppScreenTab.Downloads
        else -> tab
    }

internal val MenuPage.navigationFocusKey: String get() = desktopTab?.navigationFocusKey ?: id

@Composable
internal fun rememberDesktopMenuPages(): List<MenuPage> {
    val available = rememberVisibleMenuPages()
    val settings by LiveTvPreferences.settings.collectAsStateWithLifecycle()
    val calendar by remember {
        CalendarRepository.ensureLoaded()
        combine(CalendarRepository.follows, CalendarRepository.state) { follows, state ->
            follows.isNotEmpty() || state.entries.any { it.kind == CalendarKind.EPISODE }
        }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(false)
    val recordings by remember {
        LiveTvRecordingScheduler.start()
        combine(
            LiveTvRecorder.recordings, LiveTvRecordingScheduler.schedules, LiveTvRecordingScheduler.series,
        ) { recorded, scheduled, series -> recorded.isNotEmpty() || scheduled.isNotEmpty() || series.isNotEmpty() }
            .distinctUntilChanged()
    }.collectAsStateWithLifecycle(false)
    val media = MediaDownloads.source
    val downloads by remember(media) {
        DownloadsRepository.ensureLoaded()
        val titles = DownloadsRepository.shownState.map { it.items.isNotEmpty() }
        combine(titles, media?.items ?: MutableStateFlow(emptyList())) { hasTitles, items ->
            hasTitles || items.isNotEmpty()
        }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(false)
    return remember(available, settings, calendar, recordings, downloads) {
        DesktopMenu.pages(available, settings, DesktopMenuContent(calendar, recordings, downloads))
    }
}

internal class DesktopAppShortcuts {
    var canOpen: () -> Boolean = { false }
    var open: (AppScreenTab) -> Unit = {}
}

internal val LocalDesktopAppShortcuts = staticCompositionLocalOf<DesktopAppShortcuts?> { null }
