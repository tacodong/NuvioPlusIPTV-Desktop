// Ported from Nuvio + IPTV for Android TV: livetv/mui/MuiSports.kt, the logos every Sports screen shares (GPL-3.0-only).
package com.nuvio.app.features.livetv.mui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.SportsBaseball
import androidx.compose.material.icons.filled.SportsBasketball
import androidx.compose.material.icons.filled.SportsCricket
import androidx.compose.material.icons.filled.SportsFootball
import androidx.compose.material.icons.filled.SportsGolf
import androidx.compose.material.icons.filled.SportsHockey
import androidx.compose.material.icons.filled.SportsMma
import androidx.compose.material.icons.filled.SportsMotorsports
import androidx.compose.material.icons.filled.SportsRugby
import androidx.compose.material.icons.filled.SportsSoccer
import androidx.compose.material.icons.filled.SportsTennis
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.key
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.nuvio.app.features.livetv.sports.League
import com.nuvio.app.features.livetv.sports.Sport
import com.nuvio.app.features.livetv.sports.SportsFeeds
import com.nuvio.app.features.livetv.sports.SportsImages
import com.nuvio.app.features.livetv.sports.SportsLeagueLogos
import com.nuvio.app.features.livetv.sports.SportsLogoImage
import com.nuvio.app.features.livetv.sports.SportsLogoResolver
import com.nuvio.app.features.livetv.sports.TeamInfo
import com.nuvio.app.features.livetv.ui.sports.teamColor
import kotlinx.coroutines.flow.first

internal fun sportVector(sp: Sport): ImageVector = when (sp) {
    Sport.FOOTBALL -> Icons.Filled.SportsSoccer
    Sport.AMERICAN_FOOTBALL -> Icons.Filled.SportsFootball
    Sport.BASKETBALL -> Icons.Filled.SportsBasketball
    Sport.HOCKEY -> Icons.Filled.SportsHockey
    Sport.BASEBALL -> Icons.Filled.SportsBaseball
    Sport.RUGBY, Sport.AUSSIE_RULES -> Icons.Filled.SportsRugby
    Sport.FIGHTING, Sport.WRESTLING -> Icons.Filled.SportsMma
    Sport.RACING -> Icons.Filled.SportsMotorsports
    Sport.GOLF -> Icons.Filled.SportsGolf
    Sport.TENNIS -> Icons.Filled.SportsTennis
    Sport.CRICKET -> Icons.Filled.SportsCricket
    else -> Icons.Filled.EmojiEvents
}

/** The round league badge: its official colour, flat from top to bottom, a white logo, the name under it. */
@Composable
internal fun LeagueDisc(league: League?, size: Dp, icon: ImageVector? = null, label: String = "") {
    val base = officialLeagueColor(league)
    val logo = rememberLeagueLogo(league)
    Box(
        Modifier.size(size).clip(CircleShape).let {
            if (icon != null || league == null) it.background(Color(0xFF2D2D2D)) else it.leagueCircleGradient(league)
        },
        contentAlignment = Alignment.Center,
    ) {
        when {
            icon != null -> Icon(icon, null, tint = Mui.accent, modifier = Modifier.size(size * 0.4f))
            logo != null && league != null && SportsLeagueLogos.showsOriginal(league.id) ->
                ConfiguredLeagueLogo(logo, size, SportsLeagueLogos.makeWhite(league.id), fill = 0.62f)
            logo != null -> MuiLeagueMark(logo, size * 0.66f, fallbackText = league?.short, fullSize = size, circle = true)
            else -> {
                val text = league?.short?.take(5) ?: label.take(3)
                MuiText(text, size = if (text.length > 3) (size.value * 0.22f).toInt() else (size.value * 0.28f).toInt(),
                    weight = FontWeight.Black, align = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp))
            }
        }
    }
}

/**
 * A league logo as the bundled configuration says: its own artwork and colours, fitted and centred (never cut out of its
 * background), or, when the file says makeWhite, pure white on the coloured disc. The disc itself (a white disc for dark
 * artwork, or the two configured colours at 225 degrees) is drawn by leagueCircleGradient.
 */
@Composable
internal fun ConfiguredLeagueLogo(url: String, boxSize: Dp, makeWhite: Boolean, fill: Float) {
    val ctx = coil3.compose.LocalPlatformContext.current
    val inner = boxSize * fill
    val request = remember(url) { coil3.request.ImageRequest.Builder(ctx).data(SportsImages.secure(url)).size(256, 256).build() }
    Box(Modifier.size(boxSize), contentAlignment = Alignment.Center) {
        coil3.compose.AsyncImage(
            model = request, contentDescription = null, contentScale = ContentScale.Fit,
            colorFilter = if (makeWhite) androidx.compose.ui.graphics.ColorFilter.tint(Color.White, androidx.compose.ui.graphics.BlendMode.SrcIn) else null,
            modifier = Modifier.size(inner),
        )
    }
}

/** A league's logo: the feed's right away, then the best the provider chain has (see [LeagueLogoResolver]). */
@Composable
internal fun rememberLeagueLogo(league: League?): String? {
    SportsLeagueLogos.install()
    val feed = league?.let { SportsFeeds.leagueLogos[it.id] }
    val gen = SportsLogoResolver.generation
    if (league == null) return null
    // A bundled or unexpired league logo is already the answer the resolver would return.
    remember(league.id, gen) { SportsLogoResolver.peekLeague(league.id) }?.let { return it }
    val resolved by androidx.compose.runtime.produceState<String?>(null, league.id, feed, gen) {
        value = runCatching { SportsLogoResolver.resolveLeague(Context, league.id, league.name, feed) }.getOrNull()
    }
    return resolved ?: feed
}

@Composable
internal fun rememberTeamLogoUrl(team: TeamInfo): String? {
    val gen = SportsLogoResolver.generation
    // The first value is the answer already in memory (saved in sports_logo_answers.json and read in the background when
    // Sports opens). It used to start empty, so a card drawn again (scrolled back to) showed the feed's crest first and then
    // swapped to the resolved one: the crest loaded twice and its shadow started over. Same answer, now from the first frame.
    remember(team.key, team.name, gen) { SportsLogoResolver.peek(team) }?.let { return it }
    val resolved by androidx.compose.runtime.produceState<String?>(null, team.key, team.name, gen) {
        value = runCatching { SportsLogoResolver.resolve(Context, team)?.url }.getOrNull()
    }
    return resolved ?: SportsLogoResolver.instant(Context, team) ?: team.logo
}

@Composable
internal fun MuiTeamLogo(team: TeamInfo, size: Dp, halo: Boolean = false, haloAlpha: Float? = null) {
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        val url = rememberTeamLogoUrl(team)
        if (!url.isNullOrBlank()) {
            // Making a shadow is a second fetch of the same crest, so that still waits until the crest itself is on screen (the
            // real logos get the network and the decoder first). A shadow made before is used at once: from memory on the first
            // frame, else from its small file on disk.
            var crestShown by remember(url) { mutableStateOf(false) }
            // A shadow in the crest's own shape (cards only): its alpha, blurred, a little lower, tinted black. No disc, no glow.
            if (halo) {
                            val stored = remember(url) { CrestMasks.peekShadow(url) }
                val mask = stored ?: androidx.compose.runtime.produceState<Bitmap?>(null, url) {
                    value = runCatching { CrestMasks.shadowStored(Context, url) }.getOrNull()
                    if (value == null) {
                        androidx.compose.runtime.snapshotFlow { crestShown }.first { it }
                        value = runCatching { CrestMasks.shadow(Context, url) }.getOrNull()
                    }
                }.value
                // Drawn together with the crest, as before (never under the placeholder).
                mask?.takeIf { crestShown }?.let {
                    androidx.compose.foundation.Image(
                        bitmap = it.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Fit,
                        alpha = (haloAlpha ?: 0.28f).coerceIn(0.25f, 0.30f),
                        colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(Color.Black, androidx.compose.ui.graphics.BlendMode.SrcIn),
                        modifier = Modifier.fillMaxSize().offset(y = 2.dp),
                    )
                }
            }
            // The crest as it is: full colour, centred, nothing drawn under it.
            SportsLogoImage(url, size, team.name, placeholder = if (halo) com.nuvio.app.features.livetv.sports.LogoSkeleton else null, onSuccess = { crestShown = true }, exactSize = true)
        } else {
            Box(Modifier.fillMaxSize().clip(CircleShape).badgeGradient(teamColor(team)), contentAlignment = Alignment.Center) {
                MuiText(team.abbr.take(3), size = (size.value / 3.2f).toInt().coerceAtLeast(10), weight = FontWeight.Black)
            }
        }
    }
}
