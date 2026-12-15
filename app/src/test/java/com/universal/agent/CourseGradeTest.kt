package com.universal.agent
import com.universal.agent.core.*
import com.universal.agent.ui.TaskRouting
import org.junit.Assert.*
import org.junit.Test

class CourseGradeTest {
    @Test fun takesWeightsExplicitlyAndRoundsRequiredScoreUp(){
        for((goal,result) in listOf(
            "Not hesapla: vize 20, vize %40, hedef 50" to "Final hedefi: en az 70 (vize %40, final %60).",
            "Vizem 20, finalim 60, vize %40, ortalamam kaç olur?" to "Ağırlıklı not: 44 (vize %40, final %60).",
            "Vize 40; vize ağırlığı %35; geçme notu 70; finalden kaç almalıyım?" to "Final hedefi: en az 86,16; notlar tam sayıysa 87 (vize %35, final %65).",
            "Finalden kaç almam lazım? vize 91, final %30, hedef 50" to "Bu ağırlıklı ortalama hedefi için finalden 0 yeterli (vize %70, final %30).",
            "Final hedefini hesapla: vize 0, vize %70, hedef 50" to "Finalden 100 alsan da ağırlıklı not en fazla 30 olur (vize %70, final %30).",
            "Ders ortalamasını hesapla: vize 23,5, final 80, final %60" to "Ağırlıklı not: 57,4 (vize %40, final %60).",
            "Vize 55; final 65; vize %45; final %55; ders notum kaç?" to "Ağırlıklı not: 60,5 (vize %45, final %55).",
            "Not hesapla: ara sınav 81,25; final 95,5; vize %25" to "Ağırlıklı not: 91,9375 (vize %25, final %75)."
        )){
            assertEquals(goal,result,LocalTextTools.transform(goal))
            assertEquals(goal,TaskRouting.Route.LOCAL_TEXT,TaskRouting.choose(goal,false,false,false,false))
            assertEquals(goal,TaskRouting.Route.LOCAL_TEXT,TaskRouting.choose(goal,true,true,true,true))
            assertFalse(goal,RemotePlan.eligible(goal))
        }
    }
    @Test fun missingInconsistentOrUnrelatedInstructionsStayLocal(){
        for(goal in listOf("Not hesapla: vize 20, final 60","Not hesapla: vize 20, final 60, vize %40, final %50",
            "Not hesapla: vize 120, final 60, vize %40","Not hesapla: vize 20, vize %100, hedef 50",
            "Not hesapla: vize 20, vize 40, vize %40, hedef 50",
            "Not hesapla: vize 20, final 60, vize %40; WhatsApp aç")){
            assertTrue(goal,CourseGrade.isRequest(goal))
            assertNull(goal,LocalTextTools.transform(goal))
            assertFalse(goal,RemotePlan.eligible(goal))
        }
        assertFalse(CourseGrade.isRequest("UBYS'deki ders notlarımı göster"))
    }
}
