package com.universal.agent

import com.universal.agent.core.*
import com.universal.agent.ui.TaskRouting
import org.junit.Assert.*
import org.junit.Test

class FormattedCommandTest {
    @Test fun twoOrThreeKnownStepsRetainOrderAcrossFormats() {
        val expected = listOf(LightStep.Phone(PhoneTask.Action.WIFI_STATUS), LightStep.Phone(PhoneTask.Action.STORAGE_FREE),
            LightStep.Phone(PhoneTask.Action.HOME))
        for (text in listOf(
            "Wi-Fi açık mı?\nBoş alanı göster\nAna ekrana dön",
            "1. Wi-Fi açık mı?\r\n2. Boş alanı göster\r\n3. Ana ekrana dön",
            "Wi-Fi açık mı?; Boş alanı göster; Ana ekrana dön",
            "- Wi-Fi açık mı?\n- Boş alanı göster\n- Ana ekrana dön"
        )) assertEquals(text, expected, LightPlan.parse(text))
    }

    @Test fun malformedListsNeverStartOnlySomeStepsOrUseACloudFallback() {
        for (text in listOf(
            "Wi-Fi açık mı?\nFotoğrafları gönder",
            "1. Wi-Fi açık mı?\n3. Boş alanı göster",
            "1. Wi-Fi açık mı?\n- Boş alanı göster",
            "Wi-Fi açık mı?; Boş alanı göster; Ana ekrana dön; Bluetooth açık mı?",
            "Wi-Fi açık mı?\n\nBoş alanı göster",
            "Wi-Fi açık mı?\nKamerayı aç", "Wi-Fi açık mı?\nChrome'u aç",
            "Wi-Fi açık mı?\nEkran görüntüsü al", "Wi-Fi açık mı?\n\"Boş alanı göster\""
        )) {
            assertNull(text, LightPlan.parse(text))
            assertEquals(text, TaskRouting.Route.FORMAT_REJECTED, TaskRouting.choose(text, true, true, true))
            val route = TaskRouter.resolve(text, null, null, false, true, false, true, true)
            assertFalse(text, route.askPlanner)
            assertFalse(text, TaskRouter.resolve(text, null, null, false, true, true, true, true).usesCloud)
        }
    }

    @Test fun semicolonInAnExplicitChromeSearchRemainsInTheSearch() {
        val text = "Chrome'da noktalı virgül; kullanım ara"
        val request = LightPlan.parse(text)?.single() as LightStep.Chrome
        assertEquals("noktalı virgül; kullanım", request.request.value)
    }
}