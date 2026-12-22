package com.nuvio.app.features.livetv.ui.sports

import com.nuvio.app.features.livetv.mui.MuiGamePage

internal actual val sportsGameRenderer: SportsGameRenderer? = SportsGameRenderer { MuiGamePage(it) }
