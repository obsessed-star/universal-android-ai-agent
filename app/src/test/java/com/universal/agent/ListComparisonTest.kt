package com.universal.agent
import com.universal.agent.core.*
import com.universal.agent.ui.TaskRouting
import org.junit.Assert.*
import org.junit.Test

class ListComparisonTest {
    @Test fun comparesUniquelyAndPreservesFirstSpelling(){
        for((goal,result) in listOf(
            "Eksikleri bul: süt, ekmek, yumurta | süt, yumurta" to "İkinci listede eksik:\n• ekmek",
            "İki listeyi karşılaştır: süt, ekmek | ekmek, yoğurt" to "Yalnızca birinci listede:\n• süt\n\nYalnızca ikinci listede:\n• yoğurt\n\nOrtak:\n• ekmek",
            "Ortak maddeleri bul: İNCİR; SÜT; İNCİR | incir; süt" to "Ortak:\n• İNCİR\n• SÜT",
            "Eksik kalemleri bul: 1. kalem\n2. defter\n• silgi | defter; kalem" to "İkinci listede eksik:\n• silgi",
            "Liste farkını göster: yeşil   çay, su | Yeşil çay, tuz" to "Yalnızca birinci listede:\n• su\n\nYalnızca ikinci listede:\n• tuz\n\nOrtak:\n• yeşil   çay",
            "Eksikleri göster: 1,5 L süt; ekmek | []" to "İkinci listede eksik:\n• 1,5 L süt\n• ekmek",
            "Ortak olanları göster: ışık, incir | IŞIK; İNCİR" to "Ortak:\n• ışık\n• incir",
            "Listeleri karşılaştır: süt, sonucu sesli oku, Wi-Fi aç | süt" to "Yalnızca birinci listede:\n• sonucu sesli oku\n• Wi-Fi aç\n\nYalnızca ikinci listede: Yok\n\nOrtak:\n• süt"
        )){
            assertEquals(goal,result,LocalTextTools.transform(goal))
            assertEquals(goal,TaskRouting.Route.LOCAL_TEXT,TaskRouting.choose(goal,false,false,false,false))
            assertEquals(goal,TaskRouting.Route.LOCAL_TEXT,TaskRouting.choose(goal,true,true,true,true))
            assertFalse(goal,RemotePlan.eligible(goal))
            assertFalse(goal,SpeechCommand.isRequest(goal))
        }
    }
    @Test fun malformedListNeverFallsThroughToOtherActions(){
        for(goal in listOf("Eksikleri bul: süt","Ortak maddeleri bul: süt | ",
            "Listeleri karşılaştır: süt | yoğurt | yumurta",
            "Listeleri karşılaştır ve paylaş: süt | un",
            "Eksikleri bul: süt | "+"x".repeat(96))){
            assertTrue(goal,ListComparison.isRequest(goal))
            assertNull(goal,LocalTextTools.transform(goal))
            assertFalse(goal,RemotePlan.eligible(goal))
        }
        assertFalse(ListComparison.isRequest("Chrome'da liste ara"))
    }
}
