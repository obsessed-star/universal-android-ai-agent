package com.universal.agent
import com.universal.agent.core.CalendarInvite
import org.junit.Assert.*
import org.junit.Test
import java.time.ZoneId

class CalendarInviteOrderingTest {
    private val zone=ZoneId.of("Europe/Istanbul")
    private fun parse(start:String,end:String)=CalendarInvite.parse(
        listOf("BEGIN:VCALENDAR","BEGIN:VEVENT",start,end,"SUMMARY:Örnek","END:VEVENT","END:VCALENDAR").joinToString("\r\n"),zone)
    @Test fun rejectsReverseOrEqualEndAndMixedAllDayType() {
        assertEquals(CalendarInvite.Result.Invalid,parse("DTSTART:20270227T110000Z","DTEND:20270227T100000Z"))
        assertEquals(CalendarInvite.Result.Invalid,parse("DTSTART:20270227T110000Z","DTEND:20270227T110000Z"))
        assertEquals(CalendarInvite.Result.Invalid,parse("DTSTART:20270227","DTEND:20270228T110000Z"))
    }
    @Test fun comparesActualInstantNotWallClockAcrossZones() {
        assertTrue(parse("DTSTART:20270227T110000Z","DTEND;TZID=Europe/Istanbul:20270227T143000") is CalendarInvite.Result.Ready)
        assertEquals(CalendarInvite.Result.Invalid,parse("DTSTART:20270227T110000Z","DTEND;TZID=Europe/Istanbul:20270227T133000"))
    }
    @Test fun unknownZoneDoesNotInventChronologicalConfirmation() {
        val r=parse("DTSTART:20270227T110000Z","DTEND;TZID=Unknown/Place:20270227T160000") as CalendarInvite.Result.Ready
        assertTrue(r.preview.notes.any{it.contains("could not verify",true)})
    }
}
