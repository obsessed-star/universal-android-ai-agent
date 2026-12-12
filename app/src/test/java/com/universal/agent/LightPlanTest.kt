package com.universal.agent

import com.universal.agent.core.*
import org.junit.Assert.*
import org.junit.Test

class LightPlanTest {
    @Test fun plansInOrderAndRejectsPartialRequests() {
        assertEquals(listOf(LightStep.Phone(PhoneTask.Action.WIFI_STATUS),LightStep.Phone(PhoneTask.Action.STORAGE_FREE)),
            LightPlan.parse("Wi-Fi açık mı, sonra boş alanı göster"))
        assertEquals(listOf(LightStep.Settings("sound"),LightStep.Settings("accessibility"),LightStep.Phone(PhoneTask.Action.HOME)),
            LightPlan.parse("Ses ayarlarını aç, erişilebilirlik ayarlarını aç ve ana ekrana dön"))
        assertEquals(listOf(LightStep.Settings("sound")),LightPlan.parse("Ses ve titreşim ayarlarını aç"))
        assertEquals(2,LightPlan.parse("Chrome'u aç ardından yeni sekme aç")?.size)
        listOf("Chrome'u aç sonra satın al","Wi-Fi ayarlarını aç ve kapat","Kamerayı aç, mesaj gönder",
            "Kamerayı aç sonra sesi kapat", "Ses ayarlarını aç, ekran ayarlarını aç, kamerayı aç, ana ekrana dön",
            "Ses ayarlarını aç\nsonra ana ekrana dön","Fotoğraflarımı açma","WhatsApp'ta görüntülü arama nasıl yapılır, kamerayı aç")
            .forEach {assertNull(it,LightPlan.parse(it))}
    }

    @Test fun helpIsNotTheSameAsTakingAction() {
        assertTrue(LightPlan.parse("Telefonun zil sesini nasıl yükseltirim?")?.single() is LightStep.Guide)
        assertTrue(LightPlan.parse("MHRS’de randevu almayı adım adım anlat")?.single() is LightStep.Guide)
        assertNull(LightPlan.parse("Bugün randevu al"))
        assertNull(LightPlan.parse("Zil sesini yükselt"))
        assertNull(LightPlan.parse("Yazıları büyüt"))
    }

    @Test fun noFreeFormInstructionsFromNetwork() {
        val ids = listOf("SETTINGS","DISPLAY","WIFI","BLUETOOTH","STORAGE","APPS","SOUND","ACCESSIBILITY",
            "HOME","WIFI_STATUS","STORAGE_FREE","CHROME","NEW_TAB")
        ids.forEach { assertTrue(LightPlan.preview(requireNotNull(LightPlan.suggestion(it))).isNotBlank()) }
        listOf("URL","CAMERA","PHOTOS","CONTACTS","SEARCH","type_text","tap","BUY","open_settings").forEach {
            assertNull(LightPlan.suggestion(it))
        }
    }
}
