package com.nuvio.app.features.livetv.ui.sports

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.*
import com.nuvio.app.core.ui.*
import com.nuvio.app.features.livetv.model.LiveChannel
import com.nuvio.app.features.livetv.sports.*
import org.jetbrains.skia.EncodedImageFormat
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Exercise the real page slots without starting the repository, player or a window. */
@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class SportsDesktopGameRenderTest {
    @Test
    fun gameDetails() {
        val folder = Files.createDirectories(Path.of(System.getProperty("SPORTS_DETAILS_RENDER_DIR") ?: "build/renders-details"))
        for (width in listOf(1600, 800)) for (live in listOf(false, true)) {
            val info = object : WindowInfo {
                override val isWindowFocused = true
                override val containerSize = IntSize(width, 1000)
                override val containerDpSize = DpSize(width.dp, 1000.dp)
            }
            val scene = ImageComposeScene(width, 1000, Density(1f)) {
                CompositionLocalProvider(LocalWindowInfo provides info, LocalScreenActive provides false) {
                    NuvioTheme(darkTheme = true) {
                        Column(Modifier.fillMaxSize().background(MaterialTheme.nuvio.colors.background)) {
                            NuvioScreenHeader(title = "NFL", includeStatusBarPadding = false, onBack = {}, modifier = Modifier.padding(horizontal = 8.dp))
                            Fixture(live)
                        }
                    }
                }
            }
            try {
                repeat(8) { scene.render(it * 16_000_000L).close() }
                scene.render(128_000_000L).use { frame ->
                    assertNotNull(frame.encodeToData(EncodedImageFormat.PNG)).use {
                        Files.write(folder.resolve("${if (live) "live" else "final"}-$width.png"), it.bytes)
                    }
                }
                val nodes = scene.semanticsOwners.flatMap { it.getAllSemanticsNodes(mergingEnabled = false) }
                fun bounds(text: String) = assertNotNull(nodes.firstOrNull { n ->
                    n.config.getOrNull(SemanticsProperties.Text)?.any { it.text == text } == true
                }, text).boundsInRoot
                val stats = bounds("Total yards")
                val watch = bounds(if (live) "WATCH ON" else "REPLAYS & HIGHLIGHTS")
                assertTrue(stats.top in 1f..550f)
                assertTrue(if (width == 1600) watch.left > stats.right else watch.top > stats.bottom)
            } finally {
                scene.close()
            }
        }
    }

    @Composable
    private fun Fixture(live: Boolean) {
        val now = 1765756800000L
        val nfl = "football/nfl"
        fun team(name: String, abbr: String, color: Long) = TeamInfo(nfl, abbr, name, name, abbr, null, color, null, null, "7-6")
        val away = team("Rams", "LAR", 0xFF0066CA)
        val home = team("49ers", "SF", 0xFFD32137)
        val game = SportsEvent("game", nfl, now - 7200000L, true, if (live) GameState.LIVE else GameState.POST,
            "Rams at 49ers", "Week 14 · Levi's Stadium", if (live) "3rd · 4:12" else "Final",
            Side(away, "12", away.record, false, home = false), Side(home, "27", home.record, !live, home = true, onOffense = live),
            listOf("FOX"), situation = if (live) "SF ball · 2nd & 7" else null, progress = .66f)
        val games = listOf(game) + listOf("BUF" to "KC", "DET" to "CHI", "PIT" to "BAL", "GB" to "PHI").mapIndexed { i, (a, h) ->
            game.copy(id = "$i", away = game.away?.copy(team = away.copy(name = a, abbr = a), score = "${14+i}"),
                home = game.home?.copy(team = home.copy(name = h, abbr = h), score = "${21+i}"))
        }
        val extras = GameExtras(stats = listOf("Total yards", "Passing yards", "Rushing yards", "First downs", "Passing attempts", "Sacks", "Penalties", "Turnovers").mapIndexed { i, label ->
            val a = listOf(268, 191, 77, 15, 37, 3, 4, 2)[i]
            val h = listOf(392, 254, 138, 22, 31, 1, 7, 1)[i]
            StatLine(label, "$a", "$h", a.toDouble(), h.toDouble())
        }, venue = "Levi's Stadium", homeWin = 82.0, awayWin = 18.0)
        val tabs = gameExtrasTabs(game, extras, game.sides, false)
        val names = if (live) listOf("FOX Sports", "NFL Network", "FOX Sports West") else listOf(
            "Rams vs. 49ers | Game Highlights", "Every touchdown from Week 14", "San Francisco's best plays", "Rams at 49ers | Condensed game")
        val matches = names.mapIndexed { i, name -> ChannelMatch(
            LiveChannel("fixture-$i", "fixture", "Fixture", name, null, null, null, "sports", "Sports", i, "https://example.invalid/$i"),
            100, if (live) "FOX" else "Highlights · ${12-i}:30", null, "HD", false) }
        GamePage(rememberLazyListState(), false, tabs, tabs.first(), {},
            strip = { GamesStrip(games, game.id, true, false) {} },
            scoreboard = { ScoreboardStrip(game, game.sides, SportsFollows(), null, extras, matches, now, true, false) {} },
            actions = {
                GameActions {
                    GamePlayButton(if (live) "Watch" else "Play highlights", Modifier.width(216.dp)) {}
                    Chip(if (live) "Preview" else "Watch live channel", false, {})
                    Chip("Fix channel", false, {})
                    Chip("Table", false, {})
                }
            }, preview = {}, watchOn = {
                item { SectionHeading(if (live) "WATCH ON" else "REPLAYS & HIGHLIGHTS", if (live) null else matches.size.toString()) }
                items(matches) { match ->
                    if (live) SportsChannelRow(SportsChannelRowInfo(match, 1, false, null), onPlay = {}, onLongPress = {}, ev = game)
                    else ChannelLine(match, game.sides) {}
                }
            }, tabContent = { item { tabs.first().content() } })
    }
}
