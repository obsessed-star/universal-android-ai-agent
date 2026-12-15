package com.universal.agent
import com.universal.agent.core.LightPlan
import com.universal.agent.core.OrbitTaskHelp
import com.universal.agent.ui.TaskRouting
import org.junit.Assert.*
import org.junit.Test

/** Compare natural wording against the prior physical-device command set. */
class ElderWordingRegressionTest {
    @Test fun naturalPhrasesPreserveTheActualOperation() {
        val canonical = listOf(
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
        val natural = listOf(
            "Telefonun ayarlarını açar mısın?",
            "Görüntü ayarlarını gösterir misin?",
            "Kablosuz ağ ayarlarına gir.",
            "Mavi diş ayarlarını gösterir misin?",
            "Depolama alanı ayarlarını açar mısın?",
            "Yüklü uygulamaları göster.",
            "Telefondaki yazıları bir kademe büyüt.",
            "Yazı boyutu ayarlarını göster.",
            "Erişebilirlik menüsüne git.",
            "Ekranı biraz daha aydınlık yap.",
            "Kablosuz ayarlarını göster.",
            "Kablosuz bağlantının durumunu bana söyle.",
            "Telefonumun hafızasında ne kadar boş yer kaldığını söyler misin?",
            "Ekranın bir resmini çeker misin?",
            "Beni ana ekrana geri götür.",
            "Kurulu alarmları bir gösterir misin?",
            "Kamerayı açar mısın?",
            "Galeriyi göster.",
            "Rehberimi açar mısın?",
            "Ses ve titreşim ayarlarını gösterir misin?",
            "Chrome tarayıcısını açar mısın?",
            "Chrome'da bir yeni sekme aç.",
            "Chrome'da Samsun belediyesi çalışma saatlerini ara, olur mu?",
            "Lütfen, Chrome'da MHRS ana sayfasını aç.",
            "Tarayıcıda bu sayfadaki yazıları büyüt.",
            "Chrome'da sayfada randevu kelimesini bul, lütfen.",
            "Chrome'da sayfayı aşağı kaydır, olur mu?",
            "Lütfen, Chrome'da önceki sayfaya dön.",
            "En son çektiğim fotoğrafı paylaşmadan göster.",
            "WhatsApp'ta görüntülü konuşmayı nasıl yaparım?",
            "MHRS'den randevu almak için neye basacağımı anlat.",
            "Tahlil sonuçlarımı nereden göreceğimi anlat.",
            "Telefonun çalma sesini nasıl yükseltirim?",
            "Klavyedeki harfleri büyüt, olur mu?"
        )
        assertEquals(34,natural.size)
        val mismatches = mutableListOf<String>()
        for ((index,text) in natural.withIndex()) {
            val source = canonical[index]
            if (index + 1 in 30..33) {
                if (OrbitTaskHelp.forCommand(source) != OrbitTaskHelp.forCommand(text) ||
                    TaskRouting.choose(text,false,false) != TaskRouting.Route.LOCAL_HELP) mismatches += "help #"+(index+1)+": "+text
            } else if (LightPlan.parse(source) != LightPlan.parse(text) ||
                TaskRouting.choose(text,false,false) != TaskRouting.Route.DEVICE) mismatches += "action #"+(index+1)+": "+text
        }
        assertTrue(mismatches.joinToString("\n"),mismatches.isEmpty())
    }

    @Test fun naturalLanguageDoesNotMakeUnrelatedOrNegatedRequestsExecutable() {
        for (text in listOf("Ekranı biraz aydınlık yapma", "Ana ekrana geri götürme",
            "Ekranın resmini çek ve gönder", "Görüntülü arama başlat ve ödeme yap",
            "Chrome'u açma", "Bu ekranın resmini her gün çek", "Ekranı en parlak yap ve Bluetooth'u kapat")) {
            assertNull(text,LightPlan.parse(text))
        }
    }
}