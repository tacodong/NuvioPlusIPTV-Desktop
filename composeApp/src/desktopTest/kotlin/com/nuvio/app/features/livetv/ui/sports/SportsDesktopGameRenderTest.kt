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
        for (width in listOf(1600, 800)) for (mode in listOf("final", "live", "playing")) {
            val live = mode != "final"
            val info = object : WindowInfo {
                override val isWindowFocused = true
                override val containerSize = IntSize(width, 1000)
                override val containerDpSize = DpSize(width.dp, 1000.dp)
            }
            val scene = ImageComposeScene(width, 1000, Density(1f)) {
                CompositionLocalProvider(LocalWindowInfo provides info, LocalScreenActive provides false) {
                    NuvioTheme(darkTheme = true) {
                        Column(Modifier.fillMaxSize().background(MaterialTheme.nuvio.colors.background)) {
                            Fixture(live, mode == "playing")
                        }
                    }
                }
            }
            try {
                repeat(8) { scene.render(it * 16_000_000L).close() }
                scene.render(128_000_000L).use { frame ->
                    assertNotNull(frame.encodeToData(EncodedImageFormat.PNG)).use {
                        Files.write(folder.resolve("$mode-$width.png"), it.bytes)
                    }
                }
                val nodes = scene.semanticsOwners.flatMap { it.getAllSemanticsNodes(mergingEnabled = false) }
                fun bounds(text: String) = assertNotNull(nodes.firstOrNull { n ->
                    n.config.getOrNull(SemanticsProperties.Text)?.any { it.text == text } == true
                }, text).boundsInRoot
                val stats = bounds("Quarters")
                assertTrue(bounds("Overview").left < bounds("Stats").left)
                if (mode == "playing") assertTrue(bounds("Preview fixture").right < bounds("27").left)
                val watch = bounds(if (live) "YOUR CHANNELS" else "REPLAYS & HIGHLIGHTS")
                assertTrue(stats.top in 1f..550f)
                assertTrue(watch.left > stats.right)
            } finally {
                scene.close()
            }
        }
    }

    @Composable
    private fun Fixture(live: Boolean, playing: Boolean) {
        val now = 1765756800000L
        val nfl = "football/nfl"
        fun team(name: String, abbr: String, color: Long) = TeamInfo(nfl, abbr, name, name, abbr, null, color, null, null, "7-6")
        val away = team("Rams", "LAR", 0xFF0066CA)
        val home = team("49ers", "SF", 0xFFD32137)
        val game = SportsEvent("game", nfl, now - 7200000L, true, if (live) GameState.LIVE else GameState.POST,
            "Rams at 49ers", "Week 14 · Levi's Stadium", if (live) "3rd · 4:12" else "Final",
            Side(away, "12", away.record, false, home = false, periods = listOf("3", "6", "3", "0").take(if (live) 3 else 4)), Side(home, "27", home.record, !live, home = true, onOffense = live, periods = listOf("7", "10", "10", "0").take(if (live) 3 else 4)),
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
        val overview = GameTab("Overview") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                PeriodTable(game.sides, Sport.AMERICAN_FOOTBALL)
                DesktopLine("Latest scoring", 14)
                PlayRow(ScoringPlay("3rd 4:28", "SF", "Field goal, 38 yards", "12", "27"))
                PlayRow(ScoringPlay("3rd 8:02", "LAR", "Field goal, 44 yards", "12", "24"))
                PlayRow(ScoringPlay("3rd 11:17", "SF", "Touchdown, 16-yard pass", "9", "24"))
            }
        }
        val tabs = listOf(overview) + gameExtrasTabs(game, extras, game.sides, false)
        val names = if (live) listOf("FOX Sports", "NFL Network", "FOX Sports West") else listOf(
            "Rams vs. 49ers | Game Highlights", "Every touchdown from Week 14", "San Francisco's best plays", "Rams at 49ers | Condensed game")
        val matches = names.mapIndexed { i, name -> ChannelMatch(
            LiveChannel("fixture-$i", "fixture", "Fixture", name, null, null, null, "sports", "Sports", i, "https://example.invalid/$i"),
            100, if (live) "FOX" else "Highlights · ${12-i}:30", null, "HD", false) }
        GamePage(game, game.sides, now, true, false, {}, rememberLazyListState(), tabs, overview, {},
            strip = { DesktopGamesStrip(games, game.id, true, false) {} },
            scoreboard = { ScoreboardStrip(game, game.sides, SportsFollows(), null, extras, matches, now, true, false) {} },
            actions = {
                GameActions {
                    SportsAction(if (live) "Preview" else "Watch live channel", playing) {}
                    SportsAction("⏮  From start", false) {}
                    if (live) SportsAction("Record", false) {}
                    SportsAction("Fix channel", false) {}
                    SportsAction("Table", false) {}
                }
            }, videoSlot = if (!playing) null else ({ modifier ->
                Box(modifier.background(androidx.compose.ui.graphics.Color(0xFF101923)), contentAlignment = Alignment.Center) {
                    DesktopLine("Preview fixture", 14)
                }
            }), windowInUse = playing, watchOn = {
                if (live) {
                    item { YourChannels({}) { SportsAction("Sort sources", false) {} } }
                    items(matches) { match ->
                        SportsChannelRow(SportsChannelRowInfo(match, 1, false, null),
                            guide = GuideLine(GuideKind.NOW, "Showing it now", game.title), onPlay = {}, onLongPress = {}, ev = game)
                    }
                } else {
                    item { SectionHeading("REPLAYS & HIGHLIGHTS", matches.size.toString()) }
                    item { ReplaysBlock(matches, game.sides) {} }
                }
            }, tabContent = { item { overview.content() } })
    }
}
