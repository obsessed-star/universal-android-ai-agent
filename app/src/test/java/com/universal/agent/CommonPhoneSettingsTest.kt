package com.universal.agent
import com.universal.agent.core.*
import com.universal.agent.ui.TaskRouting
import org.junit.Assert.*
import org.junit.Test

class CommonPhoneSettingsTest {
    private val cases=listOf(
        "Bilgisayara telefonumdan internet vermek için hangi ayara gideyim?" to "HOTSPOT",
        "Telefonun internetini paylaştığım ayarı göster" to "HOTSPOT",
        "Mobil erişim noktası ayarlarını açar mısın?" to "HOTSPOT",
        "Yazıları okumakta zorlanıyorum, yazı boyutu ayarını göster" to "TEXT_READING",
        "Telefondaki yazıları büyüttüğüm sayfayı aç" to "TEXT_READING",
        "Yazıyla ekran boyutunu ayarladığım yere götür" to "TEXT_READING",
        "Gece ekran gözümü alıyor, gece ışığı ayarını göster" to "NIGHT_DISPLAY",
        "Ekranın mavi ışığını azalttığım ayarı aç" to "NIGHT_DISPLAY",
        "Gece ışığı ayarlarına götür" to "NIGHT_DISPLAY"
    )
    @Test fun commonPhrasingsOpenOnlyTheRightLocalSettings() {
        val skipped=cases.filterNot { (s,page) ->
            DirectSettingsPages.parse(s)?.name==page &&
                TaskRouting.choose(s,true,true,true,true)==TaskRouting.Route.DIRECT_SETTINGS &&
                TaskRouting.choose(s,false,false,false,false)==TaskRouting.Route.DIRECT_SETTINGS &&
                !RemotePlan.eligible(s)
        }
        assertTrue(skipped.joinToString(" | "),skipped.isEmpty())
    }
    @Test fun doesNotClaimOrApplyASettingChange() {
        for(s in listOf("Mobil erişim noktası ayarlarını açma","Telefonun internetini paylaşmaya başla",
            "Gece ışığı ayarlarına götür ve etkinleştir", "Şimdi yazıları büyüt",
            "Ekranın mavi ışığını azalttığım ayarı aç ve yüzde elliye ayarla")) {
            assertNull(s,DirectSettingsPages.parse(s))
        }
    }
}