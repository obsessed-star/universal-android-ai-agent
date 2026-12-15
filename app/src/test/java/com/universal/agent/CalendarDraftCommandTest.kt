package com.universal.agent

import com.universal.agent.core.CalendarDraftCommand
import com.universal.agent.core.RemotePlan
import com.universal.agent.ui.TaskRouting
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class CalendarDraftCommandTest {
    private val today=LocalDate.of(2026,12,15)
    private val zone=ZoneId.of("Europe/Istanbul")
    @Test fun validatesDatesAndBuildsOnlyADraft(){
        val examples=listOf(
            Triple("Takvim taslağı: yarın 14:30 45 dakika | Proje görüşmesi","2026-12-16T14:30+03:00[Europe/Istanbul]","2026-12-16T15:15+03:00[Europe/Istanbul]"),
            Triple("Etkinlik taslağı: bugün 9.05 | Kütüphane","2026-12-15T09:05+03:00[Europe/Istanbul]","2026-12-15T09:35+03:00[Europe/Istanbul]"),
            Triple("Takvim etkinliği taslağı hazırla: 2026-12-31 23:50 20 dak | Yeni yıl","2026-12-31T23:50+03:00[Europe/Istanbul]","2027-01-01T00:10+03:00[Europe/Istanbul]"),
            Triple("Takvim taslagi olustur: 29/02/2028 saat 10:00 | Prova","2028-02-29T10:00+03:00[Europe/Istanbul]","2028-02-29T10:30+03:00[Europe/Istanbul]"),
            Triple("Takvim taslağı: öbür gün 08:00 60 dakika | Dersi izle","2026-12-17T08:00+03:00[Europe/Istanbul]","2026-12-17T09:00+03:00[Europe/Istanbul]")
        )
        for((goal,start,end) in examples){
            val d=checkNotNull(CalendarDraftCommand.parse(goal,zone,today))
            assertEquals(goal,start,d.start.toString())
            assertEquals(goal,end,d.end.toString())
            assertEquals(goal,goal.substringAfter('|').trim(),d.title)
            assertEquals(goal,TaskRouting.Route.CALENDAR_DRAFT,TaskRouting.choose(goal,false,false,false,false))
            assertEquals(goal,TaskRouting.Route.CALENDAR_DRAFT,TaskRouting.choose(goal,true,true,true,true))
            assertFalse(goal,RemotePlan.eligible(goal))
        }
    }

    @Test fun refusesInvalidAndAmbiguousDatesWithoutCallingCloud(){
        for(goal in listOf("Takvim taslağı: 29/02/2027 14:30 | Toplantı",
            "Takvim taslağı: yarın 25:00 | Toplantı","Takvim taslağı: yarın 09:00 0 dakika | Toplantı",
            "Takvim taslağı: yarın 09:00 | ","Takvim taslağı: yarın 09:00 | Toplantı | davetli",
            "Takvim taslağı oluştur ve gönder: yarın 09:00 | Toplantı")){
            assertTrue(goal,CalendarDraftCommand.isRequest(goal))
            assertNull(goal,CalendarDraftCommand.parse(goal,zone,today))
            assertFalse(goal,RemotePlan.eligible(goal))
        }
        val london=ZoneId.of("Europe/London")
        assertNull(CalendarDraftCommand.parse("Takvim taslağı: 2026-03-29 01:30 | Belirsiz",london,today))
        assertNull(CalendarDraftCommand.parse("Takvim taslağı: 2026-10-25 01:30 | Belirsiz",london,today))
        assertFalse(CalendarDraftCommand.isRequest("Takvimi aç"))
    }
}
