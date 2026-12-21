package com.nuvio.app.features.livetv.ui.sports

import com.nuvio.app.features.livetv.mui.MuiSportsLeague

internal actual val sportsLeagueRenderer: SportsLeagueRenderer? = SportsLeagueRenderer { leagueId, onBack, actions, modifier ->
    MuiSportsLeague(leagueId, onBack, actions, modifier)
}
