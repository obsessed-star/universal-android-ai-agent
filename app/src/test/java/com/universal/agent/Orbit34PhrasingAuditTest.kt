package com.universal.agent
import com.universal.agent.core.LightPlan
import com.universal.agent.core.OrbitTaskHelp
import com.universal.agent.ui.TaskRouting
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

/** Fixed challenge set. Baseline labels come from the verified 34-task catalog, not the challenge text. */
class Orbit34PhrasingAuditTest {
    @Test fun auditFourUnseenPhrasingsPerTask() {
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
        val cases = listOf(
            listOf("Telefonun genel ayarlarına girebilir misin?", "Telefonumu düzenlediğim ana ayar sayfası nerede, onu aç.", "Bir ayarları açsana.", "Telefonun ayarlarını açr mısın?"),
            listOf("Ekran ayarlarını gösterir misin?", "Ekranın rengini ve ışığını ayarladığım sayfaya götür.", "Şu ekran ayarına bi gir.", "Ekran ayrlarnı aç."),
            listOf("Kablosuz bağlantı ayarlarını açabilir misin?", "Evin kablosuz ağına bağlandığım ayar ekranını aç.", "Vayfay ayarına girelim.", "Wif-fi ayarlarını aç."),
            listOf("Bluetooth ayarlarına girebilir misin?", "Şu kablosuz kulaklığı eşlediğim Bluetooth ekranını aç.", "Mavi dişin ayarını bi aç.", "Bluetoth ayarlarına gir."),
            listOf("Dahili depolama ayarlarını gösterir misin?", "Telefonda nelerin yer kapladığı ayar sayfasına götür.", "Hafıza ayarını aç hele.", "Depolama ayrlarını aç."),
            listOf("Uygulama ayarlarına girebilir misin?", "Telefona yüklediklerimin listesini görmek istiyorum, aç.", "Telefondaki uygulamaları bi göster.", "Uygulma ayarlarını aç."),
            listOf("Telefondaki yazıları biraz büyütür müsün?", "Yazıları okumakta zorlanıyorum, telefondaki harfleri büyüt.", "Yazıları bi tık büyüt.", "Yazıları büyütür müsünn?"),
            listOf("Telefonun yazı boyutu ayarlarını açabilir misin?", "Yazının boyunu seçtiğim ekranı göster, boyutu değiştirme.", "Yazı tipi ayarına bi gir.", "Yazı boyutu ayarlarnı aç."),
            listOf("Erişilebilirlik bölümünü gösterir misin?", "Görme ve işitme yardımlarının olduğu telefon ayarını aç.", "Erişebilirlik menüsünü bi aç.", "Erişilebilrlik ayarlarını aç."),
            listOf("Ekran ışığını biraz artırabilir misin?", "Ekran fazla karanlık, ışığını bir kademe yükselt.", "Ekranı bi tık daha aydınlık yap.", "Ekran parlaklıgını arıtr."),
            listOf("İnternet ayarlarına girebilir misin?", "Kablosuz internete bağlandığım ayar ekranını aç.", "Şu internet ayarına bi gir.", "İntrnet ayarlarını göster."),
            listOf("Wi-Fi açık olup olmadığını bana söyler misin?", "Kablosuz ağ düğmesi açık mı, durumunu söyle.", "Vayfay açık mı bende?", "Wi-Fi açk mı?"),
            listOf("Telefonumda ne kadar boş alan kaldığını gösterir misin?", "Yeni fotoğraflar için telefonun hafızasında kaç GB boş yer var?", "Telefonun boş yeri ne kadar, bi söyle.", "Telefonumda ne kadar bos yer var?"),
            listOf("Telefon ekranının görüntüsünü alabilir misin?", "Şu an ekranda olanı fotoğraf gibi kaydet.", "Ekranın resmini çekiver.", "Ekran görntüsü al."),
            listOf("Ana ekrana geri döner misin?", "Uygulama simgelerimin olduğu başlangıç ekranına götür beni.", "Başlangıç ekranına bi dön.", "Ana ekrna dön."),
            listOf("Kurulu alarmları açabilir misin?", "Saat uygulamasındaki alarmların listesini bana göster.", "Alarmları bi aç.", "Alarm listesiini aç."),
            listOf("Kamera uygulamasını açabilir misin?", "Fotoğraf çektiğim telefon uygulamasını aç, çekim yapma.", "Kamerayı bir açsana.", "Kemarayı aç."),
            listOf("Fotoğraflarımı gösterir misin?", "Telefonda çektiğim resimlerin durduğu galeriyi aç.", "Galeriyi bi açsana.", "Galeryi aç."),
            listOf("Kişiler uygulamasını açabilir misin?", "Kayıtlı telefon numaralarımın listesini aç.", "Rehbere bi gir.", "Rehbrimi aç."),
            listOf("Ses ayarlarına girebilir misin?", "Telefonun zilini ve titreşimini ayarladığım ekranı aç.", "Ses ayarına bi gir.", "Ses ayarlarnı aç."),
            listOf("Google Chrome’u açabilir misin?", "İnternete baktığım Chrome tarayıcısını açar mısın?", "Chrome’u bi açsana.", "Chorme'u aç."),
            listOf("Chrome'da yeni bir sekme açar mısın?", "Bu sayfa kalsın, Chrome'da ayrı boş bir sekme aç.", "Chrome'da yeni sekme bi aç.", "Chrome'da yeni sekmme aç."),
            listOf("Lütfen, Chrome'da Samsun belediyesi çalışma saatlerini ara.", "Samsun belediyesi ne zaman çalışıyor, Chrome'da ara.", "Chrome'da Samsun belediyesi çalışma saatlerini bi ara.", "Chrome'da Samsun belediyesi çalışma saatlerini arra."),
            listOf("MHRS'nin ana sayfasına Chrome'dan git.", "Randevu almak için kullandığımız MHRS sitesinin giriş sayfasını Chrome'da aç; randevu alma.", "Chrome'da MHRS sitesini bi aç.", "Chrome'da MHRS ana sayfasını ac."),
            listOf("Chrome'da sayfadaki metni yakınlaştır.", "Bu internet sayfasının yazıları küçük geliyor, yalnız bu sayfayı büyüt.", "Tarayıcıda yazıları bi büyüt.", "Chrome'da bu sayfadaki yazıyı büyüüt."),
            listOf("Chrome'da bu sayfadaki randevu kelimesine git.", "Randevu yazan yeri açık Chrome sayfasında bul.", "Chrome'da sayfada randevu kelimesini bi bul.", "Chrome'da sayfada randevu kelimesini bbul."),
            listOf("Lütfen, Chrome'da bu sayfayı aşağı kaydır.", "Chrome'da sayfanın alt tarafında ne var, sayfayı biraz aşağı indir.", "Chrome'da sayfayı bi aşağı kaydır.", "Chrome'da sayfayı aşağı kaydr."),
            listOf("Chrome'da geri git, lütfen.", "Tarayıcıda az önce baktığım sayfaya geri dön.", "Chrome'da bi önceki sayfaya dön.", "Chrome'da önceki sayfaya dönn."),
            listOf("Çektiğim son fotoğrafı paylaşmadan aç.", "Kamerayla en son çektiğim resmi yalnız bana göster, kimseye gönderme.", "Son çektiğim fotoğrafı bi göster, paylaşma.", "Son çektiğim fotoğrafı paylaşmadan göstr."),
            listOf("WhatsApp üzerinden görüntülü görüşme nasıl açılır?", "WhatsApp’ta karşımdakini ekranda görerek konuşmak için neye basacağımı söyle.", "WhatsApp'ta görüntülü aramayı nasıl yaparım, bi anlat.", "Whatsap'ta görüntülü arama nasıl yapılır?"),
            listOf("MHRS'den randevu almayı bana tarif et.", "MHRS'de hastane randevusu için hangi ekrandan başlayacağımı adım adım anlat.", "MHRS'den randevuyu nasıl alcam?", "MHRS'de randevu nasıl alnır?"),
            listOf("E-Nabız'da tahlil sonuçlarımı nasıl bulacağımı anlat.", "Tahlil sonucum nereden bakılıyor, hangi sayfaya gireceğim?", "Tahlil sonuçlarıma nereden bakcam?", "Tahil sonuçlarıma nereden bakabilirim?"),
            listOf("Telefonun zil sesini nasıl artırırım?", "Telefon çalınca duyamıyorum, zil sesini nasıl yükselteceğimi anlat.", "Zil sesini nasıl açcam, bi göster.", "Telefonun zil sesini nasl yükseltirim?"),
            listOf("Klavyedeki yazı boyutunu artırabilir misin?", "Mesaj yazarken tuşları seçemiyorum, klavyedeki harfleri büyüt.", "Klavyenin harflerini bi büyüt.", "Klavye harflerini büyüüt.")
        )
        val categories = listOf("Kibar", "Dolaylı", "Gündelik", "Yazım hatalı")
        fun classify(s: String): Pair<TaskRouting.Route, Any?> {
            val route = TaskRouting.choose(s,false,false)
            return route to when (route) {
                TaskRouting.Route.LOCAL_HELP -> OrbitTaskHelp.forCommand(s)
                TaskRouting.Route.DEVICE -> LightPlan.parse(s)
                else -> null
            }
        }
        assertEquals(34,canonical.size)
        assertEquals(canonical.size,cases.size)
        assertTrue(cases.all { it.size == 4 })
        assertEquals(136,cases.flatten().toSet().size)
        cases.forEachIndexed { idx, variants ->
            val expected = classify(canonical[idx])
            assertNotNull("Base intent "+(idx+1),expected.second)
            variants.forEachIndexed { style, prompt ->
                val actual = classify(prompt)
                val result = when {
                    actual == expected -> "DOGRU"
                    actual.second == null -> "YEREL_ESLESME_YOK"
                    else -> "YANLIS_NIYET"
                }
                println("ORBIT136 "+JSONObject().put("gorev",idx+1).put("temel",canonical[idx])
                    .put("tur",categories[style]).put("prompt",prompt).put("beklenen",expected.second.toString())
                    .put("bulunan",actual.second?.toString().orEmpty()).put("rota",actual.first.name).put("sonuc",result))
            }
        }
    }
}