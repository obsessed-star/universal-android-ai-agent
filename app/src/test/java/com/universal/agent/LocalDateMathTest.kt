package com.universal.agent
import com.universal.agent.core.*
import com.universal.agent.ui.TaskRouting
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class LocalDateMathTest {
    @Test fun understandsCalendarQuestionsOffline() {
        for((goal,expected) in listOf(
            "1 Ocak 2027 hangi güne denk geliyor?" to "1 Ocak 2027 Cuma",
            "29.02.2028 haftanın hangi günü?" to "29 Şubat 2028 Salı",
            "2027-01-01 gunlerden ne?" to "1 Ocak 2027 Cuma",
            "15/12/2026 ile 01/01/2027 arasında kaç gün var?" to "17 gün",
            "2027-01-02 ve 2026-12-30 arasında kaç gün?" to "3 gün",
            "1 Mart 2028 ile 28 Şubat 2028 arasında kaç gün var" to "2 gün",
            "31 Aralık 2026'dan 2 gün sonra hangi tarih?" to "2 Ocak 2027 Cumartesi",
            "1 Mart 2028 tarihinden 1 gün önce tarih ne olur?" to "29 Şubat 2028 Salı",
            "2027-01-01'den 1 gun once ne zaman?" to "31 Aralık 2026 Perşembe",
            "2027-02-01 tarihinden 9 gün sonra ayın kaçı olur?" to "10 Şubat 2027 Çarşamba",
            "15.12.2026 ile 15.12.2026 arasında kaç gün eder?" to "0 gün"
        )){
            assertEquals(goal,expected,LocalTextTools.transform(goal))
            assertEquals(goal,TaskRouting.Route.LOCAL_TEXT,TaskRouting.choose(goal,false,false,false,false))
            assertEquals(goal,TaskRouting.Route.LOCAL_TEXT,TaskRouting.choose(goal,true,true,true,true))
            assertFalse(goal,RemotePlan.eligible(goal))
        }
    }
    @Test fun countsUntilOrSinceUsingTheDeviceDate() {
        val date=LocalDate.of(2026,12,15)
        assertEquals("17 gün kaldı",LocalDateMath.transform("1 Ocak 2027'ye kaç gün kaldı?",date))
        assertEquals("1 gün geçti",LocalDateMath.transform("14.12.2026 tarihine kaç gün kaldı?",date))
        assertEquals("Bugün",LocalDateMath.transform("15 Aralık 2026'ya kaç gün kaldı?",date))
    }
    @Test fun invalidDatesAndAdditionalCommandsStayLocal() {
        for(goal in listOf("29 Şubat 2027 hangi gün","31 Nisan 2027 hangi gün",
            "2027-01-01 hangi gün ve Wi-Fi aç","15.12/2026 hangi gün",
            "31 Aralık 2100 tarihinden 1 gün sonra hangi tarih")){
            assertTrue(goal,LocalTextTools.isRequest(goal))
            assertNull(goal,LocalTextTools.transform(goal))
            assertFalse(goal,RemotePlan.eligible(goal))
        }
        assertFalse(LocalTextTools.isRequest("Takvimde 1 Ocak 2027 tarihini aç"))
    }
}
