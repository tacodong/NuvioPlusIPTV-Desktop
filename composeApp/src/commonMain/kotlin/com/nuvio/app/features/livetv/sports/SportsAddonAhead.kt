package com.nuvio.app.features.livetv.sports

/**
 * Which games your sports add-ons are asked about before their page is opened, so their streams
 * are already there when it is. An add-on takes seconds to look for a game's streams, so only a
 * few likely games are asked for: your own that are on (or about to be), and one you point at.
 */
internal object SportsAddonAhead {
    /** A look this recent is as good as a new one: opening the game doesn't ask again. */
    const val FRESH_MS = 60_000L
    /** Your own games are asked for again this often while Sports is open. */
    const val AGAIN_MS = 5 * 60_000L
    /** Pointing at a card this long counts (not passing over it). */
    const val POINTED_MS = 250L
    /** How many games are looked for at once. */
    const val AT_ONCE = 2
    private const val MAX_GAMES = 4
    private const val BEFORE_START = 15 * 60_000L

    /** Streams appear around the start: games further off, and finished ones, aren't asked for early. */
    fun worthIt(ev: SportsEvent, now: Long): Boolean = when (ev.state) {
        GameState.LIVE -> true
        GameState.PRE -> ev.hasTime && ev.startMs - now <= BEFORE_START
        else -> false
    }

    /** Whether it's [every] ms since the last look ([at], null: never). A clock set back counts as due. */
    fun due(at: Long?, now: Long, every: Long): Boolean = at == null || now - at !in 0 until every

    /**
     * Your games to ask for now: live ones first, then the soonest. The same few keep their
     * places while they're on, so a busy day never works its way through every game.
     */
    fun pick(events: List<SportsEvent>, now: Long, mine: (SportsEvent) -> Boolean, lookedAt: (SportsEvent) -> Long?): List<SportsEvent> =
        events.filter { worthIt(it, now) && mine(it) }
            .distinctBy { it.id }
            .sortedWith(compareBy({ it.state != GameState.LIVE }, { it.startMs }, { it.id }))
            .take(MAX_GAMES)
            .filter { due(lookedAt(it), now, AGAIN_MS) }
}
