package com.nuvio.tv.livetv.sports

import com.nuvio.tv.livetv.data.boundedCache
import com.nuvio.tv.livetv.model.ChannelPlacement
import com.nuvio.tv.livetv.model.EpgProgram
import com.nuvio.tv.livetv.model.descriptionText
import com.nuvio.tv.livetv.model.subTitle
import com.nuvio.tv.livetv.sports.SportsCatalog.hasWord
import com.nuvio.tv.livetv.sports.SportsCatalog.norm

/** A game as the guide shows it: "Bears @ Lions", with the two teams in that order for their logos. */
internal data class GuideGame(
    val eventId: String,
    val leagueId: String,
    val startMs: Long,
    /** "@", or "v" where the home team comes first. */
    val between: String,
    val first: TeamInfo,
    val second: TeamInfo
) {
    val title: String get() = "${first.name} $between ${second.name}"
}

/**
 * Tells which game a show in the guide is, so the guide can call it "Bears @ Lions" instead of
 * "NFL Football: Chicago Bears at Detroit Lions (Week 16)". Only when the listing names both
 * teams and is on at the game's time: anything less sure keeps the guide's own title. Replays,
 * highlights and studio shows keep theirs too.
 *
 * A listing the Sports page is sure about ([listed], see [listings]) counts too: it has read the
 * full details, so it knows a bowl listed under its own name.
 *
 * Reads the listing's text only (no database, no requests), and remembers each answer, so rows
 * can ask while they are drawn.
 */
internal class GuideGames(games: List<GuideGame>, private val listed: Map<String, Map<String, Set<String>>> = emptyMap()) {
    private class Entry(
        val game: GuideGame, val school: Boolean, val women: Boolean, val leagueText: String, val leagueWords: List<String>,
        val a: List<String>, val aWeak: List<String>, val b: List<String>, val bWeak: List<String>
    )

    /** How a show named a game: the words it used for each team. */
    private class Hit(val entry: Entry, val tier: Int, val a: String, val b: String)

    private data class Key(val title: String, val description: String?, val startMs: Long, val stopMs: Long)
    private class Answer(val game: GuideGame?)

    private val byWord = HashMap<String, MutableList<Entry>>()
    private val plainWords = HashSet(PLAIN_WORDS)
    private val sportWords = HashSet(SPORT_NAMES)
    private val answers = boundedCache<Key, Answer>(2_000)
    private val byId = if (listed.isEmpty()) emptyMap() else games.associateBy { it.eventId }

    init {
        for (g in games) {
            val league = SportsCatalog.league(g.leagueId) ?: continue
            val (a, aw) = SportsCatalog.teamNames(g.first, league)
            val (b, bw) = SportsCatalog.teamNames(g.second, league)
            val leagueWords = league.guideWords.map { norm(it).trim() }.filter { it.length >= 2 }
            leagueWords.forEach { sportWords += it.split(' ') }
            val leagueText = norm(league.name + " " + league.guideWords.joinToString(" ") + " " + g.first.fullName + " " + g.second.fullName)
            val entry = Entry(
                g, league.schoolNames, league.women || WOMEN.any { hasWord(leagueText, it) }, leagueText, leagueWords,
                a.byLength(), aw.byLength(), b.byLength(), bw.byLength()
            )
            // Both teams have to be named, so looking one of them up is enough.
            (a + aw).mapTo(HashSet()) { it.substringBefore(' ') }.forEach { byWord.getOrPut(it) { ArrayList() } += entry }
        }
        sportWords -= PLAIN_WORDS
        plainWords += sportWords
    }

    val isEmpty: Boolean get() = byWord.isEmpty()

    fun gameFor(p: EpgProgram): GuideGame? {
        if (isEmpty) return null
        return answers.getOrPut(Key(p.title, p.description, p.startMs, p.stopMs)) { Answer(find(p)) }.game
    }

    /** [gameFor], or the game Sports matched this show to on [channelKey]. */
    fun gameFor(p: EpgProgram, channelKey: String): GuideGame? = gameFor(p) ?: matchedBySports(p, channelKey)

    private fun matchedBySports(p: EpgProgram, channelKey: String): GuideGame? {
        val ids = listed[ChannelPlacement.baseKeyOf(channelKey)]?.get(p.title) ?: return null
        // The same title can be on again later (a replay): only the show on at the game's time.
        val game = ids.mapNotNull { byId[it] }.filter { onAt(p, it.startMs) }.singleOrNull() ?: return null
        val title = norm(SportsMatcher.cleanTitle(p.title))
        return game.takeUnless { SportsCatalog.NOT_LIVE_WORDS.any { hasWord(title, it) } || STUDIO_WORDS.any { hasWord(title, it) } }
    }

    /**
     * The title only says the sport ("MLB Baseball"): the teams, if they're given at all, are in
     * the description, which the guide's rows don't have. Worth fetching that show's details.
     */
    fun needsDetails(p: EpgProgram): Boolean =
        !isEmpty && p.description == null && isPlainSportTitle(norm(SportsMatcher.cleanTitle(p.title)))

    private fun isPlainSportTitle(title: String): Boolean {
        val words = title.trim().split(' ')
        return words.any { it in sportWords } && words.all { it in plainWords }
    }

    private fun find(p: EpgProgram): GuideGame? {
        val title = norm(SportsMatcher.cleanTitle(p.title))
        val named = p.subTitle?.let { norm(p.title + " " + it) } ?: title
        if (SportsCatalog.NOT_LIVE_WORDS.any { hasWord(named, it) } || STUDIO_WORDS.any { hasWord(named, it) }) return null
        if (hasWord(norm(p.category.orEmpty()), "sports non event")) return null
        choose(hits(named, p, weakToo = true))?.let { return it }
        // "NFL Football", with the teams only in the description. Not for any other title: a
        // news or talk show's description often names a game too.
        val about = p.descriptionText?.takeIf { it.isNotBlank() } ?: return null
        if (!isPlainSportTitle(title)) return null
        val text = norm(about)
        if (SportsCatalog.NOT_LIVE_WORDS.any { hasWord(text, it) }) return null
        return choose(hits(text, p, weakToo = false))
    }

    private fun hits(text: String, p: EpgProgram, weakToo: Boolean): List<Hit> {
        val near = LinkedHashSet<Entry>()
        for (word in text.trim().split(' ')) byWord[word]?.forEach { if (onAt(p, it.game.startMs)) near += it }
        if (near.isEmpty()) return emptyList()
        val women = WOMEN.any { hasWord(text, it) }
        val youth = YOUTH.filter { hasWord(text, it) }
        val versus = MATCHUP.containsMatchIn(text)
        return near.mapNotNull { e ->
            // "Arsenal Women v Chelsea Women" isn't the men's game, nor "England U21" the seniors'.
            if (women && !e.women || youth.any { !hasWord(e.leagueText, it) }) return@mapNotNull null
            val a = named(text, e.a, e.school)
            val b = named(text, e.b, e.school)
            if (a != null && b != null) return@mapNotNull Hit(e, 3, a, b)
            if (!weakToo) return@mapNotNull null
            val aw = a ?: named(text, e.aWeak, e.school) ?: return@mapNotNull null
            val bw = b ?: named(text, e.bWeak, e.school) ?: return@mapNotNull null
            when {
                aw == bw -> null
                a != null || b != null -> Hit(e, 2, aw, bw)
                // Two cities ("NFL: Chicago at Detroit") could be any sport: the league has to be named.
                versus && e.leagueWords.any { hasWord(text, it) } -> Hit(e, 1, aw, bw)
                else -> null
            }
        }
    }

    /** The game, or null when the text names more than one ("Cubs at Cardinals or Mets at Braves"). */
    private fun choose(hits: List<Hit>): GuideGame? {
        val tier = hits.maxOfOrNull { it.tier } ?: return null
        val top = hits.filter { it.tier == tier }
        val best = top.maxByOrNull { it.a.length + it.b.length } ?: return null
        fun partOfBest(name: String) = hasWord(" ${best.a} ", name) || hasWord(" ${best.b} ", name)
        if (top.any { !partOfBest(it.a) || !partOfBest(it.b) }) return null
        return best.entry.game
    }

    companion object {
        private const val MINUTE = 60_000L
        private const val HOUR = 60 * MINUTE
        private const val DAY = 24 * HOUR

        /**
         * The games the guide can show, from half a day ago to three days ahead. Without scores
         * and records: a new score must not make the guide work its titles out again.
         */
        fun from(events: List<SportsEvent>, now: Long): List<GuideGame> {
            val hour = now - Math.floorMod(now, HOUR)
            val span = (hour - 12 * HOUR)..(hour + 3 * DAY)
            return events.mapNotNull { ev ->
                if (!ev.hasTime || ev.startMs !in span || ev.state == GameState.OFF) return@mapNotNull null
                val sport = SportsCatalog.league(ev.leagueId)?.sport ?: return@mapNotNull null
                val sides = ev.ordered(sport)
                if (sides.size != 2) return@mapNotNull null
                val (one, two) = sides.map { it.team.copy(record = null) }
                GuideGame(ev.id, ev.leagueId, ev.startMs, if (sport.homeFirst) "v" else "@", one, two)
            }.sortedWith(compareBy({ it.startMs }, { it.eventId }))
        }

        /**
         * The guide shows Sports is sure are a game: channel -> the show's title -> event ids. By
         * title, since matches saved from last time don't keep the show's times.
         */
        fun listings(matches: Map<String, List<ChannelMatch>>): Map<String, Map<String, Set<String>>> {
            val out = HashMap<String, HashMap<String, HashSet<String>>>()
            for ((id, list) in matches) for (m in list) {
                if (!m.sure || !m.how.startsWith("Guide: ")) continue
                val title = m.program?.title ?: m.cachedGuideTitle ?: continue
                out.getOrPut(ChannelPlacement.baseKeyOf(m.channel.key)) { HashMap() }.getOrPut(title) { HashSet() } += id
            }
            return out
        }

        /** The show is on at the game's time (the times [SportsMatcher] calls usual). */
        private fun onAt(p: EpgProgram, start: Long) =
            p.startMs in (start - 100 * MINUTE)..(start + 60 * MINUTE) && p.stopMs >= start + 15 * MINUTE

        private fun List<String>.byLength() = sortedByDescending { it.length }

        /** The longest of [names] in [text]. Schools: "Michigan" isn't named by "Michigan State" or "Western Michigan". */
        private fun named(text: String, names: List<String>, school: Boolean): String? = names.firstOrNull { name ->
            if (!school) return@firstOrNull hasWord(text, name)
            var at = text.indexOf(" $name ")
            while (at >= 0) {
                val before = text.substring(0, at).substringAfterLast(' ')
                val after = text.substring(at + name.length + 2).substringBefore(' ')
                if (before !in SCHOOL_BEFORE && after !in SCHOOL_AFTER) return@firstOrNull true
                at = text.indexOf(" $name ", at + 1)
            }
            false
        }

        private val SCHOOL_BEFORE = setOf("north", "south", "east", "west", "northern", "southern", "eastern", "western", "central", "middle")
        private val SCHOOL_AFTER = setOf("state", "st", "tech", "southern", "christian", "international", "atlantic", "a", "am")
        private val MATCHUP = Regex("""\s(?:at|vs|v|versus)\s""")
        private val WOMEN = listOf("women", "womens", "women s", "ladies", "wnba", "nwsl", "wsl", "ncaaw")
        private val YOUTH = listOf("u17", "u18", "u19", "u20", "u21", "u23", "youth", "reserves", "academy")
        private val STUDIO_WORDS = listOf(
            "pregame", "pre game", "postgame", "post game", "pre match", "post match", "preview", "countdown",
            "press conference", "tailgate", "watchalong", "kickoff show", "halftime show"
        )
        private val SPORT_NAMES = setOf(
            "football", "basketball", "hockey", "baseball", "soccer", "rugby", "cricket", "lacrosse", "volleyball",
            "handball", "nfl", "nba", "wnba", "nhl", "mlb", "mls", "ncaa", "ncaaf", "ncaam", "ncaaw"
        )
        /** Words a plain "Sunday Night Football on NBC" is made of besides the sport. */
        private val PLAIN_WORDS = setOf(
            "monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday", "night", "afternoon", "game",
            "of", "the", "week", "on", "a", "s", "big", "noon", "college", "women", "womens", "men", "mens", "regular",
            "season", "preseason", "playoffs", "playoff", "fox", "cbs", "nbc", "abc", "espn", "tnt", "tbs", "prime", "video", "peacock"
        )

        /** No games known. (Last: it is built with the word lists above.) */
        val NONE = GuideGames(emptyList())
    }
}
