package com.universal.agent

import com.universal.agent.core.LightPlan
import com.universal.agent.core.LightStep
import com.universal.agent.core.PhoneTask
import org.junit.Assert.*
import org.junit.Test

class NaturalPhoneRequestTest {
    @Test fun paraphrasesResolveToTheSameReadOnlyPlan() {
        val plan = listOf(LightStep.Phone(PhoneTask.Action.WIFI_STATUS), LightStep.Phone(PhoneTask.Action.STORAGE_FREE))
        assertEquals(plan, LightPlan.parse("Kablosuz ağ açık olup olmadığını söyler misin? Ardından dahili depolamada ne kadar boş yer kaldığını söyle."))
        assertEquals(plan, LightPlan.parse("Kablosuz bağlantının durumunu bildir ve telefondaki boş alanı bana göster"))
        assertEquals(listOf(LightStep.Phone(PhoneTask.Action.WIFI_LINK), LightStep.Phone(PhoneTask.Action.STORAGE_FREE)),
            LightPlan.parse("Telefon Wi-Fi'ye bağlı mı, sonra telefonumun hafızasında ne kadar boş yer var?"))
        assertEquals(listOf(LightStep.Phone(PhoneTask.Action.ALARMS)), LightPlan.parse("Kurulu alarmları bir gösterir misin?"))
    }

    @Test fun radioWifiLinkAndInternetAreDifferentQuestions() {
        assertEquals(listOf(LightStep.Phone(PhoneTask.Action.WIFI_STATUS)), LightPlan.parse("Wi-Fi açık mı?"))
        assertEquals(listOf(LightStep.Phone(PhoneTask.Action.WIFI_LINK)), LightPlan.parse("Kablosuz ağa bağlı mıyım?"))
        assertEquals(listOf(LightStep.Phone(PhoneTask.Action.INTERNET_STATUS)), LightPlan.parse("Telefonda internet var mı?"))
        assertNull(LightPlan.parse("Wi-Fi şifresini söyle"))
        assertNull(LightPlan.parse("İnternet bağlantısını kapat"))
    }

    @Test fun unsupportedTailAndNegationMustNotProducePartialSteps() {
        for (command in listOf(
            "Wi-Fi açık mı? Ardından fotoğrafları gönder",
            "Kablosuz ağ açık mı? Sonra Wi-Fi'yi kapat",
            "Wi-Fi açık mı diye bana söyleme",
            "Boş alanı gösterme",
            "Kurulu alarmları sil"
        )) assertNull(command, LightPlan.parse(command))
    }
}