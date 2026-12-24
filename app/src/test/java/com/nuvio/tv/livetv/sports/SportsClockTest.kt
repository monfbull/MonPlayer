package com.nuvio.tv.livetv.sports

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class SportsClockTest {
    private val minute = 60_000L
    private val hour = 60 * minute
    private val start = 1_800_000_000_000L

    private fun game(state: GameState = GameState.PRE, score: String? = null, league: String = "football/nfl", timed: Boolean = true): SportsEvent {
        fun side(n: String, home: Boolean) = Side(TeamInfo(league, n, n, n, n.take(3), n, null, null, null), score, null, false, home)
        return SportsEvent("g", league, start, timed, state, "A at B", null, null, side("Aaa", false), side("Bbb", true))
    }

    @Test
    fun `a game saved before it started moves on with the clock`() {
        val saved = start - hour
        assertNull(SportsStale.clockState(game(), start - minute, saved))
        assertEquals(GameState.LIVE, SportsStale.clockState(game(), start + minute, saved))
        assertEquals(GameState.LIVE, SportsStale.clockState(game(), start + 3 * hour, saved))
        assertEquals(GameState.POST, SportsStale.clockState(game(), start + 4 * hour, saved))
    }

    @Test
    fun `a score saved mid-game isn't shown once the game must be over`() {
        val live = game(GameState.LIVE, "14")
        assertNull(SportsStale.clockState(live, start + 2 * hour, start + hour))
        val over = SportsClock().one(live, start + 5 * hour, start + hour)
        assertEquals(GameState.POST, over.state)
        assertFalse(over.hasScore)
        assertTrue(SportsStale.byClock(over))
    }

    @Test
    fun `a feed asked since the start is believed for a while`() {
        val now = start + 40 * minute
        assertNull("delayed", SportsStale.clockState(game(), now, now - 5 * minute))
        assertEquals(GameState.LIVE, SportsStale.clockState(game(), now, now - 30 * minute))
        assertNull("overtime", SportsStale.clockState(game(GameState.LIVE, "20"), start + 4 * hour, start + 4 * hour - minute))
    }

    @Test
    fun `finished, postponed, date-only and Test matches are left alone`() {
        val now = start + 5 * hour
        assertNull(SportsStale.clockState(game(GameState.POST, "3"), now, 0))
        assertNull(SportsStale.clockState(game(GameState.OFF), now, 0))
        assertNull(SportsStale.clockState(game(timed = false), now, 0))
        val cricket = SportsCatalog.leagues.first { it.sport == Sport.CRICKET }.id
        assertNull(SportsStale.clockState(game(GameState.LIVE, "200", cricket), start + 30 * hour, 0))
    }

    @Test
    fun `nothing changes until a game moves`() {
        val clock = SportsClock()
        val list = listOf(game())
        assertSame(list, clock.all(list, start - minute) { 0 })
        val started = clock.all(list, start + minute) { 0 }
        assertEquals(GameState.LIVE, started[0].state)
        assertSame(started, clock.all(list, start + 2 * minute) { 0 })
        assertEquals(GameState.POST, clock.all(list, start + 6 * hour) { 0 }[0].state)
        assertSame("the feed knows better", list, clock.all(list, start + 6 * hour) { start + 6 * hour })
    }

    @Test
    fun `the first real score isn't held back behind the clock's guess`() {
        val delay = SportsScoreDelay()
        val now = start + hour
        delay.apply(listOf(SportsStale.moved(game(), GameState.LIVE)), 60_000L, now)
        val real = game(GameState.LIVE, "7")
        assertTrue(delay.apply(listOf(real), 60_000L, now + 1_000)[0].hasScore)
        val held = delay.apply(listOf(game(GameState.LIVE, "14")), 60_000L, now + 2_000)[0]
        assertEquals("real scores are still held", "7", held.home?.score)
    }
}
