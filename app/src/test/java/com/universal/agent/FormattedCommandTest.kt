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
            assertTrue(text, route.rejectList)
            assertFalse(text, TaskRouter.resolve(text, null, null, false, true, true, true, true).usesCloud)
        }
    }

    @Test fun incompleteInlineCommandsDoNotOfferToSendTheWholeRequestToAnotherPlanner() {
        for (text in listOf(
            "Wi-Fi açık mı, sonra fotoğrafları gönder",
            "Arşivi sıkıştır, sonra boş alanı göster",
            "Toplam ve boş alanı göster ve dosyaları sil",
            "Lütfen, ekran ne zaman kapanıyor, sonra otomatik döndürmeyi aç",
            "Wi-Fi açık mı, boş alanı göster, ana ekrana dön ve Bluetooth açık mı",
            "Kamerayı aç sonra sesi kapat"
        )) {
            assertNull(text, LightPlan.parse(text))
            assertEquals(text, TaskRouting.Route.FORMAT_REJECTED, TaskRouting.choose(text, false, false))
            assertEquals(text, TaskRouting.Route.FORMAT_REJECTED, TaskRouting.choose(text, true, true, true))
            val route = TaskRouter.resolve(text, null, null, false, true, false, true, true)
            assertFalse(text, route.askPlanner)
            assertTrue(text, route.rejectList)
            assertFalse(text, TaskRouter.resolve(text, null, null, false, true, true, true, true).usesCloud)
        }
    }

    @Test fun intactSearchesAndStandaloneRequestsRetainTheirRoutes() {
        val text = "Chrome'da kedi ve köpek dostluğu, bakım ara"
        assertEquals(TaskRouting.Route.DEVICE, TaskRouting.choose(text, true, true, true))
        assertEquals("kedi ve köpek dostluğu, bakım", (LightPlan.parse(text)?.single() as LightStep.Chrome).request.value)
        assertEquals(TaskRouting.Route.DEVICE, TaskRouting.choose("Lütfen, Wi-Fi açık mı?", true, true, true))
        assertEquals(TaskRouting.Route.SCOPED_APP, TaskRouting.choose("Spotify'da caz ve blues çal", true, true, true))
        assertEquals(TaskRouting.Route.TEXT_PLAN, TaskRouting.choose("Ekran karanlık, parlaklığı artır", true, true, true))
        assertEquals(TaskRouting.Route.DEVICE, TaskRouting.choose("Toplam ve boş alanı göster ve Wi-Fi açık mı?", true, true, true))
    }

    @Test fun sentencesWithQuestionMarksAreFullLocalPlansOrRejected() {
        val wifi = LightStep.Phone(PhoneTask.Action.WIFI_STATUS)
        val battery = LightStep.Phone(PhoneTask.Action.BATTERY_LEVEL)
        val date = LightStep.Phone(PhoneTask.Action.CALENDAR_DATE)
        assertEquals(listOf(wifi, battery), LightPlan.parse("Wi-Fi açık mı? Şarjım yüzde kaç?"))
        assertEquals(listOf(wifi, battery, date), LightPlan.parse("Wi-Fi acik mi? Sonra sarjim yuzde kac? Bugun hangi gun?"))
        for (bad in listOf("Wi-Fi açık mı? Sonra Wi-Fi'yi kapat", "Arşivi sıkıştır? Şarjım yüzde kaç?",
            "Wi-Fi açık mı? Pil seviyesi kaç? Bugün hangi gün? Saat kaç?")) {
            assertNull(bad, LightPlan.parse(bad))
            assertEquals(bad, TaskRouting.Route.FORMAT_REJECTED, TaskRouting.choose(bad, true, true, true))
            assertTrue(bad, TaskRouter.resolve(bad, null, null, false, true, false, true, true).rejectList)
        }
        val search = LightPlan.parse("Chrome'da ne zaman? saat kaç ara")?.single() as LightStep.Chrome
        assertEquals("ne zaman? saat kaç", search.request.value)
    }

    @Test fun inlineNumberedListsKeepTheSameRulesAsNumberedRows() {
        val wifi = LightStep.Phone(PhoneTask.Action.WIFI_STATUS)
        val day = LightStep.Phone(PhoneTask.Action.CALENDAR_DATE)
        val format = LightStep.Phone(PhoneTask.Action.CLOCK_FORMAT_24)
        assertEquals(listOf(wifi, day), LightPlan.parse("1. Wi-Fi açık mı? 2. Bugün hangi gün?"))
        assertEquals(listOf(wifi, format, day), LightPlan.parse("1) Wi-Fi açık mı 2) Telefon 24 saat biçiminde mi 3) Bugün hangi gün"))
        assertEquals(listOf(wifi, day), LightPlan.parse("1. Wi-Fi açık mı?; 2. Bugün hangi gün?"))
        for (bad in listOf("1. Wi-Fi açık mı? 3. Bugün hangi gün?", "2. Wi-Fi açık mı? 3. Bugün hangi gün?",
            "1. Wi-Fi açık mı? 2. Wi-Fi açık mı? 2. Bugün hangi gün?", "1. Wi-Fi açık mı? 02. Bugün hangi gün?",
            "1. Wi-Fi açık mı? 2. Wi-Fi'yi kapat", "1. Wi-Fi açık mı? 2. Saat kaç? 3. Bugün hangi gün? 4. Pil yüzde kaç?",
            "1. Wi-Fi açık mı? 2.", "1. Wi-Fi açık mı? 2. Chrome'da maç ara")) {
            assertNull(bad, LightPlan.parse(bad))
            assertEquals(bad, TaskRouting.Route.FORMAT_REJECTED, TaskRouting.choose(bad, true, true, true))
            assertTrue(bad, TaskRouter.resolve(bad, null, null, false, true, false, true, true).rejectList)
        }
        val search = LightPlan.parse("Chrome'da 1. bölüm 2. bölüm ara")?.single() as LightStep.Chrome
        assertEquals("1. bölüm 2. bölüm", search.request.value)
    }

    @Test fun newPairsKeepDeviceFactsInTheOrderRequested() {
        fun actions(goal: String) = LightPlan.parse(goal)?.map { (it as? LightStep.Phone)?.action }
        assertEquals(listOf(PhoneTask.Action.CHARGE_STATUS, PhoneTask.Action.CALENDAR_DATE),
            actions("Telefonum şarjda mı?; Bugün günlerden ne?"))
        assertEquals(listOf(PhoneTask.Action.AIRPLANE_STATUS, PhoneTask.Action.AUTO_ROTATE_STATUS),
            actions("Uçak modu açık mı, sonra ekran kendi kendine dönüyor mu?"))
    }

    @Test fun modelAndAndroidQuestionsStayLocalAndDoNotMeanIdentifiersOrUpdates() {
        fun actions(goal: String) = LightPlan.parse(goal)?.map { (it as? LightStep.Phone)?.action?.name }
        assertEquals(listOf("DEVICE_MODEL"), actions("Telefonumun modeli ne?"))
        assertEquals(listOf("ANDROID_RELEASE"), actions("Bende hangi Android sürümü var?"))
        assertEquals(listOf("ANDROID_PATCH_LEVEL"), actions("Güvenlik yaması hangi tarih?"))
        assertEquals(listOf("DEVICE_MODEL", "ANDROID_RELEASE", "ANDROID_PATCH_LEVEL"),
            actions("1. Telefonun modeli ne?\n2. Android surumu kac?\n3. Guvenlik yamasi tarihi ne?"))
        listOf("Telefonun IMEI numarasını göster", "Seri numaram nedir?", "Android'i güncelle",
            "Telefon modelini değiştir", "Android sürümü ne; sürümü güncelle")
            .forEach { assertNull(it, LightPlan.parse(it)) }
    }

    @Test fun semicolonInAnExplicitChromeSearchRemainsInTheSearch() {
        val text = "Chrome'da noktalı virgül; kullanım ara"
        val request = LightPlan.parse(text)?.single() as LightStep.Chrome
        assertEquals("noktalı virgül; kullanım", request.request.value)
    }
}