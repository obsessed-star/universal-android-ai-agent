package com.universal.agent

import com.universal.agent.core.TextRedaction
import com.universal.agent.core.RemotePlan
import com.universal.agent.ui.TaskRouting
import org.junit.Assert.*
import org.junit.Test

class TextRedactionTest {
    @Test fun masksSelectedPatternsAndPreservesUnrelatedText(){
        for((goal,expected) in listOf(
            "Kişisel bilgileri maskele: E-posta test@example.com, telefon +90 (532) 123 45 67." to TextRedaction.Result("E-posta [E-POSTA], telefon [TELEFON].",1,1,0),
            "Metni maskele: TR00 0000 0000 0000 0000 0000 00\nRandevu 14:30." to TextRedaction.Result("[IBAN]\nRandevu 14:30.",0,0,1),
            "İletişim bilgilerini gizle: Tel: 5321234567; a+b@example.org" to TextRedaction.Result("Tel: [TELEFON]; [E-POSTA]",1,1,0),
            "Maskele: Hat +1 (202) 555-0100; tarih 2026-12-15." to TextRedaction.Result("Hat [TELEFON]; tarih 2026-12-15.",0,1,0),
            "Bu metni gizle: 0532-123-45-67, 0 (212) 555-01-23" to TextRedaction.Result("[TELEFON], [TELEFON]",0,2,0),
            "Bilgileri maskele: Sipariş 123456, fiyat 150 TL." to TextRedaction.Result("Sipariş 123456, fiyat 150 TL.",0,0,0),
            "Metni maskele: Wi-Fi aç ve sonucu sesli oku: ornek@example.net" to TextRedaction.Result("Wi-Fi aç ve sonucu sesli oku: [E-POSTA]",1,0,0),
            "Maskele: TR000000000000000000000000; destek@örnek.test" to TextRedaction.Result("[IBAN]; [E-POSTA]",1,0,1)
        )){
            assertEquals(goal,expected,TextRedaction.mask(goal))
            assertEquals(goal,TaskRouting.Route.REDACT,TaskRouting.choose(goal,false,false,false,false))
            assertEquals(goal,TaskRouting.Route.REDACT,TaskRouting.choose(goal,true,true,true,true))
            assertFalse(goal,RemotePlan.eligible(goal))
        }
    }
    @Test fun incompleteRedactionNeverFallsThroughToAProvider(){
        for(goal in listOf("Maskele","Maskele:","Maskele ve gönder: test@example.com","Metni maskele: "+"x".repeat(2601))){
            assertTrue(goal,TextRedaction.isRequest(goal))
            assertNull(goal,TextRedaction.mask(goal))
            assertFalse(goal,RemotePlan.eligible(goal))
        }
        assertFalse(TextRedaction.isRequest("Wi-Fi ayarlarını aç"))
    }
}
