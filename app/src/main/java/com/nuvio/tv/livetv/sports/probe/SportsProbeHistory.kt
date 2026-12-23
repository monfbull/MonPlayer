package com.nuvio.tv.livetv.sports.probe

import com.nuvio.tv.livetv.model.LiveChannel
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Shared by Sports pages for this app process. Nothing from a check is written to disk. */
@Singleton
class SportsProbeHistory @Inject constructor() {
    internal val cache = SportsProbeCache()

    internal fun recordBackup(profileId: Int, channel: LiveChannel) {
        cache.recordBackup(SportsProbeCache.key(profileId, channel), System.currentTimeMillis())
    }
}

internal class SportsProbeCache {
    private data class Entry(val result: SportsProbeResult, val savedAt: Long, val keepMs: Long = RETENTION_MS)

    private val entries = object : LinkedHashMap<String, Entry>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Entry>?) = size > MAX_ENTRIES
    }
    private val _backupSwitches = MutableStateFlow(0L)
    val backupSwitches = _backupSwitches.asStateFlow()

    @Synchronized
    fun find(key: String, now: Long): SportsProbeResult? {
        val entry = entries[key] ?: return null
        if (now - entry.savedAt in 0 until entry.keepMs) return entry.result
        entries.remove(key)
        return null
    }

    @Synchronized
    fun remember(
        key: String, result: SportsProbeResult, now: Long, refreshAge: Boolean = false,
        /** When the game being checked for is expected to end, if known: a working stream is remembered until then. */
        gameEndsAtMs: Long? = null,
    ): SportsProbeResult {
        if (result.status !in COMPLETED) return result
        val old = find(key, now)
        // A stream check cannot overturn a playback failure. A new rendered playback can.
        if (old?.failedOver == true && !result.playbackVerified) return old
        val saved = if (result.playbackVerified) result.copy(playbackVerified = false, detail = null) else result
        // Playback state can emit repeatedly. Only new evidence starts a new retention window.
        if (!refreshAge && old != null && old.copy(checkedAtMs = saved.checkedAtMs) == saved) return old
        entries[key] = Entry(saved, now, keepFor(saved, now, gameEndsAtMs))
        return saved
    }

    @Synchronized
    fun recordBackup(key: String, now: Long) {
        val previous = find(key, now) ?: SportsProbeResult(SportsProbeStatus.UNAVAILABLE)
        val failed = previous.copy(status = SportsProbeStatus.UNAVAILABLE, checkedAtMs = now,
            detail = "Used backup", playbackVerified = false, failedOver = true)
        entries[key] = Entry(failed, now)
        _backupSwitches.value += 1
    }

    companion object {
        const val RETENTION_MS = 60 * 60_000L
        /** A stream that failed or couldn't be judged is tried again after this (the game may have started). */
        const val FAILED_RETENTION_MS = 10 * 60_000L
        private const val LONGEST_GAME_MS = 8 * 60 * 60_000L

        /**
         * MonPlayer: a working stream is remembered for the length of the game it was checked for
         * (an hour when that isn't known), so going back to the game opens no streams again.
         */
        internal fun keepFor(result: SportsProbeResult, now: Long, gameEndsAtMs: Long?): Long = when {
            result.failedOver -> RETENTION_MS
            result.status == SportsProbeStatus.WORKING || result.status == SportsProbeStatus.PROTECTED ->
                maxOf(RETENTION_MS, minOf((gameEndsAtMs ?: 0L) - now, LONGEST_GAME_MS))
            else -> FAILED_RETENTION_MS
        }
        private const val MAX_ENTRIES = 128
        private val COMPLETED = setOf(SportsProbeStatus.WORKING, SportsProbeStatus.UNAVAILABLE,
            SportsProbeStatus.UNVERIFIED, SportsProbeStatus.PROTECTED)

        /** Keep the cache key small. Guide names, logos, and ordering do not change a stream. */
        fun key(profileId: Int, channel: LiveChannel): String {
            val transport = buildString {
                fun field(value: String?) {
                    if (value == null) append("-1:") else append(value.length).append(':').append(value)
                }
                fun headers(values: Map<String, String>) {
                    field(values.size.toString())
                    values.toSortedMap().forEach { (name, value) ->
                        field(name)
                        field(value)
                    }
                }
                field(profileId.toString())
                field(channel.key)
                field(channel.sourceId)
                field(channel.url)
                // The gateway supplies Stalker request headers from its session. A playback
                // channel can contain those resolved headers while the listed source does not.
                if (channel.stalkerRef == null) headers(channel.headers)
                field(channel.stalkerRef?.encode())
                val drm = channel.drm
                field(drm?.scheme)
                if (drm != null) {
                    field(drm.license)
                    field(drm.manifestType)
                    headers(drm.licenseHeaders)
                }
            }
            return MessageDigest.getInstance("SHA-256").digest(transport.toByteArray()).toHexString()
        }
    }
}
