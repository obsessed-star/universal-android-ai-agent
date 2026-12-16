package com.universal.agent.core

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager

/** Read the network Android selects for Orbit. Does not send traffic or disclose network identifiers. */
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
        !active -> "Orbit has no active network connection"
        transports == null -> "Android couldn't identify the network type"
        NetworkCapabilities.TRANSPORT_VPN in transports -> "Orbit connection: VPN"
        transports.size == 1 && transports.single() in directTypes -> "Orbit connection: " + directTypes.getValue(transports.single())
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

    fun read(manager: ConnectivityManager, reportRoute: Boolean): String {
        val network = manager.activeNetwork
        val capabilities = network?.let(manager::getNetworkCapabilities)
        // The handle and its capabilities are separate reads; never confidently report a stale route.
        val sameNetwork = network == manager.activeNetwork
        val current = if (sameNetwork) capabilities else null
        val active = network != null || !sameNetwork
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
