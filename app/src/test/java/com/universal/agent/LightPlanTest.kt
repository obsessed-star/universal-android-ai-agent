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

    @Test fun keepsConjunctionsAndPolitenessInsideTheMatchingCommand() {
        val wifi = LightStep.Phone(PhoneTask.Action.WIFI_STATUS)
        val free = LightStep.Phone(PhoneTask.Action.STORAGE_FREE)
        val summary = LightStep.Phone(PhoneTask.Action.STORAGE_SUMMARY)
        assertEquals(listOf(LightStep.Settings("sound"), wifi),
            LightPlan.parse("Ses ve titreşim ayarlarını aç, sonra Wi-Fi açık mı?"))
        assertEquals(listOf(summary, wifi),
            LightPlan.parse("Toplam ve boş alanı göster ve Wi-Fi açık mı?"))
        assertEquals(listOf(wifi, free),
            LightPlan.parse("Lütfen, Wi-Fi açık mı, sonra boş alanı göster, lütfen?"))
        assertEquals(listOf(wifi, free),
            LightPlan.parse("Wi-Fi açık mı,sonra boş alanı göster"))
    }

    @Test fun neverDropsUnrecognizedTextOrStartsPartOfARejectedSequence() {
        listOf("Toplam ve boş alanı göster ve dosyaları sil",
            "Lütfen, Wi-Fi açık mı, sonra fotoğrafları gönder",
            "Wi-Fi açık mı,, boş alanı göster",
            "Wi-Fi açık mı, boş alanı göster ve sonra fotoğrafları gönder",
            "Toplam ve boş alanı göster ve Wi-Fi açık mı ve ana ekrana dön ve alarm listesini aç")
            .forEach { assertNull(it, LightPlan.parse(it)) }
    }

    @Test fun airplaneAndLocationSwitchQuestionsStayReadOnly() {
        val airplane = LightStep.Phone(PhoneTask.Action.AIRPLANE_STATUS)
        val location = LightStep.Phone(PhoneTask.Action.LOCATION_STATUS)
        assertEquals(listOf(airplane), LightPlan.parse("Telefon uçak modunda mı?"))
        assertEquals(listOf(location), LightPlan.parse("Telefonda konum servisi açık mı?"))
        assertEquals(listOf(airplane, location), LightPlan.parse("Lutfen, ucak modu acik mi, sonra konum acik mi?"))
        assertEquals(listOf(location, airplane), LightPlan.parse("1. Konum açık mı?\n2. Uçak modu açık mı?"))
        listOf("Konumumu bul", "Neredeyim?", "GPS beni görüyor mu?", "Konumumu gönder",
            "Uçak modu açık mı; konumu aç", "Konum açık mı; uçak modunu kapat")
            .forEach { assertNull(it, LightPlan.parse(it)) }
    }

    @Test fun invalidAirplaneModeIsNotReportedAsOff() {
        assertEquals("Uçak modu açık", PhoneTask.airplaneStatus(1))
        assertEquals("Uçak modu kapalı", PhoneTask.airplaneStatus(0))
        assertNull(PhoneTask.airplaneStatus(-1))
        assertNull(PhoneTask.airplaneStatus(2))
    }

    @Test fun formerGuidesAreSingleLocalActions() {
        mapOf(
            "Telefonun zil sesini nasıl yükseltirim?" to LocalAction.RING_UP,
            "Zil sesini yükselt" to LocalAction.RING_UP,
            "MHRS’de randevu almayı adım adım anlat" to LocalAction.MHRS,
            "MHRS'den nasıl randevu alırım?" to LocalAction.MHRS,
            "MHRS randevusu nasıl alınır?" to LocalAction.MHRS,
            "Tahlil sonuçlarıma nereden bakabilirim?" to LocalAction.LAB_RESULTS,
            "Tahlil sonuçlarımı nerede görebilirim?" to LocalAction.LAB_RESULTS,
            "WhatsApp'ta görüntülü arama nasıl yapılır?" to LocalAction.WHATSAPP_VIDEO,
            "WhatsApp üzerinden nasıl görüntülü ararım?" to LocalAction.WHATSAPP_VIDEO,
            "Yazıları nasıl büyütürüm?" to LocalAction.FONT_UP,
            "Yazı boyutunu nasıl büyütürüm?" to LocalAction.FONT_UP,
            "Ekran parlaklığını artır" to LocalAction.BRIGHTNESS_UP,
            "Ekran görüntüsü al" to LocalAction.SCREENSHOT,
            "Chrome'da bu sayfadaki yazıyı büyüt" to LocalAction.PAGE_ZOOM,
            "Klavye harflerini büyüt" to LocalAction.KEYBOARD_UP,
            "Son çektiğim fotoğrafı paylaşmadan göster" to LocalAction.RECENT_PHOTO,
            "Yazıları büyüt" to LocalAction.FONT_UP,
            "Yazı boyutu ayarlarını aç" to LocalAction.FONT_OPEN
        ).forEach { (goal, expected) ->
            assertEquals(goal, listOf(LightStep.Local(expected)), LightPlan.parse(goal))
            assertNull(goal, LightPlan.suggestion(expected.name))
            assertNull(goal, LightPlan.parse("Kamerayı aç sonra $goal"))
        }
        listOf("Bugün randevu al", "Zil sesini açma", "Klavye harflerini büyütme", "Yazıları büyütme", "Ekran görüntüsü alma", "Ekran görüntüsü al ve gönder", "Son çektiğim fotoğrafı paylaş", "Ekran parlaklığını artırma",
            "Tahlil sonuçlarımı gönder", "WhatsApp'ta en son arayanı ara").forEach { assertNull(it, LightPlan.parse(it)) }
    }

    @Test fun brightnessVariantsStayLocalAndRequireAWholePositiveRequest() {
        val expected = listOf(LightStep.Local(LocalAction.BRIGHTNESS_UP))
        for (goal in listOf("parlaklığı arttır", "Parlakligi arttir!", "Lütfen ekran parlaklığını artır",
            "Telefonumun ekran parlaklığını bir kademe yükselt", "Parlaklığı biraz artırır mısın?")) {
            assertEquals(goal, expected, LightPlan.parse(goal))
        }
        for (goal in listOf("parlaklığı artırma", "parlaklığı arttır ve ekran görüntüsü al",
            "otomatik parlaklığı artır", "parlaklığı azalt", "parlaklığı artır sonra kamerayı aç")) {
            assertNull(goal, LightPlan.parse(goal))
        }
    }

    @Test fun volumeVariantsKeepMediaAndRingerSeparate() {
        mapOf("sesi fulle" to LocalAction.MEDIA_MAX, "Lütfen müzik sesini maksimuma çıkar" to LocalAction.MEDIA_MAX,
            "zil sesini sonuna kadar aç" to LocalAction.RING_MAX, "telefonun sesini bir tık yükselt" to LocalAction.MEDIA_UP,
            "Zil sesi artır" to LocalAction.RING_UP, "medya sesini en yükseğe getir lütfen" to LocalAction.MEDIA_MAX)
            .forEach { (goal, action) ->
                assertEquals(goal, listOf(LightStep.Local(action)), LightPlan.parse(goal))
                assertNull(LightPlan.suggestion(action.name))
            }
        for (goal in listOf("sesi fulleme", "mikrofon sesini fulle", "sesi fulle sonra mesaj at")) {
            assertNull(goal, LightPlan.parse(goal))
        }
    }

    @Test fun portalCheckRequiresTheCorrectBrowserDestination() {
        assertTrue(LocalAction.MHRS.atPortal("mhrs.gov.tr/vatandas/#/"))
        assertTrue(LocalAction.LAB_RESULTS.atPortal("https://enabiz.gov.tr/"))
        listOf("mhrs.gov.tr/", "mhrs.gov.tr.attacker.org/vatandas/", "https://user@mhrs.gov.tr/vatandas/",
            "http://mhrs.gov.tr/vatandas/", "mhrs.gov.tr/vatandas-fake").forEach {
            assertFalse(it, LocalAction.MHRS.atPortal(it))
        }
        assertFalse(LocalAction.LAB_RESULTS.atPortal("enabiz.gov.tr.example.com"))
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
