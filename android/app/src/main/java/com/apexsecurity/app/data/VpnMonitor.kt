package com.apexsecurity.app.data

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.provider.Settings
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
 * Whether the VPN (a Tailscale-style VPN, addresses in 100.64.0.0/10) is up on this phone,
 * and whether the saved server needs it. A server on a VPN address can't be reached while the
 * VPN app is stopped: the cameras then look dead even though the server is fine.
 */
enum class VpnState {
    /** The server isn't on a VPN address (or no server is saved yet). */
    NOT_NEEDED,
    /** The server is on the VPN and the VPN is up. */
    UP,
    /** The server is on the VPN but the VPN isn't running. */
    DOWN,
}

class VpnMonitor(
    private val context: Context,
    private val scope: CoroutineScope,
    private val serverUrl: () -> String?,
    private val onUp: () -> Unit,
) {
    private val _state = MutableStateFlow(VpnState.NOT_NEEDED)
    val state: StateFlow<VpnState> = _state.asStateFlow()

    /** VPN networks we can see, and whether each carries a VPN address. */
    private val vpns = ConcurrentHashMap<Network, Boolean>()
    @Volatile private var serverOnVpn = false
    @Volatile private var resolvedFor: String? = null

    init {
        val cm = context.getSystemService(ConnectivityManager::class.java)
        val request = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_VPN)
            .removeCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
            .build()
        cm?.registerNetworkCallback(request, object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                vpns[network] = hasVpnAddress(cm.getLinkProperties(network))
                recompute()
            }
            override fun onLinkPropertiesChanged(network: Network, lp: LinkProperties) {
                vpns[network] = hasVpnAddress(lp)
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
            serverOnVpn = false
            resolvedFor = null
        } else if (url != resolvedFor) {
            // A hostname only VPN's DNS knows won't resolve while VPN is down: keep the last answer then.
            hostOnVpn(url)?.let { serverOnVpn = it; resolvedFor = url }
        }
        recompute()
    }

    private fun recompute() {
        val up = vpns.values.any { it } || interfaceHasVpnAddress()
        val next = when {
            !serverOnVpn -> VpnState.NOT_NEEDED
            up -> VpnState.UP
            else -> VpnState.DOWN
        }
        val prev = _state.value
        _state.value = next
        if (prev != next) Log.i("Vpn", "VPN $prev -> $next (server on VPN: $serverOnVpn, VPN address up: $up)")
        if (prev == VpnState.DOWN && next == VpnState.UP) onUp()
    }

    /** Open the system VPN settings so the user can turn the VPN on. */
    fun openVpnSettings() {
        runCatching {
            context.startActivity(Intent(Settings.ACTION_VPN_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    companion object {
        /** 100.64.0.0/10, the shared address space the VPN hands out. */
        fun isVpnAddress(a: InetAddress): Boolean {
            if (a !is Inet4Address) return false
            val b = a.address
            return (b[0].toInt() and 0xFF) == 100 && (b[1].toInt() and 0xC0) == 64
        }

        private fun hasVpnAddress(lp: LinkProperties?) = lp?.linkAddresses?.any { isVpnAddress(it.address) } == true

        /** Fallback for VPNs whose network the callback doesn't show us: any local interface with a VPN address. */
        fun vpnAddressUp(): Boolean = interfaceHasVpnAddress()

        private fun interfaceHasVpnAddress(): Boolean = runCatching {
            NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
                .filter { it.isUp }
                .any { nif -> nif.inetAddresses.toList().any(::isVpnAddress) }
        }.getOrDefault(false)

        /**
         * Whether the server URL's host is (or resolves to) a VPN address; null if it can't be resolved
         * right now. Does DNS: call off the main thread.
         */
        fun hostOnVpn(url: String): Boolean? {
            val host = runCatching { URI(url).host }.getOrNull() ?: return false
            return runCatching { InetAddress.getAllByName(host).any(::isVpnAddress) }.getOrNull()
        }
    }
}
