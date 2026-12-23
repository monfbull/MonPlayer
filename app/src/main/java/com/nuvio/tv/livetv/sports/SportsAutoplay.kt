package com.nuvio.tv.livetv.sports

import com.nuvio.tv.livetv.sports.probe.SportsProbeResult
import com.nuvio.tv.livetv.sports.probe.SportsProbeStatus
import com.nuvio.tv.livetv.sports.probe.sportsProbeChannelRows

enum class SportsAutoplayMode { OFF, IMMEDIATE, CHECK }

internal object SportsAutoplay {
    const val DEFAULT_CHECKS = 3
    val checkChoices = listOf(1, 2, 3, 4, 5)

    fun checkCount(count: Int): Int = count.takeIf { it in checkChoices } ?: DEFAULT_CHECKS

    /** Your picks, then channels sure to have the game, then the maybes. */
    fun candidates(matches: List<ChannelMatch>, sort: SportsChannelSort): List<ChannelMatch> {
        val all = matches.distinctBy { it.channel.key }
        return sort.ordered(all) { 0 }.sortedBy { if (it.sure) 0 else 1 }
    }

    /** The best source known to work; none known: the first in order that isn't known to be broken. */
    fun pick(
        ranked: List<ChannelMatch>, checks: Map<String, SportsProbeResult>, sort: SportsChannelSort,
        eligible: (ChannelMatch) -> Boolean,
    ): ChannelMatch? {
        // A stream known to work but only maybe showing the game doesn't beat one that's sure to have it.
        val surePlayable = ranked.any { it.sure && checks[it.channel.key]?.status != SportsProbeStatus.UNAVAILABLE && eligible(it) }
        val confirmed = ranked.filter {
            (it.sure || !surePlayable || SportsChannelSort.isPicked(it)) && checks[it.channel.key]?.let { check -> check.status == SportsProbeStatus.WORKING && !check.failedOver } == true
        }
        return confirmed.firstOrNull { SportsChannelSort.isPicked(it) && eligible(it) }
            ?: sportsProbeChannelRows(confirmed.map(::listOf), checks, automatic = true, channelSort = sort,
                likelihood = confirmed.associate { it.channel.key to if (it.sure) 0 else 1 })
            .firstNotNullOfOrNull { it.first().takeIf(eligible) }
            ?: ranked.firstOrNull { checks[it.channel.key]?.status != SportsProbeStatus.UNAVAILABLE && eligible(it) }
    }
}
