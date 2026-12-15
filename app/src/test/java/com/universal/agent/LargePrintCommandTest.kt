package com.universal.agent
import com.universal.agent.core.*
import com.universal.agent.ui.TaskRouting
import org.junit.Assert.*
import org.junit.Test

class LargePrintCommandTest {
    @Test fun routesLiteralTextWithoutChangingItsCasingOrExecutingIt(){
        for((goal,value) in listOf(
            "Büyük yazıyla göster: Saat 10.30’da buluşalım." to "Saat 10.30’da buluşalım.",
            "Bu metni büyük göster: İĞDE ve ılık çay" to "İĞDE ve ılık çay",
            "Büyük puntoda göster: 12/A\nİkinci kat" to "12/A\nİkinci kat",
            "Okuma görünümü: Market: süt, ekmek" to "Market: süt, ekmek",
            "Lütfen sunu buyuk goster: Bir, iki, üç." to "Bir, iki, üç.",
            "Bunu büyük göster: Wi-Fi kapat ve sonucu sesli oku." to "Wi-Fi kapat ve sonucu sesli oku."
        )){
            assertEquals(goal,value,LargePrintCommand.parse(goal))
            assertEquals(goal,TaskRouting.Route.LARGE_PRINT,TaskRouting.choose(goal,false,false,false,false))
            assertEquals(goal,TaskRouting.Route.LARGE_PRINT,TaskRouting.choose(goal,true,true,true,true))
            assertFalse(goal,RemotePlan.eligible(goal))
        }
    }
    @Test fun validatesLimitsAndKeepsFontSettingsIndependent(){
        for(goal in listOf("Büyük yazıyla göster","Büyük yazıyla göster:","Büyük yazıyla göster ve paylaş: selam","Okuma görünümü: "+"a".repeat(2001))){
            assertTrue(goal,LargePrintCommand.isRequest(goal))
            assertNull(goal,LargePrintCommand.parse(goal))
            assertFalse(goal,RemotePlan.eligible(goal))
        }
        assertFalse(LargePrintCommand.isRequest("Telefon yazısını büyüt"))
        assertEquals(36,ReadingScale.EXTRA_LARGE.sp)
        assertEquals(48,ReadingScale.EXTRA_LARGE.bigger().sp)
        assertEquals(60,ReadingScale.MAXIMUM.bigger().sp)
        assertEquals(28,ReadingScale.LARGE.smaller().sp)
    }
}
