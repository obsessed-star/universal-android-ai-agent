package com.universal.agent
import com.universal.agent.core.*
import com.universal.agent.ui.TaskRouting
import org.junit.Assert.*
import org.junit.Test

class SpeechCommandTest {
    @Test fun onlyReadsLiteralPayloadWithLocalRoute(){
        for(input in listOf("Sesli oku: Merhaba Dünya.", "Bu metni sesli okur musun: Bugün hava güzel.", "Yazdigimi sesli oku: Yarın görüşürüz.", "Lütfen şunu sesli oku: Bir, iki, üç.", "Sesli okur musun: İyi geceler.","Sesli oku: Wi-Fi'yi aç ve bir mesaj gönder.")){
            assertEquals(input,input.substringAfter(':').trim(),SpeechCommand.payload(input))
            assertEquals(input,TaskRouting.Route.LOCAL_SPEECH,TaskRouting.choose(input,false,false,false,false))
            assertEquals(input,TaskRouting.Route.LOCAL_SPEECH,TaskRouting.choose(input,true,true,true,true))
            assertFalse(input,RemotePlan.eligible(input))
        }
    }
    @Test fun malformedSpeechIsNotSentToAnAgent(){
        for(input in listOf("Sesli oku","Sesli oku:","Sesli oku ve gönder: merhaba","Sesli oku: "+"A".repeat(1001))){
            assertTrue(input,SpeechCommand.isRequest(input))
            assertNull(input,SpeechCommand.payload(input))
            assertFalse(input,RemotePlan.eligible(input))
        }
        assertFalse(SpeechCommand.isRequest("Canlı altyazıyı aç"))
    }
}
