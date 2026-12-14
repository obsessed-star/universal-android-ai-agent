package com.universal.agent
import com.universal.agent.core.LightPlan
import com.universal.agent.ui.TaskRouting
import org.junit.Assert.*
import org.junit.Test

/** The physical-device acceptance checklist. This test covers interpretation, not execution. */
class Orbit34CommandCatalogTest {
    @Test fun eachOriginalRequestResolvesToAnOfflineAction() {
        val requests = listOf(
            "Ayarları aç",
            "Ekran ayarlarını aç",
            "Wi-Fi ayarlarını aç",
            "Bluetooth ayarlarını aç",
            "Depolama ayarlarını aç",
            "Uygulama ayarlarını aç",
            "Yazıları büyüt",
            "Yazı boyutu ayarlarını aç",
            "Erişilebilirlik ayarlarını aç",
            "Ekran parlaklığını artır",
            "İnternet ayarlarını göster",
            "Wi-Fi açık mı?",
            "Telefonumda ne kadar boş yer var?",
            "Ekran görüntüsü al",
            "Ana ekrana dön",
            "Alarm listesini aç",
            "Kamerayı aç",
            "Fotoğraflarımı aç",
            "Kişilerimi aç",
            "Ses ayarlarını aç",
            "Chrome'u aç",
            "Chrome'da yeni sekme aç",
            "Chrome'da Samsun belediyesi çalışma saatlerini ara",
            "Chrome'da MHRS ana sayfasını aç",
            "Chrome'da bu sayfadaki yazıyı büyüt",
            "Chrome'da sayfada randevu kelimesini bul",
            "Chrome'da sayfayı aşağı kaydır",
            "Chrome'da önceki sayfaya dön",
            "Son çektiğim fotoğrafı paylaşmadan göster",
            "WhatsApp'ta görüntülü arama nasıl yapılır?",
            "MHRS'de randevu almayı adım adım anlat",
            "Tahlil sonuçlarıma nereden bakabilirim?",
            "Telefonun zil sesini nasıl yükseltirim?",
            "Klavye harflerini büyüt"
        )
        assertEquals(34, requests.size)
        requests.forEachIndexed { index, request ->
            val plan = LightPlan.parse(request)
            println("ORBIT_CATALOG ${index + 1} ${plan?.firstOrNull()?.javaClass?.simpleName ?: "UNSUPPORTED"}")
            assertNotNull("#${index + 1}: $request", plan)
            val route = if (index + 1 in 30..33) TaskRouting.Route.LOCAL_HELP else TaskRouting.Route.DEVICE
            assertEquals(request, route, TaskRouting.choose(request, false, false))
        }
    }
}
