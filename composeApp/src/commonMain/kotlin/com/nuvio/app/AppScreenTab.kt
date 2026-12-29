package com.nuvio.app

import com.nuvio.app.core.ui.NativeNavigationTab

enum class AppScreenTab {
    Home,
    Search,
    Library,
    LiveTv,
    Sports,
    Settings,
    /** The phone menu's More tab: pages that aren't in the bar (Settings › Menu & Features). */
    More,
    /** Menu pages on desktop, as on Android TV. Phones open them as screens instead. */
    Calendar,
    OnDemand,
    Recordings,
    Downloads,
    ;

    companion object {
        fun fromName(name: String): AppScreenTab =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: Home
    }
}

private val desktopMenuOnlyTabs =
    setOf(AppScreenTab.Calendar, AppScreenTab.OnDemand, AppScreenTab.Recordings, AppScreenTab.Downloads)

internal val desktopNavigationTabs =
    AppScreenTab.entries.filter { it != AppScreenTab.More && it !in desktopMenuOnlyTabs }

internal val AppScreenTab.navigationFocusKey: String
    get() = when (this) {
        AppScreenTab.Home -> "home"
        AppScreenTab.Search -> "search"
        AppScreenTab.Library -> "library"
        AppScreenTab.LiveTv -> "live_tv"
        AppScreenTab.Sports -> "sports"
        AppScreenTab.Settings -> "settings"
        AppScreenTab.More -> "more"
        AppScreenTab.Calendar -> "calendar"
        AppScreenTab.OnDemand -> "ondemand"
        AppScreenTab.Recordings -> "recordings"
        AppScreenTab.Downloads -> "downloads"
    }

internal fun AppScreenTab.toNativeNavigationTab(): NativeNavigationTab = when (this) {
    AppScreenTab.Home -> NativeNavigationTab.Home
    AppScreenTab.Search -> NativeNavigationTab.Search
    AppScreenTab.Library -> NativeNavigationTab.Library
    AppScreenTab.LiveTv -> NativeNavigationTab.LiveTv
    AppScreenTab.Sports -> NativeNavigationTab.Sports
    AppScreenTab.Settings -> NativeNavigationTab.Settings
    AppScreenTab.More -> NativeNavigationTab.More
    // Desktop only: the native tab bar never shows these.
    AppScreenTab.Calendar, AppScreenTab.OnDemand, AppScreenTab.Recordings, AppScreenTab.Downloads,
    -> NativeNavigationTab.More
}

internal fun NativeNavigationTab.toAppScreenTab(): AppScreenTab = when (this) {
    NativeNavigationTab.Home -> AppScreenTab.Home
    NativeNavigationTab.Search -> AppScreenTab.Search
    NativeNavigationTab.Library -> AppScreenTab.Library
    NativeNavigationTab.LiveTv -> AppScreenTab.LiveTv
    NativeNavigationTab.Sports -> AppScreenTab.Sports
    NativeNavigationTab.Settings -> AppScreenTab.Settings
    NativeNavigationTab.More -> AppScreenTab.More
}

/** Keep the root selection reachable when a synced Sports visibility setting changes. */
internal fun sportsNavigationFallback(
    selectedTab: AppScreenTab,
    showSports: Boolean,
    showLiveTv: Boolean,
): AppScreenTab = if (selectedTab == AppScreenTab.Sports && !showSports) {
    if (showLiveTv) AppScreenTab.LiveTv else AppScreenTab.Home
} else selectedTab
