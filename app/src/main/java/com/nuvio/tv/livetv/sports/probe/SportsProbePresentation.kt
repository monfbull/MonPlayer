package com.nuvio.tv.livetv.sports.probe

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.nuvio.tv.livetv.sports.SportsLook
import com.nuvio.tv.livetv.ui.LiveText

/** Stream health remains separate from the guide's statement about the programme. */
@Composable
internal fun SportsProbeStatusLine(result: SportsProbeResult?, now: Long, modifier: Modifier = Modifier) {
    val color = when (result?.status) {
        SportsProbeStatus.WORKING -> Color(0xFF5FD38D)
        SportsProbeStatus.UNAVAILABLE -> Color(0xFFFF9B95)
        SportsProbeStatus.UNVERIFIED, SportsProbeStatus.PROTECTED -> Color(0xFFF0C36A)
        else -> SportsLook.Dim
    }
    val status = when (result?.status) {
        SportsProbeStatus.QUEUED -> "Waiting"
        SportsProbeStatus.CHECKING -> "Checking…"
        SportsProbeStatus.WORKING -> if (result?.playbackVerified == true) "Playing" else "Working"
        SportsProbeStatus.UNAVAILABLE -> "Unavailable"
        SportsProbeStatus.UNVERIFIED -> "Unverified"
        SportsProbeStatus.PROTECTED -> "Protected"
        SportsProbeStatus.DEFERRED -> "On hold".takeUnless { result.waitingForAccount }
        null -> "Not checked"
    }
    val unknownSize = "Size unknown".takeIf { result?.status == SportsProbeStatus.WORKING && result.height <= 0 }
    val check = result?.takeUnless { it.playbackVerified }
    val detail = check?.detail?.takeIf(String::isNotBlank)
    val age = check?.checkedAtMs?.takeIf { it > 0 }?.let {
        val seconds = (now - it).coerceAtLeast(0) / 1_000
        when {
            seconds < 60 -> null
            seconds < 3_600 -> "${seconds / 60}m ago"
            else -> "${seconds / 3_600}h ago"
        }
    }
    LiveText(
        listOfNotNull(status, unknownSize, detail, age).joinToString(" · "),
        modifier = modifier, color = color, size = 10.sp, weight = FontWeight.Medium, maxLines = 1,
    )
}

/** A channel row's check state in a word or two, shown on every row while checks are in use. */
internal fun checkState(result: SportsProbeResult?): Pair<String, Color> = when (result?.status) {
    SportsProbeStatus.WORKING -> "✓ Works" to Color(0xFF5FD38D)
    SportsProbeStatus.UNAVAILABLE -> "✕ Not working" to Color(0xFFFF9B95)
    SportsProbeStatus.UNVERIFIED -> (if (result.detail == SPORTS_PROBE_TIMED_OUT) "No answer" else "Couldn't tell") to Color(0xFFF0C36A)
    SportsProbeStatus.PROTECTED -> "Protected" to Color(0xFFF0C36A)
    SportsProbeStatus.CHECKING -> "Checking…" to Color.White
    SportsProbeStatus.QUEUED -> "Waiting" to SportsLook.Dim
    SportsProbeStatus.DEFERRED -> (if (result.waitingForAccount) "On hold" else "Waiting") to SportsLook.Dim
    null -> "Not checked" to SportsLook.Dim
}

private val CHECKED = setOf(SportsProbeStatus.WORKING, SportsProbeStatus.UNAVAILABLE,
    SportsProbeStatus.UNVERIFIED, SportsProbeStatus.PROTECTED)

/**
 * One line for the whole channel list's stream check, above the rows: "Checking: 3 of 12 done"
 * while it runs, then "All 12 checked · 10 work · 2m ago", or "3 of 12 checked · 3 work" when it
 * was stopped ([ended]: why, "Found 3 good streams"). Null before anything has been checked.
 */
internal fun checkSummary(results: List<SportsProbeResult?>, now: Long, ended: String? = null): Pair<String, Color>? {
    val total = results.size
    val checked = results.count { it?.status in CHECKED }
    val working = results.count { it?.status == SportsProbeStatus.WORKING }
    if (results.any { it?.status == SportsProbeStatus.QUEUED || it?.status == SportsProbeStatus.CHECKING }) {
        return "Checking: $checked of $total done" to SportsLook.Dim
    }
    if (checked == 0) return null
    val newest = results.maxOf { it?.checkedAtMs ?: 0L }
    val seconds = if (newest > 0) (now - newest).coerceAtLeast(0) / 1_000 else -1
    val age = when {
        seconds < 60 -> null
        seconds < 3_600 -> "${seconds / 60}m ago"
        else -> "${seconds / 3_600}h ago"
    }
    val count = if (checked == total) "All $total checked" else "$checked of $total checked"
    val color = if (working == checked) Color(0xFF5FD38D) else Color(0xFFF0C36A)
    return listOfNotNull(ended?.takeIf { checked < total }, count, "$working work" + if (working == 1) "s" else "", age).joinToString(" · ") to color
}

/**
 * The channel to tag BEST: of the ones not found broken, the biggest picture, then the smoothest.
 * Null when there's only one channel, nothing says its quality, or the top ones are all the same
 * (a BEST that doesn't pick anything out would only add noise).
 */
internal fun bestChannelKey(rows: List<com.nuvio.tv.livetv.sports.ChannelMatch>, checks: Map<String, SportsProbeResult>?): String? {
    if (rows.size < 2) return null
    val ranked = rows.mapNotNull { m ->
        val check = checks?.get(m.channel.key)
        if (check?.status == SportsProbeStatus.UNAVAILABLE) return@mapNotNull null
        val q = sportsRowQuality(m, check) ?: return@mapNotNull null
        q.rank.takeIf { it > 0 }?.let { m.channel.key to it }
    }
    val top = ranked.maxOfOrNull { it.second } ?: return null
    if (ranked.size == rows.size && ranked.all { it.second == top }) return null
    return ranked.first { it.second == top }.first
}
