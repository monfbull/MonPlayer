package com.nuvio.tv.livetv.sports

import javax.inject.Inject
import javax.inject.Singleton

/**
 * Games from installed sports add-ons. MonPlayer has no add-ons, so this never finds any: it is
 * kept (with its ids) because Sports and the player tell add-on streams apart by [SOURCE_ID].
 */
@Singleton
class SportsAddonSource @Inject constructor() {
    /** What one game has: streams to watch it now, and (finished games) replays and highlights. */
    data class Found(
        val live: List<ChannelMatch>,
        val vod: List<ChannelMatch>,
        /** Names of your installed addons that offer replays or highlights at all (empty: none do). */
        val vodAddons: List<String> = emptyList(),
        /** Nuvio Live Sports (replays of most games) isn't installed at all, not even switched off. */
        val suggestNuvioSports: Boolean = false
    )

    @Suppress("UNUSED_PARAMETER", "RedundantSuspendModifier")
    suspend fun find(ev: SportsEvent, onPart: ((Found) -> Unit)? = null): Found = Found(emptyList(), emptyList())

    @Suppress("UNUSED_PARAMETER", "RedundantSuspendModifier")
    internal suspend fun findLive(ev: SportsEvent): List<ChannelMatch> = emptyList()

    @Suppress("RedundantSuspendModifier")
    suspend fun liveStreamAddonNames(): List<String> = emptyList()

    companion object {
        const val SOURCE_ID = "addon:sports"

        /** Recommended when a finished game has no replays and you don't have it. */
        const val NUVIO_SPORTS_NAME = "Nuvio Live Sports"
        const val NUVIO_SPORTS_SITE = "nuviosports.xyz"
        internal fun isNuvioSports(id: String, url: String): Boolean =
            id.equals("community.nuvio.live-sports", true) || url.contains(NUVIO_SPORTS_SITE, true)
        private val NO_RESULT = Found(emptyList(), emptyList())
        /** Above a guess, below a channel you picked yourself. */
        const val ADDON_SCORE = 100
    }
}
