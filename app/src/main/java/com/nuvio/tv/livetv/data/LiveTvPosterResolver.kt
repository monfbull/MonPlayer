package com.nuvio.tv.livetv.data

import com.nuvio.tv.livetv.model.EpgProgram
import com.nuvio.tv.livetv.model.LiveChannel
import com.nuvio.tv.livetv.ui.LiveTvSearchBridge

/**
 * What a guide title is (a show, a film, sports, a 24/7 channel's filler), worked out from its
 * name, channel and category. MonPlayer has no poster look-ups; only these title rules remain.
 */
object LiveTvPosterResolver {
    /** Whether a program is a movie or a series, and how sure we are. */
    enum class Kind { MOVIE, SERIES }
    /**
     * What kind of title the guide suggests. [strong]: only that kind is searched. Otherwise
     * both are, and [weight] is how much the suggested kind counts when picking between
     * same-named titles (a show on a 24/7 channel counts for a lot more than a guess from length).
     */
    data class TypeHint(val kind: Kind, val strong: Boolean, val weight: Double = 15.0)

    /** What the guide says about the program, used to tell same-named titles apart. */
    data class Clues(
        /** When known (On Demand titles with a TMDB id), the match with this IMDb id wins. */
        val imdbId: String? = null,
        val year: Int? = null,
        val people: List<String> = emptyList(),
        val description: String? = null
    )

    /** Catalogs searched per kind (movies / series) for one title. */
    private const val MAX_CATALOGS = 3
    private val YEAR_PATTERN = Regex("""(19|20)\d{2}""")
    private val NON_WORD_PATTERN = Regex("""[^a-z0-9]+""")

    /** " - ", " – ", " — " or " | " between a show name and an episode title. */
    private val SHOW_EPISODE_SEPARATOR = Regex("""\s+[-–—|]\s+""")

    /**
     * Possible show names hidden in a combined title, best first. "Show - Episode" always
     * counts; "Show: Episode" only for series, because plenty of films use a colon
     * ("Star Wars: A New Hope").
     */
    /** The part before ": " of a series' title ("Show: Episode"), or null. */
    fun colonShowName(title: String, hint: TypeHint?): String? {
        if (hint?.kind != Kind.SERIES) return null
        val cleaned = LiveTvSearchBridge.cleanTitle(title).ifBlank { title.trim() }
        if (!cleaned.contains(": ")) return null
        return cleaned.substringBefore(": ").trim().takeIf { it.length >= 2 }
    }

    fun showNameCandidates(title: String, hint: TypeHint?): List<String> {
        val cleaned = LiveTvSearchBridge.cleanTitle(title).ifBlank { title.trim() }
        val out = LinkedHashSet<String>()
        SHOW_EPISODE_SEPARATOR.split(cleaned).firstOrNull()?.trim()?.let { if (it.length >= 2 && it != cleaned) out += it }
        if (hint?.kind == Kind.SERIES && cleaned.contains(": ")) {
            cleaned.substringBefore(": ").trim().let { if (it.length >= 2) out += it }
        }
        return out.toList()
    }

    /**
     * What to search for in Nuvio ("Find & stream"): for a series with a combined
     * "Show - Episode" title, just the show name, so search finds the show.
     */
    fun searchTitleFor(program: EpgProgram, channel: LiveChannel?): String {
        val hint = typeHint(program, channel)
        if (hint?.kind == Kind.SERIES) showNameCandidates(program.title, hint).firstOrNull()?.let { return it }
        return program.title
    }
    private val movieWords = Regex("""\b(movie|movies|film|films|cinema|feature)\b""", RegexOption.IGNORE_CASE)
    private val seriesWords = Regex(
        """\b(series|sitcom|episode|episodes|soap|soap opera|talk show|reality|news|game show|drama series|comedy series)\b""",
        RegexOption.IGNORE_CASE
    )

    /**
     * Works out movie vs series from the guide: an episode number or the guide's category is a
     * strong signal; failing that, the running time (under about an hour is almost always a
     * series episode, over 80 minutes usually a movie) and the channel's group are weak ones.
     */
    private val TWENTY_FOUR_SEVEN = Regex("""(?i)\b24\s*[/\\|\-x]?\s*7\b""")

    /** Sports networks and leagues, by a channel's or group's name. */
    private val SPORTS_NAME = Regex(
        """(?i)\b(sports?|espn\w*|dazn|bein|eurosport\w*|supersport\w*|sportsnet\w*|tsn\d*|redzone|ppv|nfl|nba|wnba|mlb|nhl|mls|ufc|wwe|aew|pga|lpga|nascar|indycar|motogp|f1|formula\s*1|premier\s*league|la\s*liga|serie\s*a|bundesliga|ligue\s*1|champions\s*league|golf|tennis|cricket|rugby|darts|snooker|boxing|wrestling|racing|motorsports?|acc\s*network|sec\s*network|big\s*ten|pac-?12|fanduel|tvg|willow|arena\s*sport|setanta)\b"""
    )

    /** A category naming a sport ("Football", "Basketball"…) or a sports event. */
    private val SPORT_CATEGORY = Regex(
        """(?i)\b(sports?\s*event|football|soccer|basketball|baseball|hockey|boxing|mma|wrestling|golf|tennis|racing|motorsports?|cricket|rugby|athletics|cycling|volleyball|darts|snooker)\b"""
    )

    /** Categories that mean a regular programme, even on a sports channel. */
    private val SHOW_CATEGORY = Regex(
        """(?i)(non-?event|documentar|docuseries|series|movie|film|talk|magazine|interview|biograph|reality|comedy|drama)"""
    )

    /** "Lakers vs Celtics", "Arsenal v Chelsea", "Bears @ Packers". */
    private val VERSUS = Regex("""(?i)\S\s+(vs\.?|v\.?|@)\s+\S""")
    /** "Bears at Packers" (only counted on sports channels: "Night at the Museum"). */
    private val AT_GAME = Regex("""\S\s+at\s+\S""")

    /** Words in event titles: leagues, sports, and game-day words ("Live", "Highlights"…). */
    private val EVENT_WORDS = Regex(
        """(?i)\b(live|highlights|pre-?game|post-?game|pre-?match|post-?match|countdown|kick-?off|half-?time|game\s*\d+|week\s*\d+|round\s*\d+|qualifying|practice|grand\s*prix|open|championships?|cup|tournament|playoffs?|finals?|semi-?finals?|quarter-?finals?|match|nfl|nba|wnba|mlb|nhl|mls|ncaa|ufc|wwe|aew|pga|lpga|nascar|indycar|motogp|f1|formula\s*1|atp|wta|premier\s*league|la\s*liga|serie\s*a|bundesliga|ligue\s*1|champions\s*league|europa\s*league|super\s*bowl|world\s*series|olympics?|college\s*(football|basketball|baseball|hockey)|football|basketball|baseball|hockey|soccer|boxing|wrestling|racing|golf|tennis|cricket|rugby|darts|snooker)\b"""
    )

    /**
     * Show the channel's logo instead of looking up a poster: a game or other sports event
     * ("Lakers at Celtics", "NFL Live", "UFC 300 Prelims"), or a sports channel with no real
     * listing. Looking those titles up found random films and shows with similar names.
     * Regular programmes on sports channels (documentaries like "SABAN - The Process",
     * talk shows) still get their posters.
     */
    fun isSports(channel: LiveChannel?, program: EpgProgram? = null): Boolean {
        val sportsChannel = channel != null && (SPORTS_NAME.containsMatchIn(channel.name) ||
            SPORTS_NAME.containsMatchIn(channel.group) || SPORTS_NAME.containsMatchIn(channel.tvgName.orEmpty()))
        val title = program?.title?.takeIf { it.isNotBlank() }
        // A sports channel showing nothing in particular: its logo.
        if (title == null || LiveTvRepository.isPlaceholderTitle(title) ||
            (channel != null && isChannelFiller(channel, program))
        ) return sportsChannel
        return isSportsTitle(title, program?.category, sportsChannel)
    }

    /** The same check from a title, its category and whether the channel is a sports one. */
    fun isSportsTitle(title: String, category: String?, sportsChannel: Boolean): Boolean {
        val cat = category.orEmpty()
        if (cat.isNotBlank() && SHOW_CATEGORY.containsMatchIn(cat)) return false // a documentary, a series…
        if (VERSUS.containsMatchIn(title)) return true
        if (cat.isNotBlank() && SPORT_CATEGORY.containsMatchIn(cat)) return true
        val sportsContext = sportsChannel || cat.contains("sport", ignoreCase = true)
        if (sportsContext && AT_GAME.containsMatchIn(title)) return true
        if (sportsContext && EVENT_WORDS.containsMatchIn(title)) return true
        return false
    }

    /** For recordings (they keep the channel's name and the show's title). */
    fun isSportsRecording(channelName: String?, title: String): Boolean =
        isSportsTitle(title, null, channelName != null && SPORTS_NAME.containsMatchIn(channelName))

    /** A 24/7 channel (by its name or its group). */
    fun is247(channel: LiveChannel): Boolean =
        TWENTY_FOUR_SEVEN.containsMatchIn(channel.name) || TWENTY_FOUR_SEVEN.containsMatchIn(channel.group) ||
            // The original names too: the channel name editor ("Add common") removes "24/7"
            // from what's shown, and groups can be renamed. The playlist's own names are kept
            // in the channel's key ("playlist|tvg-id|name"), its group id and its tvg-name.
            TWENTY_FOUR_SEVEN.containsMatchIn(channel.key) || TWENTY_FOUR_SEVEN.containsMatchIn(channel.groupId) ||
            (channel.tvgName?.let { TWENTY_FOUR_SEVEN.containsMatchIn(it) } ?: false)

    private val SHOW_PREFIX = Regex("""(?i)^\s*[A-Z]{2,3}\s*[:|\-]\s*""") // "US: …"
    private val SHOW_NOISE = Regex("""(?i)\b(fhd|uhd|hd|sd|4k|hevc|h265|live|tv|channel|marathon|non\s*-?\s*stop|all\s+episodes)\b""")
    private val SHOW_PUNCT = Regex("""[\[\](){}|:•·\-]+""")
    private val SPACES = Regex("""\s+""")

    /**
     * Words that only say what kind of thing is on (genres, languages, services, "movies",
     * "TV"...), never which show or film. A name made only of these ("Netflix Drama",
     * "24/7 Horror Movies", "Asian Kids Dubbed", "80s Action") has no poster to find:
     * searching it only turned up some random film that happens to be called "Drama".
     * Words that are also big film titles or series (Alien, Halloween, Ghost, Monster,
     * Zombie, Vampire) are left out on purpose, so "24/7 Alien" still finds the films.
     */
    private val GENERIC_WORDS: Set<String> = (
        // Genres and kinds of programme
        "action adventure animation animated anime animes biography biopic biopics comedy comedies crime " +
        "documentary documentaries docs docu doc drama dramas family fantasy history historical horror " +
        "music musical musicals mystery mysteries romance romantic romcom romcoms scifi science fiction " +
        "sport sports thriller thrillers war wars western westerns kids kid children childrens teen teens " +
        "cartoon cartoons toons classic classics cult noir holiday holidays christmas xmas halloween " +
        "martial arts kungfu kung fu disaster disasters superhero superheroes " +
        "spy spies heist psychological suspense slasher slashers indie independent foreign grindhouse " +
        "exploitation bmovie bmovies reality nature wildlife food cooking travel standup sitcom " +
        "sitcoms soap soaps telenovela telenovelas novela novelas shorts truecrime " +
        "faith christian religious inspirational erotic adult mature lgbt lgbtq urban " +
        "spaghetti samurai wuxia paranormal " +
        "supernatural epic epics period costume political legal " +
        "medical police cop cops detective detectives procedural cgi stopmotion " +
        "preschool toddler toddlers educational learning gameshow gameshows quiz " +
        "talk news weather lifestyle fashion diy science tech motorsport motorsports racing " +
        "fishing hunting outdoor outdoors fitness wrestling boxing mma " +
        // Languages, regions and versions
        "asian asia japanese japan chinese china korean korea kdrama kdramas cdrama jdrama indian india " +
        "bollywood tollywood kollywood hindi tamil telugu punjabi pakistani urdu bengali filipino pinoy thai " +
        "vietnamese indonesian malay latino latin latina spanish espanol español mexican french francais " +
        "français german deutsch italian italiano portuguese brazilian turkish arabic arab persian greek russian " +
        "polish dutch nordic scandinavian swedish danish norwegian finnish irish scottish british english " +
        "american african nigerian nollywood caribbean european euro international world global " +
        "dubbed dub dubs subbed sub subs subtitled subtitles multi multisub vostfr vf vo lat castellano " +
        // Services and networks (on their own they name no show)
        "netflix hbo max amazon prime video disney hulu paramount peacock apple showtime starz cinemax epix " +
        "mgm amc fx fxx tnt tbs sky bbc itv plex pluto tubi roku freevee crackle vudu redbox xumo fox abc nbc " +
        "cbs lifetime hallmark syfy ifc sundance tcm britbox acorn shudder crunchyroll funimation mubi " +
        "criterion nickelodeon nick cartoonnetwork boomerang discovery tlc hgtv a&e ae bravo usa " +
        "showmax canal canalplus rtl zdf ard rai mediaset viaplay stan binge foxtel crave cbc " +
        "original originals exclusive exclusives " +
        // Plain describing words
        "movie movies film films cinema cine flix flicks flick series show shows tv television channel " +
        "channels network station stream streaming vod ppv live 24 7 247 hd fhd uhd sd 4k hdr hevc new " +
        "newest latest recent best top greatest hits popular trending favourite favorite favourites " +
        "favorites mix mixed collection collections box office blockbuster blockbusters premiere premieres " +
        "release releases plus vip all nonstop marathon marathons retro golden era " +
        "decade decades oscar oscars award awards winner winners winning acclaimed " +
        "the a an of and n & in on for with us uk ca au en eng"
    ).split(' ').filter { it.isNotBlank() }.toSet()

    private val GENERIC_SPLIT = Regex("""[^\p{L}\p{N}&]+""")
    private val DECADE = Regex("""^(?:19|20)?\d0s$""")      // 80s, 1980s
    private val NUMBER = Regex("""^\d{1,3}$""")              // "Horror 2", "Action 1"

    /** True when [raw] is only genre / language / service words, so there's no title in it. */
    fun isGenericName(raw: String): Boolean {
        val text = showNameOf(raw).lowercase()
            .replace("sci-fi", "scifi").replace("sci fi", "scifi").replace("science fiction", "scifi")
            .replace("kung-fu", "kungfu").replace("b-movie", "bmovie").replace("true crime", "truecrime")
            .replace("rom-com", "romcom").replace("k-drama", "kdrama").replace("stand-up", "standup")
            .replace("stand up", "standup").replace("cartoon network", "cartoonnetwork")
            .replace("martial arts", "martial")
        val words = text.split(GENERIC_SPLIT).filter { it.isNotBlank() }
        if (words.isEmpty()) return true
        return words.all { it in GENERIC_WORDS || it == "martial" || DECADE.matches(it) || NUMBER.matches(it) }
    }

    /** "US: 24/7 South Park HD" -> "South Park" (what a 24/7 channel plays). */
    fun showNameOf(raw: String): String =
        com.nuvio.tv.livetv.ui.LiveTvSearchBridge.withoutSmallMarks(raw).replace(TWENTY_FOUR_SEVEN, " ")
            .replace(SHOW_PREFIX, " ")
            .replace(SHOW_NOISE, " ")
            .replace(SHOW_PUNCT, " ")
            .replace(SPACES, " ")
            .trim()

    /**
     * True when a 24/7 channel's listing is really just the channel itself: no guide at all,
     * a placeholder, one long block named after the channel ("24/7 South Park" all day), or a
     * block of many hours. Then the channel's show (by its name) is what's on.
     */
    fun isChannelFiller(channel: LiveChannel, program: EpgProgram?): Boolean {
        if (!is247(channel)) return false
        if (program == null || LiveTvRepository.isPlaceholderTitle(program.title)) return true
        if (TWENTY_FOUR_SEVEN.containsMatchIn(program.title)) return true
        val t = LiveTvRepository.normalize(showNameOf(program.title))
        val c = LiveTvRepository.normalize(showNameOf(channel.name))
        if (t.isEmpty() || c.isEmpty()) return true
        if (t == c || (t.length >= 4 && c.contains(t)) || (c.length >= 4 && t.contains(c))) return true
        return program.stopMs - program.startMs >= 6 * 60 * 60_000L
    }

    /** How much "it's a show" counts on 24/7 channels (enough to beat obscure same-named films). */
    const val SHOW_247_WEIGHT = 80.0

    fun typeHint(program: EpgProgram?, channel: LiveChannel?): TypeHint? {
        if (program == null) return null
        if (!program.episode.isNullOrBlank()) return TypeHint(Kind.SERIES, strong = true)
        // 24/7 channels nearly always play a TV show around the clock, in blocks of any
        // length: lean strongly to shows, whatever the block length suggests.
        if (channel != null && is247(channel)) return TypeHint(Kind.SERIES, strong = false, weight = SHOW_247_WEIGHT)
        program.category?.let { cat ->
            if (movieWords.containsMatchIn(cat)) return TypeHint(Kind.MOVIE, strong = true)
            if (seriesWords.containsMatchIn(cat)) return TypeHint(Kind.SERIES, strong = true)
        }
        val minutes = (program.stopMs - program.startMs) / 60_000
        channel?.group?.let { g ->
            if (movieWords.containsMatchIn(g) && minutes >= 75) return TypeHint(Kind.MOVIE, strong = false)
        }
        return when {
            minutes in 1..65 -> TypeHint(Kind.SERIES, strong = false)
            minutes >= 80 -> TypeHint(Kind.MOVIE, strong = false)
            else -> null
        }
    }

}
