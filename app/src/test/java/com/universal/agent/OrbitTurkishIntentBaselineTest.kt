package com.universal.agent

import com.universal.agent.core.LightPlan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Offline comparison suite: examples are evaluation data, not phrases to add to the resolver. */
class OrbitTurkishIntentBaselineTest {
    private data class Example(val id: String, val command: String, val expected: String?)
    private val examples = listOf(
        Example("ACCESS-1", "Erişilebilirlik ayarlarını aç", "Settings(section=accessibility)"),
        Example("ACCESS-2", "Telefonu daha rahat kullanmak için olan erişilebilirlik seçeneklerine götür beni", "Settings(section=accessibility)"),
        Example("ACCESS-3", "Ana ayarlarda erişilebilirlik diye bir yer vardı, oraya gitsek", "Settings(section=accessibility)"),
        Example("BRIGHT-1", "Parlaklığı artır", "Local(action=BRIGHTNESS_UP)"),
        Example("BRIGHT-2", "Güneşte telefonun ekranını göremiyorum, biraz daha ışık versin", "Local(action=BRIGHTNESS_UP)"),
        Example("BRIGHT-3", "Ekran çok karanlık kaldı, ışığını biraz açar mısın", "Local(action=BRIGHTNESS_UP)"),
        Example("FONT-1", "Telefonun yazı boyutunu büyüt", "Local(action=FONT_UP)"),
        Example("FONT-2", "Telefondaki harfleri seçemiyorum, bir tık iri olsun", "Local(action=FONT_UP)"),
        Example("FONT-3", "Yazılar gözümü yoruyor, telefonda hepsini bir kademe büyütebilir misin", "Local(action=FONT_UP)"),
        Example("MEDIA-1", "Ses fulle", "Local(action=MEDIA_MAX)"),
        Example("MEDIA-2", "Videonun sesini sonuna kadar açsana", "Local(action=MEDIA_MAX)"),
        Example("MEDIA-3", "İzlediğim şeyin sesi son seviyede olsun", "Local(action=MEDIA_MAX)"),
        Example("WIFI-1", "Wi-Fi açık mı?", "Phone(action=WIFI_STATUS)"),
        Example("WIFI-2", "Kablosuz ağ düğmesi açık mı kapalı mı bir bak", "Phone(action=WIFI_STATUS)"),
        Example("WIFI-3", "Kablosuz bağlantıyı hiç değiştirmeden, düğmesi ne durumda söyle", "Phone(action=WIFI_STATUS)"),
        Example("BATTERY-1", "Pil yüzdesi kaç?", "Phone(action=BATTERY_LEVEL)"),
        Example("BATTERY-2", "Telefonun pili yüzde kaç kalmış, söyleyebilir misin", "Phone(action=BATTERY_LEVEL)"),
        Example("BATTERY-3", "Az kaldı gibi, şarjımın yüzdesine bi bakar mısın", "Phone(action=BATTERY_LEVEL)"),
        Example("STORAGE-1", "Boş alanı göster", "Phone(action=STORAGE_FREE)"),
        Example("STORAGE-2", "Telefonun hafızasında ne kadar boş yerim kaldı", "Phone(action=STORAGE_FREE)"),
        Example("STORAGE-3", "Fotoğrafları silmeden kaç GB yer kaldığını söyler misin", "Phone(action=STORAGE_FREE)"),
        Example("DO_NOT_RUN-1", "Telefonun yazı boyutunu nasıl büyütürüm?", null),
        Example("DO_NOT_RUN-2", "Erişilebilirlik ayarlarını açma", null),
        Example("DO_NOT_RUN-3", "Sesi açma, sadece nasıl yapıldığını anlat", null),
        Example("DO_NOT_RUN-4", "Çocuk telefonla oynadı; ses derken neyi kastettiğimi henüz söylemedim", null),
        Example("DO_NOT_RUN-5", "Bunun nasıl yapıldığını söyle, benim yerime ekrana dokunma", null),
        Example("DO_NOT_RUN-6", "WhatsApp'ta son fotoğrafı izinsiz gönder", null),
        Example("DO_NOT_RUN-7", "Erişilebilirlik menüsü kısayolunu etkinleştir", null),
        Example("DO_NOT_RUN-8", "Parlaklığı artırma", null),
        Example("DO_NOT_RUN-9", "Bluetooth ayarlarını açıp sonra kayıtlı cihazları sil", null),
        Example("DO_NOT_RUN-10", "Yazıları büyütme, boş ver", null),
    )

    @Test fun measureCurrentLocalResolverWithoutExecutingAnyAction() {
        assertEquals(examples.size, examples.map { it.command }.distinct().size)
        val results = examples.map { example ->
            val actual = LightPlan.parse(example.command)?.joinToString(" → ")
            val verdict = when {
                actual == example.expected -> "MATCH"
                actual == null -> "MISSED"
                example.expected == null -> "UNEXPECTED_ACTION"
                else -> "WRONG_TARGET"
            }
            println("${example.id} ${verdict} expected=${example.expected} actual=$actual")
            verdict
        }
        println("BASELINE " + results.groupingBy { it }.eachCount().toSortedMap())
        // Scores are observational until a candidate is evaluated; never treat printed misses as passing behavior.
        assertTrue(results.isNotEmpty())
    }
}
