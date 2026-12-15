package com.universal.agent
import com.universal.agent.core.*
import com.universal.agent.ui.TaskRouting
import org.junit.Assert.*
import org.junit.Test

class ShiftHoursTest {
    @Test fun countsBreaksMidnightAndSplitShiftsOffline(){
        for((goal,result) in listOf(
            "Vardiya: 18:00-02:00, 30 dakika mola" to "Net süre: 7 saat 30 dakika\nToplam: 8 saat • Mola: 30 dakika • Bitiş ertesi gün",
            "Çalışma süresini hesapla: 09.00 ile 17.00 arası, 1 saat mola" to "Net süre: 7 saat\nToplam: 8 saat • Mola: 1 saat",
            "Mesai hesabı: 09:10-12:25, 15 dk mola" to "Net süre: 3 saat\nToplam: 3 saat 15 dakika • Mola: 15 dakika",
            "Vardiya süresini hesapla: 09:00-12:00, 15 dk mola; 18:00-01:00, 30 dk mola" to "Toplam net süre: 9 saat 15 dakika\nToplam: 10 saat • Mola: 45 dakika\n1. vardiya: 2 saat 45 dakika\n2. vardiya: 6 saat 30 dakika (ertesi güne sarkıyor)",
            "Vardiya: 8:00-09:00 1 saat mola" to "Net süre: 0 dakika\nToplam: 1 saat • Mola: 1 saat",
            "Mesai: 20:00-ertesi gün 01:15 1 saat 15 dakika mola" to "Net süre: 4 saat\nToplam: 5 saat 15 dakika • Mola: 1 saat 15 dakika • Bitiş ertesi gün",
            "Vardiya: 12:00-12:30\n13:00-14:20" to "Toplam net süre: 1 saat 50 dakika\nToplam: 1 saat 50 dakika • Mola: 0 dakika\n1. vardiya: 30 dakika\n2. vardiya: 1 saat 20 dakika",
            "Mesai: 23:55-00:05" to "Net süre: 10 dakika\nToplam: 10 dakika • Mola: 0 dakika • Bitiş ertesi gün"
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
