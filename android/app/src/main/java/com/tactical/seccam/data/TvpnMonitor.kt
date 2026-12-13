package com.tactical.seccam.data

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.URI
import java.util.concurrent.ConcurrentHashMap

/**
 * Whether the TVPN (a Tailscale-style VPN, addresses in 100.64.0.0/10) is up on this phone,
 * and whether the saved server needs it. A server on a TVPN address can't be reached while the
 * TVPN app is stopped: the cameras then look dead even though the server is fine.
 */
enum class TvpnState {
    /** The server isn't on a TVPN address (or no server is saved yet). */
    NOT_NEEDED,
    /** The server is on the TVPN and the TVPN is up. */
    UP,
    /** The server is on the TVPN but the TVPN isn't running. */
    DOWN,
}

class TvpnMonitor(
    private val context: Context,
    private val scope: CoroutineScope,
    private val serverUrl: () -> String?,
    private val onUp: () -> Unit,
) {
    private val _state = MutableStateFlow(TvpnState.NOT_NEEDED)
    val state: StateFlow<TvpnState> = _state.asStateFlow()

    /** VPN networks we can see, and whether each carries a TVPN address. */
    private val vpns = ConcurrentHashMap<Network, Boolean>()
    @Volatile private var serverOnTvpn = false
    @Volatile private var resolvedFor: String? = null

    init {
        val cm = context.getSystemService(ConnectivityManager::class.java)
        val request = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_VPN)
            .removeCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
            .build()
        cm?.registerNetworkCallback(request, object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                vpns[network] = hasTvpnAddress(cm.getLinkProperties(network))
                recompute()
            }
            override fun onLinkPropertiesChanged(network: Network, lp: LinkProperties) {
                vpns[network] = hasTvpnAddress(lp)
                recompute()
            }
            override fun onLost(network: Network) {
                vpns.remove(network)
                recompute()
            }
        })
        refresh()
    }

    /** Re-check now, e.g. when the app comes to the foreground or the server URL changes. */
    fun refresh() = scope.launch {
        val url = serverUrl()?.takeIf { it.isNotBlank() }
        if (url == null) {
            serverOnTvpn = false
            resolvedFor = null
        } else if (url != resolvedFor) {
            // A hostname only TVPN's DNS knows won't resolve while TVPN is down: keep the last answer then.
            hostOnTvpn(url)?.let { serverOnTvpn = it; resolvedFor = url }
        }
        recompute()
    }

    private fun recompute() {
        val up = vpns.values.any { it } || interfaceHasTvpnAddress()
        val next = when {
            !serverOnTvpn -> TvpnState.NOT_NEEDED
            up -> TvpnState.UP
            else -> TvpnState.DOWN
        }
        val prev = _state.value
        _state.value = next
        if (prev != next) Log.i("Tvpn", "TVPN $prev -> $next (server on TVPN: $serverOnTvpn, TVPN address up: $up)")
        if (prev == TvpnState.DOWN && next == TvpnState.UP) onUp()
    }

    /** Launch the TVPN app so the user can turn it on; false if it isn't installed. */
    fun openTvpnApp(): Boolean {
        val pm = context.packageManager
        val intent = TVPN_PACKAGES.firstNotNullOfOrNull { pm.getLaunchIntentForPackage(it) } ?: return false
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        return true
    }

    companion object {
        /** Release and debug builds of the TVPN app (declared in the manifest's <queries>). */
        val TVPN_PACKAGES = listOf("com.example.vpn.app", "com.example.vpn.app.debug")

        /** 100.64.0.0/10, the shared address space TVPN hands out. */
        fun isTvpnAddress(a: InetAddress): Boolean {
            if (a !is Inet4Address) return false
            val b = a.address
            return (b[0].toInt() and 0xFF) == 100 && (b[1].toInt() and 0xC0) == 64
        }

        private fun hasTvpnAddress(lp: LinkProperties?) = lp?.linkAddresses?.any { isTvpnAddress(it.address) } == true

        /** Fallback for VPNs whose network the callback doesn't show us: any local interface with a TVPN address. */
        fun tvpnAddressUp(): Boolean = interfaceHasTvpnAddress()

        private fun interfaceHasTvpnAddress(): Boolean = runCatching {
            NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
                .filter { it.isUp }
                .any { nif -> nif.inetAddresses.toList().any(::isTvpnAddress) }
        }.getOrDefault(false)

        /**
         * Whether the server URL's host is (or resolves to) a TVPN address; null if it can't be resolved
         * right now. Does DNS: call off the main thread.
         */
        fun hostOnTvpn(url: String): Boolean? {
            val host = runCatching { URI(url).host }.getOrNull() ?: return false
            return runCatching { InetAddress.getAllByName(host).any(::isTvpnAddress) }.getOrNull()
        }
    }
}
