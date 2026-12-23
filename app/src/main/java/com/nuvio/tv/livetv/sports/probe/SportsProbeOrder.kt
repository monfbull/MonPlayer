package com.nuvio.tv.livetv.sports.probe

import com.nuvio.tv.livetv.sports.ChannelMatch
import com.nuvio.tv.livetv.sports.SportsChannelOrder
import com.nuvio.tv.livetv.sports.SportsChannelSort

/**
 * A game's channel rows, in the order [sportsProbeChannelRows] describes.
 */
internal fun sportsGameChannelRows(
    groups: List<List<ChannelMatch>>,
    checks: Map<String, SportsProbeResult>,
    automatic: Boolean,
    bestChannelFirst: Boolean,
    channelSort: SportsChannelSort? = null,
    likelihood: Map<String, Int> = emptyMap(),
): List<List<ChannelMatch>> = sportsProbeChannelRows(groups, checks, automatic, bestChannelFirst, channelSort, likelihood)

/**
 * The order the automatic check goes in: your picks, then the channels most likely to have the
 * game, then the ones likely to have the best picture. A channel that doesn't state its quality
 * goes after the ones that say FHD or better, before the ones that say HD or less.
 */
internal fun sportsCheckOrder(matches: List<ChannelMatch>, likelihood: Map<String, Int>): List<String> =
    matches.sortedWith(compareBy<ChannelMatch> { if (SportsChannelSort.isPicked(it)) 0 else 1 }
        .thenBy { likelihood[it.channel.key] ?: 0 }
        .thenBy { SportsChannelOrder.otherLanguage(it.channel) }
        .thenBy {
            when (SportsChannelOrder.tier(sportsRowQuality(it, null)?.height ?: 0)) { 4 -> 0; 3 -> 1; 0 -> 2; 2 -> 3; else -> 4 }
        }).map { it.channel.key }.distinct()

/** The channels in the best [likelihood] group there is (and your picks): what counts as found. */
internal fun sportsLikelyChannels(matches: List<ChannelMatch>, likelihood: Map<String, Int>): Set<String> {
    val best = matches.minOfOrNull { likelihood[it.channel.key] ?: 0 }
    return matches.filter { SportsChannelSort.isPicked(it) || (likelihood[it.channel.key] ?: 0) == best }
        .mapTo(HashSet()) { it.channel.key }
}

/** In an already ordered list, prefer confirmed feeds, then unchecked ones, then known failures. */
internal fun probeHealthRank(result: SportsProbeResult?): Int = when (result?.status) {
    SportsProbeStatus.WORKING -> 0
    SportsProbeStatus.UNAVAILABLE -> 2
    else -> 1
}

internal fun selectCheckedFeed(
    feeds: List<com.nuvio.tv.livetv.model.LiveChannel>, checks: Map<String, SportsProbeResult>
) = feeds.minByOrNull { probeHealthRank(checks[it.key]) }

/**
 * The rows in order:
 *  1. channels found broken go last;
 *  2. channels you picked yourself first;
 *  3. how likely it is to show this game ([likelihood], 0 best: see gameLikelihood);
 *  4. checked and working before not checked;
 *  5. your Channel Order when it's set, else picture quality (with [bestChannelFirst]).
 */
internal fun sportsProbeChannelRows(
    groups: List<List<ChannelMatch>>,
    checks: Map<String, SportsProbeResult>,
    automatic: Boolean,
    bestChannelFirst: Boolean = true,
    channelSort: SportsChannelSort? = null,
    likelihood: Map<String, Int> = emptyMap(),
): List<List<ChannelMatch>> {
    val advanced = channelSort?.takeIf { it.enabled }
    fun likely(match: ChannelMatch) = likelihood[match.channel.key] ?: 0
    val failedKeys = checks.asSequence().filter { it.value.failedOver }.mapTo(HashSet()) { it.key }
    // A backup switch is evidence about one feed. Keep its siblings in their existing order and
    // show the failed copy at the end even when automatic checks are off or a source is preferred.
    val failedRows = if (failedKeys.isEmpty()) emptyList() else groups.asSequence().flatten()
        .filter { it.channel.key in failedKeys }.distinctBy { it.channel.key }.map(::listOf).toList()
    val remaining = if (failedRows.isEmpty()) groups else groups.mapNotNull { group ->
        group.filterNot { it.channel.key in failedKeys }.takeIf { it.isNotEmpty() }
    }
    if (!automatic && !bestChannelFirst && advanced == null) {
        val rows = if (likelihood.isEmpty()) remaining else remaining.sortedWith(
            compareBy<List<ChannelMatch>> { if (SportsChannelSort.isPicked(it.first())) 0 else 1 }.thenBy { likely(it.first()) })
        return if (failedRows.isEmpty()) rows else rows + failedRows
    }
    val candidates = remaining.flatten().distinctBy { it.channel.key }
    val quality = if (bestChannelFirst || advanced != null) candidates.associate { match ->
        match.channel.key to sportsRowQuality(match, if (automatic) checks[match.channel.key] else null)
    } else emptyMap()
    // Other languages last, the picture's tier, then the network's own feed before local stations of it.
    val preferred = if (!bestChannelFirst) candidates else {
        val local = candidates.associate { it.channel.key to SportsChannelOrder.isLocal(it.channel) }
        val otherLanguage = candidates.associate { it.channel.key to SportsChannelOrder.otherLanguage(it.channel) }
        candidates.sortedWith(compareBy<ChannelMatch> { otherLanguage[it.channel.key] == true }
            .thenByDescending { SportsChannelOrder.tier(quality[it.channel.key]?.height ?: 0) }
            .thenBy { local[it.channel.key] == true }
            .thenByDescending { quality[it.channel.key]?.height ?: 0 }
            .thenByDescending { quality[it.channel.key]?.frameRate ?: 0f })
    }
    val chosen = advanced?.ordered(preferred) { quality[it.channel.key]?.height ?: 0 } ?: preferred
    // Sorting keeps the order above among channels that are equal here.
    fun health(match: ChannelMatch) = if (automatic) probeHealthRank(checks[match.channel.key]) else 0
    val ranked = chosen.sortedWith(compareBy<ChannelMatch> { if (health(it) == 2) 1 else 0 }
        .thenBy { if (SportsChannelSort.isPicked(it)) 0 else 1 }
        .thenBy(::likely)
        .thenBy(::health))
    val rows = ranked.map { listOf(it) }
    return if (failedRows.isEmpty()) rows else rows + failedRows
}
