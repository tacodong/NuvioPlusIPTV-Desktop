package com.nuvio.app.features.livetv.ui

import com.nuvio.app.isDesktop

internal const val desktopLiveTvStayOpenNote = "Keep Nuvio+IPTV open (minimized is fine)."
internal fun withDesktopLiveTvStayOpenNote(message: String) =
    if (isDesktop) "$message\n$desktopLiveTvStayOpenNote" else message
