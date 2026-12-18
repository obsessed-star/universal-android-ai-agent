package com.universal.agent
import com.universal.agent.core.*
import com.universal.agent.ui.TaskRouting
import org.junit.Assert.*
import org.junit.Test

class ShiftHoursTest {
    @Test fun spokenBreakDurationsAreCalculatedWithoutAcceptingExtraCommands() {
        assertEquals("Net time: 5 hr\nTotal: 5 hr 30 min • Break: 30 min • Ends the next day",
            ShiftHours.calculate("Vardiya: 22:00-03:30, yarım saat mola"))
        assertEquals("Net time: 3 hr 15 min\nTotal: 3 hr 30 min • Break: 15 min",
            ShiftHours.calculate("Vardiya: 08:00-11:30, çeyrek saat mola"))
        assertEquals("Net time: 6 hr 30 min\nTotal: 8 hr • Break: 1 hr 30 min",
            ShiftHours.calculate("Mesai: 09:00-17:00, bir buçuk saat mola"))
        assertNull(ShiftHours.calculate("Vardiya: 09:00-09:20, yarım saat mola"))
        assertNull(ShiftHours.calculate("Vardiya: 22:00-03:30, yarım saat mola ve Wi-Fi aç"))
    }

    @Test fun countsBreaksMidnightAndSplitShiftsOffline(){
        for((goal,result) in listOf(
            "Vardiya: 18:00-02:00, 30 dakika mola" to "Net time: 7 hr 30 min\nTotal: 8 hr • Break: 30 min • Ends the next day",
            "Çalışma süresini hesapla: 09.00 ile 17.00 arası, 1 saat mola" to "Net time: 7 hr\nTotal: 8 hr • Break: 1 hr",
            "Mesai hesabı: 09:10-12:25, 15 dk mola" to "Net time: 3 hr\nTotal: 3 hr 15 min • Break: 15 min",
            "Vardiya süresini hesapla: 09:00-12:00, 15 dk mola; 18:00-01:00, 30 dk mola" to "Total net time: 9 hr 15 min\nTotal: 10 hr • Break: 45 min\nShift 1: 2 hr 45 min\nShift 2: 6 hr 30 min (continues overnight)",
            "Vardiya: 8:00-09:00 1 saat mola" to "Net time: 0 min\nTotal: 1 hr • Break: 1 hr",
            "Mesai: 20:00-ertesi gün 01:15 1 saat 15 dakika mola" to "Net time: 4 hr\nTotal: 5 hr 15 min • Break: 1 hr 15 min • Ends the next day",
            "Vardiya: 12:00-12:30\n13:00-14:20" to "Total net time: 1 hr 50 min\nTotal: 1 hr 50 min • Break: 0 min\nShift 1: 30 min\nShift 2: 1 hr 20 min",
            "Mesai: 23:55-00:05" to "Net time: 10 min\nTotal: 10 min • Break: 0 min • Ends the next day"
        )){
            assertEquals(goal,result,LocalTextTools.transform(goal))
            assertEquals(goal,TaskRouting.Route.LOCAL_TEXT,TaskRouting.choose(goal,false,false,false,false))
            assertEquals(goal,TaskRouting.Route.LOCAL_TEXT,TaskRouting.choose(goal,true,true,true,true))
            assertFalse(goal,RemotePlan.eligible(goal))
        }
    }
    @Test fun refusesImpossibleTimesOrPartialExecution(){
        for(goal in listOf("Vardiya: 08:00-08:00","Mesai: 08:00-09:00, 90 dakika mola",
            "Vardiya: 25:00-02:00", "Vardiya: 08:00-ertesi gün 09:00",
            "Vardiya: 09:00-12:00; Wi-Fi aç","Çalışma süresini hesapla: 09:00-12:00, 1 saat 90 dakika mola")){
            assertTrue(goal,ShiftHours.isRequest(goal))
            assertNull(goal,LocalTextTools.transform(goal))
            assertFalse(goal,RemotePlan.eligible(goal))
        }
        assertFalse(ShiftHours.isRequest("Saat 08:00'e alarm kur"))
    }
}
