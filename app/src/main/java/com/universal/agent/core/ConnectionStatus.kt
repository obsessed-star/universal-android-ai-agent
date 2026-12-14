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
        NetworkCapabilities.TRANSPORT_CELLULAR to "mobil veri",
        NetworkCapabilities.TRANSPORT_ETHERNET to "Ethernet",
        NetworkCapabilities.TRANSPORT_BLUETOOTH to "Bluetooth"
    )

    fun mobileDataLabel(enabled: Boolean?): String? = when (enabled) {
        true -> "Mobil veri ayarı: açık"
        false -> "Mobil veri ayarı: kapalı"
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
            "Android varsayılan hat için mobil veri ayarını doğrulayamadı.")
    }

    fun routeLabel(active: Boolean, transports: Set<Int>?): String = when {
        !active -> "Orbit için etkin ağ bağlantısı yok"
        transports == null -> "Android etkin ağın türünü doğrulayamadı"
        NetworkCapabilities.TRANSPORT_VPN in transports -> "Orbit bağlantısı: VPN"
        transports.size == 1 && transports.single() in directTypes -> "Orbit bağlantısı: " + directTypes.getValue(transports.single())
        transports.size > 1 -> "Android birden fazla bağlantı türü bildirdi"
        else -> "Android etkin ağın türünü doğrulayamadı"
    }

    fun internetLabel(active: Boolean, validated: Boolean?, requiresLogin: Boolean = false): String = when {
        !active -> "Android etkin bir internet bağlantısı görmüyor"
        validated == null -> "Android ağ durumunu doğrulayamadı"
        requiresLogin && !validated -> "Bu ağ internete çıkmak için giriş istiyor"
        validated -> "Android internet erişimini doğruladı"
        else -> "Bir ağ bağlantısı var ama Android internet erişimini doğrulayamadı"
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
