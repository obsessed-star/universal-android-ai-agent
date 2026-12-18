package com.universal.agent
import com.universal.agent.core.*
import com.universal.agent.ui.TaskRouting
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class LocalDateMathTest {
    @Test fun understandsCalendarQuestionsOffline() {
        for((goal,expected) in listOf(
            "1 Ocak 2027 hangi güne denk geliyor?" to "Friday, 1 January 2027",
            "29.02.2028 haftanın hangi günü?" to "Tuesday, 29 February 2028",
            "2027-01-01 gunlerden ne?" to "Friday, 1 January 2027",
            "15/12/2026 ile 01/01/2027 arasında kaç gün var?" to "17 days",
            "2027-01-02 ve 2026-12-30 arasında kaç gün?" to "3 days",
            "1 Mart 2028 ile 28 Şubat 2028 arasında kaç gün var" to "2 days",
            "31 Aralık 2026'dan 2 gün sonra hangi tarih?" to "Saturday, 2 January 2027",
            "1 Mart 2028 tarihinden 1 gün önce tarih ne olur?" to "Tuesday, 29 February 2028",
            "2027-01-01'den 1 gun once ne zaman?" to "Thursday, 31 December 2026",
            "2027-02-01 tarihinden 9 gün sonra ayın kaçı olur?" to "Wednesday, 10 February 2027",
            "15.12.2026 ile 15.12.2026 arasında kaç gün eder?" to "0 days"
        )){
            assertEquals(goal,expected,LocalTextTools.transform(goal))
            assertEquals(goal,TaskRouting.Route.LOCAL_TEXT,TaskRouting.choose(goal,false,false,false,false))
            assertEquals(goal,TaskRouting.Route.LOCAL_TEXT,TaskRouting.choose(goal,true,true,true,true))
            assertFalse(goal,RemotePlan.eligible(goal))
        }
    }
    @Test fun countsUntilOrSinceUsingTheDeviceDate() {
        val date=LocalDate.of(2026,12,15)
        assertEquals("17 days remaining",LocalDateMath.transform("1 Ocak 2027'ye kaç gün kaldı?",date))
        assertEquals("1 day ago",LocalDateMath.transform("14.12.2026 tarihine kaç gün kaldı?",date))
        assertEquals("Today",LocalDateMath.transform("15 Aralık 2026'ya kaç gün kaldı?",date))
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
