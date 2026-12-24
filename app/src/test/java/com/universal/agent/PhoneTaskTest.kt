package com.universal.agent

import com.universal.agent.core.PhoneTask
import com.universal.agent.core.PhoneTask.Action
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PhoneTaskTest {
    @Test fun replayPhoneRequestsAndParaphrases() {
        val goals = mapOf(
            Action.WIFI_STATUS to listOf("Wi-Fi açık mı?", "WI-FI AÇIK MI?", "Wi‑Fi durumunu göster", "Kablosuz ağ kapalı mı?"),
            Action.INTERNET_STATUS to listOf("İnternet var mı?", "İnternete bağlı mıyım?"),
            Action.STORAGE_FREE to listOf("Telefonumda ne kadar boş yer var?", "Ne kadar boş alan kaldı?", "Boş alan ne kadar?"),
            Action.HOME to listOf("Ana ekrana dön", "Lütfen ana ekrana git"),
            Action.CAMERA to listOf("Kamerayı aç", "Kamerayı  açar mısın?"),
            Action.ALARMS to listOf("Alarm listesini aç", "Alarmlarımı göster"),
            Action.PHOTOS to listOf("Fotoğraflarımı aç", "Galeriyi aç"),
            Action.CONTACTS to listOf("Kişilerimi aç", "Rehberimi aç")
        )
        for ((expected, commands) in goals) for (command in commands) {
            assertEquals(command, expected, PhoneTask.parse(command))
        }
    }

    @Test fun networkSnapshotsAreCautiousWhenInformationIsMissing() {
        val wifi = android.net.NetworkCapabilities.TRANSPORT_WIFI
        val cellular = android.net.NetworkCapabilities.TRANSPORT_CELLULAR
        val vpn = android.net.NetworkCapabilities.TRANSPORT_VPN
        val label = com.universal.agent.core.ConnectionStatus
        assertEquals("Zerage connection: Wi-Fi", label.routeLabel(true, setOf(wifi)))
        assertEquals("Zerage connection: mobile data", label.routeLabel(true, setOf(cellular)))
        assertEquals("Zerage connection: VPN", label.routeLabel(true, setOf(vpn, wifi)))
        assertEquals("Android reported more than one connection type", label.routeLabel(true, setOf(wifi, cellular)))
        assertEquals("Android couldn't identify the network type", label.routeLabel(true, null))
        assertEquals("Zerage has no active network connection", label.routeLabel(false, null))
        assertEquals("Android couldn't verify the network status", label.internetLabel(true, null))
        assertEquals("Sign in to this network to access the internet", label.internetLabel(true, false, requiresLogin = true))
    }

    @Test fun mobileDataPreferenceDoesNotMeanTheActiveRoute() {
        fun action(goal: String) = (com.universal.agent.core.LightPlan.parse(goal)?.singleOrNull() as? com.universal.agent.core.LightStep.Phone)?.action?.name
        assertEquals("MOBILE_DATA_STATUS", action("Mobil veri açık mı?"))
        assertEquals("MOBILE_DATA_STATUS", action("Hucresel veri acik mi?"))
        assertEquals("MOBILE_DATA_STATUS", action("Telefonun mobil verisi kapalı mı?"))
        assertEquals("ACTIVE_CONNECTION", action("İnternet Wi-Fi mi mobil veri mi?"))
        assertEquals("INTERNET_STATUS", action("İnternet çalışıyor mu?"))
        assertNull(com.universal.agent.core.LightPlan.parse("Mobil veri açık mı? Mobil veriyi kapat"))
        val plan = com.universal.agent.core.LightPlan.parse("1. Mobil veri açık mı? 2. İnternet Wi-Fi mi mobil veri mi?")
        assertEquals(listOf(com.universal.agent.core.LightStep.Phone(Action.MOBILE_DATA_STATUS),
            com.universal.agent.core.LightStep.Phone(Action.ACTIVE_CONNECTION)), plan)
        val status = com.universal.agent.core.ConnectionStatus
        assertEquals("Mobile data is on", status.mobileDataLabel(true))
        assertEquals("Mobile data is off", status.mobileDataLabel(false))
        assertNull(status.mobileDataLabel(null))
    }

    @Test fun activeRouteIsDifferentFromWifiStateAndInternetValidation() {
        assertEquals("ACTIVE_CONNECTION", PhoneTask.parse("İnternet Wi-Fi mi mobil veri mi?")?.name)
        assertEquals("ACTIVE_CONNECTION", PhoneTask.spellingFallback("Telefon hangi baglantiyi kullaniyor?")?.name)
        assertEquals("ACTIVE_CONNECTION", PhoneTask.parse("İnternet mobil veri mi Wi-Fi mı?")?.name)
        val plan = com.universal.agent.core.LightPlan.parse("İnternet nereden geliyor, sonra Wi-Fi açık mı?")
        assertEquals(listOf(com.universal.agent.core.LightStep.Phone(Action.ACTIVE_CONNECTION),
            com.universal.agent.core.LightStep.Phone(Action.WIFI_STATUS)), plan)
        assertEquals(Action.INTERNET_STATUS, PhoneTask.parse("İnternet çalışıyor mu?"))
        assertEquals(Action.WIFI_STATUS, PhoneTask.parse("Wi-Fi açık mı?"))
        assertNull(com.universal.agent.core.LightPlan.parse("İnternet Wi-Fi mi mobil veri mi; mobil veriyi kapat"))
    }

    @Test fun onlyKnownPermissionControllerWindowsCauseHandoff() {
        assertEquals(true, PhoneTask.permissionPromptVisible(listOf("com.android.contacts", "com.android.permissioncontroller")))
        assertEquals(true, PhoneTask.permissionPromptVisible(listOf(null, "com.google.android.packageinstaller")))
        assertEquals(false, PhoneTask.permissionPromptVisible(listOf(null, "com.android.contacts", "test.permissioncontroller")))
    }

    @Test fun neverInterpretSideEffectsAsLaunchOrStatus() {
        listOf("Wi-Fi aç", "Wi-Fi açık mı kontrol et ve kapat", "İnterneti paylaş",
            "Wi-Fi ayarlarını aç", "Depolama ayarlarını aç", "Boş alan aç", "Ana ekrana dönme",
            "Kamerayı açma", "Kamerayı aç ve fotoğraf çek", "Fotoğraflarımı paylaş",
            "Son çektiğim fotoğrafı paylaşmadan göster", "Rehberi aç ve ara", "Kişilerimi sil",
            "Alarm kur", "Alarm listesini aç ve hepsini sil", "Saati ileri al", "").forEach {
            assertNull(it, PhoneTask.parse(it))
        }
    }
}
