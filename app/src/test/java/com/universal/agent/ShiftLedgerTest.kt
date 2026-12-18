package com.universal.agent
import com.universal.agent.core.ShiftLedger
import com.universal.agent.ui.TaskRouting
import java.time.LocalDate
import java.time.YearMonth
import org.junit.Assert.*
import org.junit.Test

class ShiftLedgerTest{
    @Test fun variantsHandleMidnightAndKeepExistingCalculatorSeparate(){
        val today=LocalDate.parse("2026-12-15")
        val expected=ShiftLedger.Entry(today,1080,480,30)
        listOf(
            "Vardiya kaydı: 2026-12-15 18:00-02:00, 30 dakika mola",
            "Lütfen vardiyamı kaydet: 2026-12-15 18.00 ile ertesi gün 02.00, 30 dk mola",
            "Vardiya kaydet: 2026-12-15 18:00-02:00 30 dk mola"
        ).forEach{q->
            assertEquals(q,ShiftLedger.Command.Add(expected),ShiftLedger.parse(q,today))
            assertEquals(TaskRouting.Route.SHIFT_LEDGER,TaskRouting.choose(q,true,true,true,true))
        }
        assertEquals(450,expected.net)
        listOf("Bu ay toplam mesaimi göster","Vardiya kayıtlarım","Vardiya kayıt defteri: 2026-12").forEach{
            assertEquals(ShiftLedger.Command.Month(YearMonth.of(2026,12)),ShiftLedger.parse(it,today))
        }
        assertFalse(ShiftLedger.isRequest("Vardiya hesapla: 18:00-02:00"))
    }
    @Test fun rejectsBadDatesImpossibleRestsAndOverlapsAcrossMidnight(){
        assertNull(ShiftLedger.parse("Vardiya kaydı: 2026-02-30 18:00-02:00"))
        assertNull(ShiftLedger.parse("Vardiya kaydı: 2026-12-15 10:00-11:00 90 dakika mola"))
        assertNull(ShiftLedger.parse("Vardiya kaydı: 2026-12-15 10:00-11:00; wifi aç"))
        val day=LocalDate.parse("2026-12-31")
        val overnight=ShiftLedger.Entry(day,1320,240,0)
        assertTrue(overnight.overlaps(ShiftLedger.Entry(day.plusDays(1),60,120,0)))
        assertFalse(overnight.overlaps(ShiftLedger.Entry(day.plusDays(1),120,120,0)))
    }
}