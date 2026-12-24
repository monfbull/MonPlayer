package com.nuvio.tv.livetv.sports

/**
 * Saved games can outlive the moment they were saved in. A team's schedule saved at halftime
 * keeps saying "LIVE" (and a game saved before kick-off keeps saying "to come") until that file is
 * fetched again, and nothing in the saved copy knows that days have passed. These helpers use
 * the clock to spot such copies, so Sports never shows a game as live that started long ago.
 */
internal object SportsStale {
    private const val HOUR = 3_600_000L
    private const val STARTED = "Started"
    private const val ENDED = "Ended"
    /** Past its usual length by this much before a game counts as over: most run a little late. */
    private const val OVERRUN_MS = 30 * 60_000L
    /** A feed asked this recently knows better than the clock (a delayed start, overtime). */
    private const val TRUST_MS = 15 * 60_000L

    /**
     * What a head-to-head game's saved state should be by the clock: started once its start time
     * has passed, ended once it is well past its usual length. Null: leave it as it is.
     * [checkedAt] is when its scores were last asked for (0: not known).
     */
    fun clockState(ev: SportsEvent, now: Long, checkedAt: Long): GameState? {
        if (!ev.hasTime || ev.sides.size != 2 || now < ev.startMs) return null
        if (ev.state != GameState.PRE && ev.state != GameState.LIVE) return null
        if (checkedAt >= ev.startMs && now - checkedAt < TRUST_MS) return null
        // A Test match runs for days: its usual length says nothing.
        val timeless = ev.endMs == null && SportsCatalog.league(ev.leagueId)?.sport == Sport.CRICKET
        val state = if (!timeless && now >= endEstimate(ev) + OVERRUN_MS) GameState.POST else GameState.LIVE
        return state.takeIf { it != ev.state }
    }

    /** [ev] moved on to [state] by the clock. No score: the saved one, if any, is out of date. */
    fun moved(ev: SportsEvent, state: GameState): SportsEvent = ev.copy(
        state = state,
        status = if (state == GameState.POST) ENDED else STARTED,
        progress = null,
        situation = null,
        away = ev.away?.copy(score = null, winner = false, onOffense = false),
        home = ev.home?.copy(score = null, winner = false, onOffense = false)
    )

    /** Its state came from the clock, not from a scoreboard. */
    fun byClock(ev: SportsEvent): Boolean = !ev.hasScore && ev.sides.size == 2 &&
        (ev.state == GameState.LIVE && ev.status == STARTED || ev.state == GameState.POST && ev.status == ENDED)

    /**
     * The longest a game of this sport can plausibly stay live from its start, with room for
     * overtime, weather and other delays. Anything live for longer than this is a saved copy
     * that was never refreshed.
     */
    fun maxLiveMs(sport: Sport?): Long = when (sport) {
        Sport.CRICKET -> 6 * 24 * HOUR // a Test match runs for days
        Sport.AMERICAN_FOOTBALL -> 7 * HOUR
        Sport.BASEBALL -> 9 * HOUR
        Sport.BASKETBALL, Sport.HOCKEY -> 6 * HOUR
        Sport.FOOTBALL, Sport.RUGBY, Sport.HANDBALL -> 5 * HOUR
        else -> 12 * HOUR
    }

    /** A head-to-head game still marked live long after it could have been on. */
    fun isStaleLive(ev: SportsEvent, now: Long): Boolean {
        if (ev.state != GameState.LIVE || !ev.hasTime) return false
        ev.endMs?.let { return now > it + 3 * HOUR }
        // Tournaments, races and shows run for days: only two-sided games are judged by length.
        if (ev.sides.size != 2) return false
        return now - ev.startMs > maxLiveMs(SportsCatalog.league(ev.leagueId)?.sport)
    }

    /** A head-to-head game that should have started hours ago but is still "to come". */
    fun isStalePre(ev: SportsEvent, now: Long): Boolean =
        ev.state == GameState.PRE && ev.hasTime && ev.sides.size == 2 && now - ev.startMs > 6 * HOUR

    /** A saved copy that is out of date and needs fetching again. */
    fun isStale(ev: SportsEvent, now: Long): Boolean = isStaleLive(ev, now) || isStalePre(ev, now)

    /**
     * The game as it can honestly be shown now: a stale live game is over (its last saved score may
     * be a halftime score, so no score is shown until a fresh copy arrives).
     */
    fun fix(ev: SportsEvent, now: Long): SportsEvent =
        if (!isStaleLive(ev, now)) ev
        else moved(ev, GameState.POST)

    /** [fix] for a list; the same list back when nothing needed it (the usual case). */
    fun fixAll(list: List<SportsEvent>, now: Long): List<SportsEvent> {
        if (list.none { isStaleLive(it, now) }) return list
        return list.map { fix(it, now) }
    }

    /**
     * Games from saved schedules (not from today's scoreboard): the ones still "to come" long
     * after they started are dropped (the scoreboard has the real result for recent days), and
     * live ones that are over are shown as ended.
     */
    fun fixSaved(list: List<SportsEvent>, now: Long): List<SportsEvent> =
        fixAll(list.filterNot { isStalePre(it, now) }, now)

    /** How old something is, in words: "12 min", "3 h", "2 days". */
    fun ageText(ms: Long): String {
        val minutes = ms / 60_000L
        return when {
            minutes < 60 -> "$minutes min"
            minutes < 48 * 60 -> "${minutes / 60} h"
            else -> "${minutes / (24 * 60)} days"
        }
    }
}

/**
 * Applies [SportsStale.clockState] to a list of games. The same copies (and the same list) come
 * back until a game's state moves, so nothing downstream runs again every minute.
 */
internal class SportsClock {
    private var copies = java.util.IdentityHashMap<SportsEvent, SportsEvent>()
    private var last: List<SportsEvent>? = null

    fun one(ev: SportsEvent, now: Long, checkedAt: Long): SportsEvent {
        val state = SportsStale.clockState(ev, now, checkedAt) ?: return ev
        copies[ev]?.takeIf { it.state == state }?.let { return it }
        return SportsStale.moved(ev, state).also { copies[ev] = it }
    }

    fun all(list: List<SportsEvent>, now: Long, checkedAt: (SportsEvent) -> Long): List<SportsEvent> {
        val out = list.map { one(it, now, if (now < it.startMs) 0L else checkedAt(it)) }
        if (copies.isNotEmpty()) {
            val keep = java.util.IdentityHashMap<SportsEvent, SportsEvent>()
            list.forEach { ev -> copies[ev]?.let { keep[ev] = it } }
            copies = keep
        }
        fun same(other: List<SportsEvent>) = other.size == out.size && other.indices.all { other[it] === out[it] }
        val kept = last?.takeIf(::same) ?: if (same(list)) list else out
        last = kept
        return kept
    }
}
