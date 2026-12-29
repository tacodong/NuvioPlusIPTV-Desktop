package com.nuvio.app.features.livetv.sports

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SportsAddonAheadTest {
    private val now = 1_800_000_000_000L
    private val minute = 60_000L

    private fun game(id: String, state: GameState = GameState.LIVE, startsIn: Long = -30, hasTime: Boolean = true) =
        SportsEvent(id, "nfl", now + startsIn * minute, hasTime, state, "North Owls vs South Bears", null, null, null, null)

    private fun pick(games: List<SportsEvent>, mine: Set<String> = games.mapTo(HashSet()) { it.id }, lookedAt: Map<String, Long> = emptyMap()) =
        SportsAddonAhead.pick(games, now, { it.id in mine }) { lookedAt[it.id] }.map { it.id }

    @Test
    fun onlyGamesThatAreOnOrAboutToStartAreWorthAskingFor() {
        assertTrue(SportsAddonAhead.worthIt(game("on"), now))
        assertTrue(SportsAddonAhead.worthIt(game("soon", GameState.PRE, 15), now))
        assertFalse(SportsAddonAhead.worthIt(game("later", GameState.PRE, 16), now))
        assertFalse(SportsAddonAhead.worthIt(game("some day", GameState.PRE, 5, hasTime = false), now))
        assertFalse(SportsAddonAhead.worthIt(game("over", GameState.POST), now))
    }

    @Test
    fun onlyYourGamesArePickedLiveOnesFirst() {
        val games = listOf(game("soon", GameState.PRE, 10), game("other"), game("late", startsIn = -10), game("early", startsIn = -90))
        assertEquals(listOf("early", "late", "soon"), pick(games, mine = setOf("soon", "late", "early")))
    }

    @Test
    fun aBusyDayNeverWorksItsWayThroughEveryGame() {
        val games = (1..9).map { game("g$it", startsIn = -100L + it) }
        val first = pick(games)
        assertEquals(listOf("g1", "g2", "g3", "g4"), first)
        assertEquals(emptyList(), pick(games, lookedAt = first.associateWith { now - minute }))
        assertEquals(first, pick(games, lookedAt = first.associateWith { now - 5 * minute }))
    }

    @Test
    fun aClockSetBackDoesNotStopTheLooks() {
        assertTrue(SportsAddonAhead.due(now + minute, now, minute))
        assertTrue(SportsAddonAhead.due(null, now, minute))
        assertFalse(SportsAddonAhead.due(now, now, minute))
    }

    @Test
    fun aListWantedByTwoGamesIsAskedForOnce() = runTest {
        val asks = SharedAsk<String, String>()
        val answer = CompletableDeferred<String>()
        var asked = 0
        val both = List(2) { async { asks.ask("list", { null }) { asked++; answer.await() } } }
        runCurrent()
        answer.complete("games")
        assertEquals(listOf("games", "games"), both.map { it.await() })
        assertEquals(1, asked)
    }

    @Test
    fun whenTheOneAskingIsStoppedTheOtherAsksItself() = runTest {
        val asks = SharedAsk<String, String>()
        val first = async { asks.ask("list", { null }) { CompletableDeferred<String>().await() } }
        runCurrent()
        val second = async { asks.ask("list", { null }) { "games" } }
        runCurrent()
        assertFalse(second.isCompleted)
        first.cancelAndJoin()
        assertEquals("games", second.await())
    }

    @Test
    fun aSavedListIsNotAskedForAndAFailureReachesOnlyTheOneAsking() = runTest {
        val asks = SharedAsk<String, String>()
        assertEquals("saved", asks.ask("list", { "saved" }) { error("asked") })
        assertTrue(runCatching { asks.ask("list", { null }) { error("no answer") } }.isFailure)
        assertEquals("games", asks.ask("list", { null }) { "games" })
    }
}
