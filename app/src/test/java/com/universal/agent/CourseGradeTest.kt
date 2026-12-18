package com.universal.agent
import com.universal.agent.core.*
import com.universal.agent.ui.TaskRouting
import org.junit.Assert.*
import org.junit.Test

class CourseGradeTest {
    @Test fun takesWeightsExplicitlyAndRoundsRequiredScoreUp(){
        for((goal,result) in listOf(
            "Not hesapla: vize 20, vize %40, hedef 50" to "Minimum final exam score: 70 (midterm 40%, final 60%).",
            "Vizem 20, finalim 60, vize %40, ortalamam kaç olur?" to "Weighted grade: 44 (midterm 40%, final 60%).",
            "Vize 40; vize ağırlığı %35; geçme notu 70; finalden kaç almalıyım?" to "Minimum final exam score: 86.16. For whole-number grades, use 87 (midterm 35%, final 65%).",
            "Finalden kaç almam lazım? vize 91, final %30, hedef 50" to "A final exam score of zero is enough to reach this target (midterm 70%, final 30%).",
            "Final hedefini hesapla: vize 0, vize %70, hedef 50" to "Even with 100 on the final, the highest possible grade is 30 (midterm 70%, final 30%).",
            "Ders ortalamasını hesapla: vize 23,5, final 80, final %60" to "Weighted grade: 57.4 (midterm 40%, final 60%).",
            "Vize 55; final 65; vize %45; final %55; ders notum kaç?" to "Weighted grade: 60.5 (midterm 45%, final 55%).",
            "Not hesapla: ara sınav 81,25; final 95,5; vize %25" to "Weighted grade: 91.9375 (midterm 25%, final 75%)."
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
