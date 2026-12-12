package com.nuvio.tv.core.vpn

import android.content.Context

// MonPlayer: the VPN feature is removed. These keep the old call sites compiling.

@Suppress("UNUSED_PARAMETER", "RedundantSuspendModifier")
internal suspend fun awaitVpnForPlayback(context: Context, source: String) = Unit

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Suppress("UNUSED_PARAMETER")
internal fun protectHttpFactory(
    upstream: androidx.media3.datasource.HttpDataSource.Factory,
    headers: Map<String, String>,
    userAgent: String,
): androidx.media3.datasource.HttpDataSource.Factory = upstream
