package com.nuvio.app.features.livetv.ui.sports

import com.nuvio.app.features.livetv.mui.MuiSportsScreen

import com.nuvio.app.features.livetv.mui.Context
import com.nuvio.app.features.livetv.sports.SportsArtwork
import com.nuvio.app.features.livetv.sports.SportsLogoResolver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private fun installSportsArtwork() {
    SportsArtwork.crest = { team -> withContext(Dispatchers.IO) { SportsLogoResolver.resolve(Context, team)?.url } }
    SportsArtwork.league = { league, url -> SportsLogoResolver.resolveLeague(Context, league.id, league.name, url) }
}

internal actual val sportsHubRenderer: SportsHubRenderer? = run {
    installSportsArtwork()
    SportsHubRenderer { onBack, actions, modifier ->
        MuiSportsScreen(onBack, actions, modifier)
    }
}
