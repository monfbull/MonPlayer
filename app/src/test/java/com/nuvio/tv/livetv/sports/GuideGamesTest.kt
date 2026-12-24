package com.nuvio.tv.livetv.sports

import com.nuvio.tv.livetv.model.EpgProgram
import com.nuvio.tv.livetv.model.SUB_TITLE_MARK
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GuideGamesTest {
    private val now = 1_800_000_000_000L
    private val minute = 60_000L
    private val nfl = "football/nfl"
    private val college = "football/college-football"

    private fun game(
        away: Pair<String, String>, home: Pair<String, String>, league: String = nfl, at: Long = now,
        score: String? = null, state: GameState = GameState.PRE, timed: Boolean = true
    ): SportsEvent {
        fun side(t: Pair<String, String>, home: Boolean): Side {
            val (city, nick) = t
            val school = league == college
            return Side(
                TeamInfo(league, "$city $nick", if (school) city else nick, "$city $nick", nick.take(3), city, null, null, "logo/$nick", record = score),
                score, null, false, home
            )
        }
        return SportsEvent("$away-$home-$at", league, at, timed, state, "", null, null, side(away, false), side(home, true))
    }

    private val bears = "Chicago" to "Bears"
    private val lions = "Detroit" to "Lions"
    private val giants = "New York" to "Giants"
    private val cowboys = "Dallas" to "Cowboys"

    private fun guide(vararg events: SportsEvent) = GuideGames(GuideGames.from(events.toList(), now))
    private fun show(title: String, about: String? = null, start: Long = now, minutes: Long = 180) =
        EpgProgram(start, start + minutes * minute, title, description = about)

    @Test
    fun `a listing naming both teams gets the short name and both teams`() {
        val g = guide(game(bears, lions), game(giants, cowboys))
        listOf("NFL Football: Chicago Bears at Detroit Lions (Week 16)", "LIVE: Bears @ Lions", "NFL: Detroit Lions vs. Chicago Bears",
            "NFL: Chicago at Detroit").forEach {
            val found = g.gameFor(show(it))
            assertEquals(it, "Bears @ Lions", found?.title)
            assertEquals("logo/Bears" to "logo/Lions", found?.first?.logo to found?.second?.logo)
        }
    }

    @Test
    fun `soccer puts the home team first`() {
        val epl = "soccer/eng.1"
        val g = guide(game("Chelsea" to "Chelsea", "Arsenal" to "Arsenal", epl))
        assertEquals("Arsenal v Chelsea", g.gameFor(show("Premier League Soccer: Arsenal vs Chelsea"))?.title)
        assertNull("the women's match", g.gameFor(show("Arsenal Women v Chelsea Women")))
    }

    @Test
    fun `the match-up in the episode title counts`() {
        val g = guide(game(bears, lions))
        assertEquals("Bears @ Lions", g.gameFor(show("NFL Football", "${SUB_TITLE_MARK}Chicago Bears at Detroit Lions\nWeek 16."))?.title)
    }

    @Test
    fun `a description names the game only under a plain sport title`() {
        val g = guide(game(bears, lions), game(giants, cowboys))
        val about = "The Bears visit the Lions."
        assertEquals("Bears @ Lions", g.gameFor(show("NFL Football", about))?.title)
        assertEquals("Bears @ Lions", g.gameFor(show("Sunday Night Football", about))?.title)
        assertNull(g.gameFor(show("SportsCenter", about)))
        assertNull("two games", g.gameFor(show("NFL Football", "The Bears visit the Lions, or the Giants visit the Cowboys.")))
        assertTrue(g.needsDetails(show("NFL Football")))
        assertFalse(g.needsDetails(show("NFL Football", about)))
        assertFalse(g.needsDetails(show("SportsCenter")))
        assertFalse(g.needsDetails(show("Saturday Night")))
    }

    @Test
    fun `replays, studio shows and other times keep the guide's title`() {
        val g = guide(game(bears, lions))
        listOf("Replay: Bears at Lions", "Bears at Lions Highlights", "Bears at Lions Postgame", "Bears vs Lions Preview").forEach {
            assertNull(it, g.gameFor(show(it)))
        }
        assertNull("an old game", g.gameFor(show("Bears at Lions", start = now - 24 * 60 * minute)))
        assertNull("ends before the game", g.gameFor(show("Bears at Lions", start = now - 60 * minute, minutes = 60)))
        assertNull("one team", g.gameFor(show("Inside the Bears")))
    }

    @Test
    fun `a school isn't another one that shares its name`() {
        val small = game("Michigan" to "Wolverines", "Ohio" to "Bobcats", college)
        val big = game("Michigan State" to "Spartans", "Ohio State" to "Buckeyes", college)
        val title = "College Football: Michigan State at Ohio State"
        assertNull(guide(small).gameFor(show(title)))
        assertEquals("Michigan State @ Ohio State", guide(small, big).gameFor(show(title))?.title)
        assertEquals("Michigan @ Ohio", guide(small, big).gameFor(show("College Football: Michigan at Ohio"))?.title)
    }

    @Test
    fun `a new score changes nothing for the guide`() {
        val before = GuideGames.from(listOf(game(bears, lions)), now)
        assertEquals(before, GuideGames.from(listOf(game(bears, lions, score = "7", state = GameState.LIVE)), now + 5 * minute))
        assertTrue(GuideGames.from(listOf(game(bears, lions, timed = false), game(bears, lions, state = GameState.OFF)), now).isEmpty())
    }

    private fun channel(key: String) = com.nuvio.tv.livetv.model.LiveChannel(key = key, sourceId = "s", sourceName = "s", name = key, url = "u",
        tvgId = null, tvgName = null, logo = null, groupId = "g", group = "g", number = 1)

    @Test
    fun `a bowl listed under its own name uses the game Sports matched`() {
        val bowl = "College Football: Sponsor Example Bowl"
        val game = game("Texas" to "Longhorns", "Ohio" to "Bobcats", college)
        val other = game("Iowa" to "Hawkeyes", "Utah" to "Utes", college)
        fun match(score: Int, how: String = "Guide: $bowl", program: EpgProgram? = null) =
            ChannelMatch(channel("espn"), score, how, program, null, false, bowl)
        fun guide(matches: Map<String, List<ChannelMatch>>) =
            GuideGames(GuideGames.from(listOf(game, other), now), GuideGames.listings(matches))

        val sure = guide(mapOf(game.id to listOf(match(90))))
        assertNull("not from the title", sure.gameFor(show(bowl)))
        assertEquals("Texas @ Ohio", sure.gameFor(show(bowl), "espn")?.title)
        assertNull("another channel", sure.gameFor(show(bowl), "fox"))
        assertNull("another show", sure.gameFor(show("Another Bowl"), "espn"))
        assertNull("a later replay", sure.gameFor(show(bowl, start = now + 5 * 60 * minute), "espn"))
        assertEquals("Texas @ Ohio", guide(mapOf(game.id to listOf(match(90, program = show(bowl))))).gameFor(show(bowl), "espn")?.title)
        assertNull("only a maybe", guide(mapOf(game.id to listOf(match(70)))).gameFor(show(bowl), "espn"))
        assertNull("matched by network, not by the listing", guide(mapOf(game.id to listOf(match(90, "Channel name")))).gameFor(show(bowl), "espn"))
        assertNull("two games", guide(mapOf(game.id to listOf(match(90)), other.id to listOf(match(90)))).gameFor(show(bowl), "espn"))
    }
}
