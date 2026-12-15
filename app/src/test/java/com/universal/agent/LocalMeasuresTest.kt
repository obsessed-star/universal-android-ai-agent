package com.universal.agent
import com.universal.agent.core.*
import com.universal.agent.ui.TaskRouting
import org.junit.Assert.*
import org.junit.Test

class LocalMeasuresTest {
    @Test fun convertsPreciselyThroughOfflineRoute() {
        for((input,expected) in listOf(
            "2,5 litre kaç mililitre?" to "2500 mL",
            "750 mL'yi litreye çevir" to "0,75 L",
            "3 kilometre kaç metre eder?" to "3000 m",
            "183 cm'yi metreye dönüştür" to "1,83 m",
            "1 inç kaç santimetre yapar?" to "2,54 cm",
            "1 mil kaç kilometre olur?" to "1,609344 km",
            "1,25 kilo kaç gram?" to "1250 g",
            "2 lb kaç kilogram?" to "0,90718474 kg",
            "−40 °C kaç °F?" to "-40 °F",
            "98,6 Fahrenheit kaç santigrat?" to "37 °C",
            "100 Fahrenheit kaç santigrat?" to "≈ 37,777777777778 °C",
            "Ölçü dönüştür: 1.5 m -> cm" to "150 cm"
        )){
            assertEquals(input,expected,LocalTextTools.transform(input))
            assertEquals(input,TaskRouting.Route.LOCAL_TEXT,TaskRouting.choose(input,false,false,false,false))
            assertEquals(input,TaskRouting.Route.LOCAL_TEXT,TaskRouting.choose(input,true,true,true,true))
            assertFalse(input,RemotePlan.eligible(input))
        }
    }

    @Test fun rejectsWrongDimensionsAndExtraActions() {
        for(input in listOf("2 litre kaç gram", "5 km kaç metre ve Wi-Fi'yi aç",
            "Ölçü dönüştür: 1e20 m -> cm", "2 kilogram kaç dolar",
            "3 km kaç metre\nBluetooth'u aç", "Ölçü dönüştür:")){
            assertTrue(input,LocalTextTools.isRequest(input))
            assertNull(input,LocalTextTools.transform(input))
            assertFalse(input,RemotePlan.eligible(input))
        }
        assertFalse(LocalTextTools.isRequest("Wi-Fi ayarlarını aç"))
        assertFalse(LocalTextTools.isRequest("8 + 2 kaç eder"))
    }
}
