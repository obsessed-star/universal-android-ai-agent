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
