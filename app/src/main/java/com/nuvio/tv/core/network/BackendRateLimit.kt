package com.nuvio.tv.core.network

import io.ktor.client.plugins.api.createClientPlugin
import io.ktor.http.HttpHeaders
import io.ktor.http.fromHttpToGmtDate
import kotlinx.coroutines.delay
import java.util.concurrent.atomic.AtomicLong
import kotlin.random.Random

private const val DefaultRetryDelayMs = 1_000L







internal fun retryAfterDelayMillis(
    retryAfterHeader: String?,
    nowEpochMs: Long,
    fallbackDelayMs: Long = DefaultRetryDelayMs
): Long {
    val value = retryAfterHeader?.trim().orEmpty()
    val secondsDelay = value.toLongOrNull()
        ?.coerceAtLeast(0L)
        ?.let { seconds -> saturatedMultiply(seconds, 1_000L) }
    val dateDelay = if (secondsDelay == null && value.isNotEmpty()) {
        runCatching { value.fromHttpToGmtDate().timestamp - nowEpochMs }
            .getOrNull()
            ?.coerceAtLeast(0L)
    } else {
        null
    }
    return secondsDelay ?: dateDelay ?: fallbackDelayMs.coerceAtLeast(0L)
}



private fun saturatedMultiply(left: Long, right: Long): Long =
    if (left > Long.MAX_VALUE / right) Long.MAX_VALUE else left * right

