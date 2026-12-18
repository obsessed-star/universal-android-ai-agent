package com.universal.agent
import com.universal.agent.core.*
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class CalendarDayTaskTest {
    @Test fun explicitAndRelativeDates() {
        val today=LocalDate.of(2026,12,15)
        for((p,date) in listOf(
            "Takvimde 13 Ocak 2027 gününü aç." to "2027-01-13",
            "Beni 18.12.2026 tarihine takvimde götür." to "2026-12-18",
            "Takvimde yarını göster." to "2026-12-16",
            "Takvimde 3 gün sonrasını aç." to "2026-12-18",
            "Takvimde dünü açar mısın?" to "2026-12-14",
            "Takvimde bugünü göster." to "2026-12-15",
            "Takvimde 29 Şubat 2028 gününü göster." to "2028-02-29",
            "Takvimde 2027-02-06 tarihine git." to "2027-02-06"
        )){
            val t=(LightPlan.parse(p)?.singleOrNull() as? LightStep.Utility)?.task as? EverydayTask.CalendarDay
            assertEquals(p,LocalDate.parse(date),t?.target?.date(today))
        }
        assertEquals(LocalDate.of(2027,1,2), CalendarDayTask.DateTarget.Offset(2).date(LocalDate.of(2026,12,31)))
    }

    @Test fun neverAddsEventsAndRejectsImpossibleDates() {
        for(p in listOf("Takvimde 29 Şubat 2027 gününü aç","Takvimde 32 Aralık 2026 gününü göster",
            "Takvimde yarını açma","Takvimde yarını göster ve randevu ekle","Takvimde 1.1.9999 tarihine git",
            "Takvimde 99 gün sonrasını aç","Yarınki randevularımı gönder")){
            assertFalse(p,(LightPlan.parse(p)?.singleOrNull() as? LightStep.Utility)?.task is EverydayTask.CalendarDay)
        }
    }

    @Test fun provesDayFromHeaderAndNotFromMonthOrSimilarEvent() {
        val date=LocalDate.of(2027,1,13)
        assertTrue(CalendarDayTask.dayHeadingMatches("Çarşamba 13 Ocak 2027, Program Görünümünü Aç",date))
        assertFalse(CalendarDayTask.dayHeadingMatches("Çarşamba 13 Ocak 2027, Program Görünümünü Aç",date.plusDays(1)))
        assertFalse(CalendarDayTask.dayHeadingMatches("Oca 2027",date))
        assertTrue(CalendarDayTask.dayHeadingMatches("Cumartesi 06 Şubat 2027, Program Görünümünü Aç",LocalDate.of(2027,2,6)))
        assertFalse(CalendarDayTask.dayHeadingMatches("13 Ocak 2027 toplantısı",date))
    }
}
