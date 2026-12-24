package com.universal.agent.core

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager

/** Read the network Android selects for Zerage. Does not send traffic or disclose network identifiers. */
internal object ConnectionStatus {
    private val directTypes = mapOf(
        NetworkCapabilities.TRANSPORT_WIFI to "Wi-Fi",
        NetworkCapabilities.TRANSPORT_CELLULAR to "mobile data",
        NetworkCapabilities.TRANSPORT_ETHERNET to "Ethernet",
        NetworkCapabilities.TRANSPORT_BLUETOOTH to "Bluetooth"
    )

    fun mobileDataLabel(enabled: Boolean?): String? = when (enabled) {
        true -> "Mobile data is on"
        false -> "Mobile data is off"
        null -> null
    }

    fun readMobileData(context: Context): String {
        // This is the user preference for the default mobile data subscription, not routing or internet access.
        val enabled = try {
            val id = SubscriptionManager.getDefaultDataSubscriptionId()
            val manager = context.getSystemService(TelephonyManager::class.java)
            if (!SubscriptionManager.isValidSubscriptionId(id) || manager == null) null
            else manager.createForSubscriptionId(id).isDataEnabled
                .takeIf { id == SubscriptionManager.getDefaultDataSubscriptionId() }
        } catch (_: SecurityException) {
            null
        } catch (_: UnsupportedOperationException) {
            null
        } catch (_: IllegalStateException) {
            null
        }
        return mobileDataLabel(enabled) ?: throw TaskFailure(TaskResult.HUMAN_INTERVENTION_REQUIRED,
            "Couldn't check mobile data for the default SIM.")
    }

    fun routeLabel(active: Boolean, transports: Set<Int>?): String = when {
        !active -> "Zerage has no active network connection"
        transports == null -> "Android couldn't identify the network type"
        NetworkCapabilities.TRANSPORT_VPN in transports -> "Zerage connection: VPN"
        transports.size == 1 && transports.single() in directTypes -> "Zerage connection: " + directTypes.getValue(transports.single())
        transports.size > 1 -> "Android reported more than one connection type"
        else -> "Android couldn't identify the network type"
    }

    fun internetLabel(active: Boolean, validated: Boolean?, requiresLogin: Boolean = false): String = when {
        !active -> "Android found no active internet connection"
        validated == null -> "Android couldn't verify the network status"
        requiresLogin && !validated -> "Sign in to this network to access the internet"
        validated -> "Android confirmed internet access"
        else -> "Connected to a network. Android couldn't confirm internet access."
    }

    internal fun meteredLabel(active:Boolean, notMetered:Boolean?):String? = when {
        !active -> "Android reports no active network connection"
        notMetered==true -> "Android treats this connection as unmetered"
        notMetered==false -> "Android treats this connection as metered"
        else -> null
    }

    internal data class Snapshot<C>(val active: Boolean, val capabilities: C?)

    // Read the current handle again before reporting; retry a handoff once, without sending traffic.
    internal fun <N : Any, C : Any> stableSnapshot(
        activeNetwork: () -> N?, capabilities: (N) -> C?
    ): Snapshot<C> {
        try {
            repeat(2) {
                val before = activeNetwork()
                val observed = before?.let(capabilities)
                if (before == activeNetwork()) return Snapshot(before != null, observed)
            }
        } catch (_: SecurityException) {
            throw TaskFailure(TaskResult.HUMAN_INTERVENTION_REQUIRED, "Android blocked access to network status.")
        }
        throw TaskFailure(TaskResult.HUMAN_INTERVENTION_REQUIRED,
            "The active network is changing. Wait for the connection to settle and try again.")
    }

    private fun snapshot(manager: ConnectivityManager): Snapshot<NetworkCapabilities> =
        stableSnapshot({ manager.activeNetwork }, manager::getNetworkCapabilities)

    fun readMetered(manager: ConnectivityManager): String {
        val (active, capabilities) = snapshot(manager)
        return meteredLabel(active, capabilities?.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED))
            ?: throw TaskFailure(TaskResult.HUMAN_INTERVENTION_REQUIRED, "Android could not confirm if the connection is metered.")
    }

    fun read(manager: ConnectivityManager, reportRoute: Boolean): String {
        val (active, current) = snapshot(manager)
        return if (reportRoute) {
            routeLabel(active, current?.let { caps ->
                (directTypes.keys + NetworkCapabilities.TRANSPORT_VPN).filter(caps::hasTransport).toSet()
            })
        } else {
            internetLabel(active, current?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED),
                current?.hasCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL) == true)
        }
    }
}
