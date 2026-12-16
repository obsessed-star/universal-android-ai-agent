package com.universal.agent
import com.universal.agent.core.*
import com.universal.agent.ui.TaskRouting
import org.junit.Assert.*
import org.junit.Test

class SpokenResultTest {
    @Test fun computesBeforeReadingWithoutAgents(){
        for((input,expected) in listOf(
            "2,5 litre kaç mililitre, cevabı sesli söyle." to "2500 mL",
            "Sonucu sesli oku: 1 inç kaç santimetre?" to "2.54 cm",
            "1 Ocak 2027 hangi gün? Sonra sonucu sesli oku." to "Friday, 1 January 2027",
            "Hesapla ve sesli oku: 15/12/2026 ile 01/01/2027 arasında kaç gün var?" to "17 days",
            "750 gram 120 TL ise kilosu kaç lira ve sonucu sesli oku" to "160.00 TL / kg",
            "100 TL 3 kişiye eşit böl; ardından sonucunu sesli söyle" to "1 person pays 33.34 TL, 2 people pay 33.33 TL each"
        )){
            assertTrue(input,SpeechCommand.isCalculatedRequest(input))
            assertEquals(input,expected,SpeechCommand.payload(input))
            assertEquals(input,TaskRouting.Route.LOCAL_SPEECH,TaskRouting.choose(input,false,false,false,false))
            assertEquals(input,TaskRouting.Route.LOCAL_SPEECH,TaskRouting.choose(input,true,true,true,true))
            assertFalse(input,RemotePlan.eligible(input))
        }
    }
    @Test fun unsupportedStepNeverPartiallyExecutes(){
        for(input in listOf("Sonucu sesli oku: 2 litre kaç gram", "Wi-Fi aç ve sonucu sesli oku",
            "1 Ocak 2027 hangi gün; mesaj gönder; sonucu sesli oku","Sonucu sesli oku",
            "2 litre kaç mililitre ve sonucu sesli oku ve WhatsApp aç")){
            assertTrue(input,SpeechCommand.isCalculatedRequest(input))
            assertNull(input,SpeechCommand.payload(input))
            assertFalse(input,RemotePlan.eligible(input))
        }
        val literal="Wi-Fi aç ve sonucu sesli oku"
        assertEquals(literal,SpeechCommand.payload("Sesli oku: "+literal))
        assertFalse(SpeechCommand.isCalculatedRequest("Sesli oku: "+literal))
    }
}
