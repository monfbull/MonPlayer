package com.nuvio.vpn.android

import android.content.Context
import com.nuvio.vpn.core.ProtectionMode
import com.nuvio.vpn.core.StreamRoutePolicy
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.util.function.BooleanSupplier
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request

// MonPlayer: the VPN feature is removed. These keep the Live TV call sites compiling and always
// behave as "VPN off".

private val NOTHING = AutoCloseable { }

object VpnPlaybackProtection {
    fun playbackRoute(uri: URI, mode: ProtectionMode): StreamRoutePolicy.Route =
        StreamRoutePolicy.decide(uri, mode, false)

    fun isOn(): Boolean = false
    fun settingsRevision(): Long = 0L
    fun networkRecoveryRevision(): Long = 0L
    fun requireUniformHttpRouting(): String = "${ProtectionMode.OFF.name}:"

    @Suppress("UNUSED_PARAMETER") fun observeSettings(listener: Runnable): AutoCloseable = NOTHING
    @Suppress("UNUSED_PARAMETER") fun observeNetworkRecovery(listener: Runnable): AutoCloseable = NOTHING
    @Suppress("UNUSED_PARAMETER") fun observeConnectionRecovered(listener: Runnable): AutoCloseable = NOTHING

    @Suppress("UNUSED_PARAMETER") fun beforeRequest(source: String) = Unit
    @Suppress("UNUSED_PARAMETER") fun beforeRequest(source: String, cancelled: BooleanSupplier) = Unit

}

class VpnHttpClient(private val baseline: OkHttpClient) : Call.Factory {
    override fun newCall(request: Request): Call = baseline.newCall(request)
    fun routedClient(): OkHttpClient = baseline

    companion object {
        fun wrap(baseline: OkHttpClient): VpnHttpClient = VpnHttpClient(baseline)
        fun wrapForRefresh(baseline: OkHttpClient): VpnHttpClient = VpnHttpClient(baseline)

        fun openConnection(address: URL): HttpURLConnection = address.openConnection() as HttpURLConnection

        @Suppress("UNUSED_PARAMETER")
        fun openConnection(address: URL, baseline: OkHttpClient): HttpURLConnection =
            address.openConnection() as HttpURLConnection

        /** [client] carries the request, so its own settings (such as its address lookup) apply. */
        fun openConnectionWith(address: URL, client: OkHttpClient): HttpURLConnection =
            if (address.protocol.equals("https", ignoreCase = true)) PlaybackHttpsURLConnection(address, client)
            else PlaybackHttpURLConnection(address, client)
    }
}

object VpnPlaybackDiagnostics {
    @Suppress("UNUSED_PARAMETER") fun playbackSample(source: String): String = ""
    fun appCpuSample(): String = ""
}

object VpnHomeBypass {
    @Suppress("UNUSED_PARAMETER") fun set(context: Context, addresses: Collection<String>) = Unit
    @Suppress("UNUSED_PARAMETER") fun hint(context: Context, host: String?): String? = null
    @Suppress("UNUSED_PARAMETER") fun fullAppOn(context: Context): Boolean = false
    @Suppress("UNUSED_PARAMETER") fun awaitConnected(context: Context, timeoutMs: Long): Boolean = true
}
