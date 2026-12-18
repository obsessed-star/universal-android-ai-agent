package com.universal.agent
import com.universal.agent.core.*
import org.junit.Assert.*
import org.junit.Test

class ClockTabsTest {
    @Test fun exactDestinationAndPhrasing() {
        val probes=listOf(
            "Kronometre sekmesini aç." to "STOPWATCH",
            "Geçen süreyi ölçen ekranı göster." to "STOPWATCH",
            "Kronoemtre ekranını göster." to "STOPWATCH",
            "Zamanlayıcı menüsünü açar mısın?" to "TIMERS",
            "Geri sayımların olduğu ekranı göster." to "TIMERS",
            "Geri sayım sekmesini aç." to "TIMERS",
            "Dünya saatlerini göster." to "WORLD",
            "Başka ülkelerde saatin kaç olduğu bölümü göster." to "WORLD",
            "Dünya saati sekmesini aç." to "WORLD",
            "Dünya saati şehir listesini aç." to "PICKER",
            "Dünya saatinde Londra’yı bul." to "Londra",
            "Saat uygulamasında Paris’i dünya saatinde göster." to "Paris",
            "Dünya saatinde Tokyo'yu ara." to "Tokyo"
        )
        for ((p,expected) in probes) {
            val t=(LightPlan.parse(p)?.singleOrNull() as? LightStep.Utility)?.task as? EverydayTask.ClockView
            val actual=t?.let { it.city ?: if(it.cityPicker) "PICKER" else it.tab.name }
            assertEquals(p,expected,actual)
        }
    }
    @Test fun cityNameMustMatchEntireNameBeforeCountry() {
        assertTrue(ClockTabs.cityRowMatches("Tokyo, Japonya","Tokyo"))
        assertTrue(ClockTabs.cityRowMatches("Londra, Birleşik Krallık","Londra"))
        assertFalse(ClockTabs.cityRowMatches("Parisville, Kanada","Paris"))
        assertFalse(ClockTabs.cityRowMatches("Japonya, Tokyo","Tokyo"))
    }
    @Test fun navigationDoesNotBecomeAClockChange() {
        for(p in listOf("Kronometreyi başlat","Kronometreyi sıfırla","Dünya saatine Paris'i ekle",
            "Dünya saatinde Paris'i bul ve ekle","Dünya saatinde Tokyo'yu ara ve Londra'yı sil","Dünya saatlerini açma",
            "Dünya saatlerini göster; alarmı kapat")) {
            assertFalse(p,(LightPlan.parse(p)?.singleOrNull() as? LightStep.Utility)?.task is EverydayTask.ClockView)
        }
    }
}
