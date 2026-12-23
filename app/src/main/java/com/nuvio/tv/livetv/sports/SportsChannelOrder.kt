package com.nuvio.tv.livetv.sports

import com.nuvio.tv.livetv.model.LiveChannel
import java.util.Locale

/**
 * How a game's channels are put in order, shared by the matcher (the channel Sports tunes by
 * itself) and the game page (the list you see), so both agree:
 *
 *  1. channels you picked yourself;
 *  2. channels in another language than the TV's go to the bottom;
 *  3. picture size, by tier (4K, FHD, HD, SD, not stated);
 *  4. inside a tier, the network's own feed before local stations of it.
 *
 * A US broadcast network (ABC, CBS, NBC, FOX, The CW) is carried by one national feed and by a
 * station in every city, all showing the same game. The stations are told apart by name only: no
 * list of them is kept.
 */
internal object SportsChannelOrder {
    /** Local stations shown for a game before the rest fold under "+ N more local stations". */
    const val LOCALS_SHOWN = 3

    /** 4 = 4K, 3 = FHD, 2 = HD, 1 = SD, 0 = not stated. The same steps as the row's badge. */
    fun tier(height: Int): Int = when {
        height >= 1800 -> 4
        height >= 900 -> 3
        height >= 650 -> 2
        height > 0 -> 1
        else -> 0
    }

    private val BROADCAST = setOf("abc", "cbs", "nbc", "fox", "cw")

    /** After a network's name these make it another channel altogether (FOX Sports, NBC News), not a station. */
    private val OTHER_CHANNEL = setOf(
        "sports", "sport", "news", "business", "deportes", "soccer", "weather", "soul", "nation", "golf", "kids",
        "family", "life", "movies", "cricket", "footy", "league", "crime", "comedy", "classics", "me", "one", "now",
        "universo", "docs", "showcase", "arena", "action", "spark", "college", "plus", "olympics", "nfl", "nba",
        "mlb", "nhl", "ppv", "event", "events", "premium", "extra", "seed"
    )

    /** Words that say which feed or copy of the network it is, not which city's station. */
    private val FEED_WORDS = setOf(
        "us", "usa", "na", "ca", "uk", "east", "west", "eastern", "western", "pacific", "central", "mountain", "coast",
        "national", "network", "tv", "channel", "feed", "the", "live", "backup", "bkp", "alt", "hevc", "h265", "h264",
        "raw", "fps", "p", "i"
    )

    /** Four letters starting K or W that are words, not call signs. */
    private val NOT_CALL_SIGNS = setOf(
        "west", "wide", "wild", "with", "week", "wind", "wing", "wins", "wolf", "word", "work", "kids", "king", "kick",
        "kiss", "kill", "know", "keep", "kind", "wave", "wars", "walk", "wall", "want", "warm", "wash", "ways", "wear"
    )

    private fun callSign(word: String): Boolean =
        word.length == 4 && (word[0] == 'k' || word[0] == 'w') && word.all { it in 'a'..'z' } && word !in NOT_CALL_SIGNS

    /**
     * A city's station of a broadcast network ("ABC 7 New York", "FOX 5 WNYW", "KCBS Los Angeles" in
     * an ABC/CBS group, anything in a group called Locals), as opposed to the network's own feed
     * ("ABC", "US: NBC East HD") or another channel altogether ("FOX Sports 1").
     */
    fun isLocal(ch: LiveChannel): Boolean = localNetwork(ch) != null

    /** After the last ':' or '|', without brackets, quality and feed words: "US: Fox UHD (Event Only)" is "fox". */
    private fun core(name: String): List<String> {
        val tail = name.substringAfterLast(':').substringAfterLast('|').replace(BRACKETED, " ")
        return SportsCatalog.norm(withoutSportsQualityTags(tail)).split(' ').filter { it.isNotEmpty() && it !in CORE_DROP }
    }

    private val BRACKETED = Regex("\\(.*?\\)")
    private val CORE_DROP = setOf(
        "hd", "fhd", "uhd", "4k", "sd", "raw", "hevc", "h265", "east", "west", "event", "only", "backup", "live", "us", "usa", "the"
    )
    /** "AL | Birmingham | FOX 6": a two-letter state code in front. */
    private val STATE_PREFIX = Regex("^\\s*([A-Z]{2})\\s*\\|")
    private val US_STATES = setOf(
        "AL", "AK", "AZ", "AR", "CA", "CO", "CT", "DE", "FL", "GA", "HI", "ID", "IL", "IN", "IA", "KS", "KY", "LA", "ME",
        "MD", "MA", "MI", "MN", "MS", "MO", "MT", "NE", "NV", "NH", "NJ", "NM", "NY", "NC", "ND", "OH", "OK", "OR", "PA",
        "RI", "SC", "SD", "TN", "TX", "UT", "VT", "VA", "WA", "WV", "WI", "WY", "DC"
    )
    private val CALL_SIGN = Regex("\\b[KW][A-Z]{2,3}(?:-?(?:DT|LP|LD|CD|TV|D\\d))?\\b")
    private val NETWORK_NUMBER = Regex("\\b(?:FOX|CBS|NBC|ABC|CW|MY)\\s*\\d{1,2}\\b", RegexOption.IGNORE_CASE)
    /** Groups of free streaming services, which carry local stations among other things. */
    private val LOCAL_HOSTS = Regex("amazon|stirr|samsung|plex|xumo|tubi|pluto|local", RegexOption.IGNORE_CASE)
    private val LOCAL_NETWORKS = listOf("fox", "cbs", "nbc", "abc", "cw", "my", "pbs", "ind")

    /**
     * The network a local station belongs to ("fox" for "AL | Birmingham | FOX 6 WBRC"), "local"
     * for a local station of no known network, or null for a network's own feed and every other
     * channel. All the local stations of one network show the same game, so they count as one
     * family: one of them is stream-checked, not each.
     *
     * The rules are Stream Finder's (events/broadcasters.py), which were worked out on a real
     * playlist, with a looser by-name rule after them for playlists laid out differently.
     */
    fun localNetwork(ch: LiveChannel): String? {
        val words = SportsCatalog.norm(withoutSportsQualityTags(ch.name)).split(' ').filter { it.isNotEmpty() }
        val callSign = CALL_SIGN.containsMatchIn(ch.name)
        val groupWords = SportsCatalog.norm(ch.group)
        // From the name, else from the group ("USA | Local CBS").
        fun network() = LOCAL_NETWORKS.firstOrNull { it in words }
            ?: LOCAL_NETWORKS.firstOrNull { SportsCatalog.hasWord(groupWords, it) } ?: "local"
        val looksLocal = LOCAL_GROUP_WORDS.any { SportsCatalog.hasWord(groupWords, it) } ||
            // A state code in front is only believed with a network or call sign after it: the same
            // two letters are country codes on other playlists ("CA | TSN", "DE | Sky").
            (STATE_PREFIX.find(ch.name)?.groupValues?.get(1) in US_STATES && (callSign || LOCAL_NETWORKS.any { it in words })) ||
            (LOCAL_HOSTS.containsMatchIn(ch.group) && (callSign || NETWORK_NUMBER.containsMatchIn(ch.name)))
        if (looksLocal) return network()
        // The network's own feed: nothing but its name is left.
        if (core(ch.name).let { it.size == 1 && it[0] in BROADCAST }) return null
        return if (looksLocalByName(ch, words, groupWords)) network() else null
    }

    private fun looksLocalByName(ch: LiveChannel, words: List<String>, group: String): Boolean {
        val at = words.indexOfFirst { it in BROADCAST }
        if (at < 0) {
            // No network in the name: a call sign in a network's own group.
            return words.any(::callSign) && group.split(' ').any { it in BROADCAST }
        }
        if (words.getOrNull(at + 1) in OTHER_CHANNEL) return false
        // Anything left once the network and the feed words are gone names a place or a station.
        return words.withIndex().any { (i, w) -> i != at && w !in FEED_WORDS && w !in BROADCAST }
    }

    private val LOCAL_GROUP_WORDS = listOf("local", "locals", "affiliate", "affiliates")

    /** Says it's in a language other than the TV's ("ES: ESPN", "USA | Latino"). */
    fun otherLanguage(ch: LiveChannel, myLanguage: String = Locale.getDefault().language.lowercase(Locale.ROOT)): Boolean {
        val code = SportsMatcher.channelRegionCode(ch) ?: return false
        return code.startsWith("lang:") && code != "lang:$myLanguage"
    }

    /** What the channel actually opens: the same for the entries a playlist lists more than once. */
    fun stream(ch: LiveChannel): String = ch.stalkerRef?.let { ch.sourceId + "|" + it.encode() } ?: ch.url

    /**
     * [rows] (in order) with duplicates in one row: entries that open the same stream (ESPN 4K in
     * its own group and in Favorites), and channels with exactly the same name. The first in order
     * leads, or the one playing. Other qualities of a channel (ESPN FHD) keep rows of their own.
     */
    fun foldDuplicates(rows: List<List<ChannelMatch>>, playingKey: String?): List<List<ChannelMatch>> {
        val out = ArrayList<MutableList<ChannelMatch>>()
        val byStream = HashMap<String, MutableList<ChannelMatch>>()
        val byName = HashMap<String, MutableList<ChannelMatch>>()
        for (row in rows) {
            val lead = row.firstOrNull()?.channel ?: continue
            val name = lead.sourceId + "|" + lead.name.trim().lowercase(Locale.ROOT)
            val into = byStream[stream(lead)] ?: byName[name] ?: ArrayList<ChannelMatch>().also { out += it }
            into += row
            byName.putIfAbsent(name, into)
            row.forEach { byStream.putIfAbsent(stream(it.channel), into) }
        }
        return out.map { row ->
            val at = row.indexOfFirst { it.channel.key == playingKey }
            if (at > 0) listOf(row[at]) + row.filterIndexed { i, _ -> i != at } else row
        }
    }

    /** A stream's check result counts for every entry that opens it. */
    fun <T> shareResults(channels: List<LiveChannel>, results: Map<String, T>): Map<String, T> {
        val byStream = HashMap<String, T>()
        channels.forEach { ch -> results[ch.key]?.let { byStream.putIfAbsent(stream(ch), it) } }
        if (byStream.isEmpty()) return results
        val out = HashMap(results)
        channels.forEach { ch -> if (ch.key !in out) byStream[stream(ch)]?.let { out[ch.key] = it } }
        return out
    }

    /**
     * The channels to leave out of a game's list until "+ N more local stations" is opened: every
     * local station after the first [LOCALS_SHOWN] in [rows] (already in order). A station you
     * picked yourself, and the one in [keep] (what's playing), always stay.
     *
     * Give it the order from before any stream checks, so which stations show (and so which get
     * checked) doesn't change as results come in.
     */
    fun hiddenLocals(rows: List<List<ChannelMatch>>, keep: String?): Set<String> {
        var shown = 0
        val hidden = HashSet<String>()
        for (row in rows) {
            val lead = row.firstOrNull() ?: continue
            if (!isLocal(lead.channel)) continue
            if (row.any { SportsChannelSort.isPicked(it) || it.channel.key == keep }) continue
            if (shown < LOCALS_SHOWN) shown++ else row.forEach { hidden += it.channel.key }
        }
        return hidden
    }
}
