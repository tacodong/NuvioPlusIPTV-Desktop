package com.nuvio.app.features.livetv.ui

import com.nuvio.app.features.livetv.mui.MuiBrowse
import com.nuvio.app.features.livetv.mui.MuiGuide
import com.nuvio.app.features.livetv.mui.MuiSearchTabs
import com.nuvio.app.features.livetv.mui.MuiLiveTvScreen

internal actual val platformLiveTvModernChrome: LiveTvModernChrome? = LiveTvModernChrome { modifier, guide, switchTab, actions, overflow, escape, modalOpen, content ->
    MuiLiveTvScreen(modifier, guide, switchTab, actions, overflow, escape, modalOpen, content)
}

internal actual val platformLiveTvModernChannels: LiveTvModernChannels? = LiveTvModernChannels { sections, selected, results, favorites, now, generation,
        listState, names, onGroup, onGroupActions, onPickFavorites, onPlay, onChannelActions, onOpenGuide, onReplay, onRefresh ->
    MuiBrowse(sections, selected, results, favorites, now, generation, listState, names, onGroup, onGroupActions,
        onPickFavorites, onPlay, onChannelActions, onOpenGuide, onReplay, onRefresh)
}

internal actual val platformLiveTvModernGuide: LiveTvModernGuide? = LiveTvModernGuide { channels, programs, favorites, start, end, now,
        scroll, rows, groups, group, names, selectGroup, onPlay, onProgram, onOptions, onReplay, modifier, empty, viewport, loadedKeys, settings, corner ->
    MuiGuide(channels, programs, favorites, start, end, now, scroll, rows, groups, group, names, selectGroup,
        onPlay, onProgram, onOptions, onReplay, modifier, empty, viewport, corner, loadedKeys = loadedKeys, settingsOverride = settings, positionOnOpen = true)
}

internal actual val platformLiveTvModernSearch: LiveTvModernSearch? = LiveTvModernSearch { query, change, shows, select ->
    MuiSearchTabs(query, change, shows, select)
}
