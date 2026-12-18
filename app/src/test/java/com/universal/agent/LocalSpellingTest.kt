package com.universal.agent

import com.universal.agent.core.*
import org.junit.Assert.*
import org.junit.Test

class LocalSpellingTest {
    @Test fun phoneQuestionsAndNavigationTolerateKeyboardVariants() {
        val equivalents = listOf(
            "Wi-Fi açık mı?" to "Wi–Fi acik mi?",
            "Telefonumun Bluetooth’u açık mı?" to "Telefonumun Bluetoothʼu acik mi?",
            "Dahili depolamada ne kadar boş alan kaldı?" to "Dahili depolamada ne kadar bos alan kaldi?",
            "Erişilebilirlik ayarlarını aç" to "Erisilebilirlik ayarlarini ac",
            "Kurulu alarmları bir gösterir misin?" to "Kurulu alarmlari bir gosterir misin?"
        )
        for ((canonical, typed) in equivalents) {
            val plan = LightPlan.parse(canonical)
            assertNotNull(canonical, plan)
            assertEquals(typed, plan, LightPlan.parse(typed))
        }
    }

    @Test fun approximateSpellingCannotAuthorizeAdditionalActionsOrRewriteSearchTerms() {
        for (text in listOf("Wi–Fi acik mi, sonra fotograflari gonder", "Bluetooth’u acma",
            "Ekran goruntusu al", "Kisilerimi ac", "Wi.Fi acik mi?", "Wi–Fi a\u200Bçık mı?", "https://site.example, Wi-Fi acik mi?")) {
            assertNull(text, LightPlan.parse(text))
        }
        val result = LightPlan.parse("Chrome'da Çağrı Şen ara")?.single() as LightStep.Chrome
        assertEquals("Çağrı Şen", result.request.value)
    }
}