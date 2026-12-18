package com.universal.agent.core

import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class CalendarInviteIntegrityTest {
    private val zone=ZoneId.of("UTC")
    private fun doc(vararg fields:String)=(listOf("BEGIN:VCALENDAR","VERSION:2.0","BEGIN:VEVENT","SUMMARY:Test event")+
        fields+listOf("END:VEVENT","END:VCALENDAR")).joinToString("\n")

    @Test fun rejectsConflictingAndMismatchedDateFields() {
        assertEquals(CalendarInvite.Result.Invalid,CalendarInvite.parse(
            doc("DTSTART:20260329T100000Z","DTEND:20260329T110000Z","DURATION:PT1H"),zone))
        assertEquals(CalendarInvite.Result.Invalid,CalendarInvite.parse(
            doc("DTSTART;VALUE=DATE:20260329T100000Z"),zone))
        assertEquals(CalendarInvite.Result.Invalid,CalendarInvite.parse(
            doc("DTSTART;VALUE=DATE;VALUE=DATE-TIME:20260329T100000Z"),zone))
        val valid=CalendarInvite.parse(doc("DTSTART;VALUE=DATE:20260329","DTEND;VALUE=DATE:20260330"),zone)
        assertTrue(valid is CalendarInvite.Result.Ready)
    }
    @Test fun rejectsNonexistentClockTimeAndFlagsOverlap() {
        assertEquals(CalendarInvite.Result.Invalid,CalendarInvite.parse(
            doc("DTSTART;TZID=Europe/Berlin:20260329T023000"),zone))
        val ambiguous=CalendarInvite.parse(doc("DTSTART;TZID=Europe/Berlin:20261025T023000"),zone)
        val p=(ambiguous as CalendarInvite.Result.Ready).preview
        assertTrue(p.notes.any{it.contains("more than once")})
        assertFalse(p.start.contains("Local time"))
        val unfamiliar=CalendarInvite.parse(doc("DTSTART;TZID=Custom/Unmapped:20261025T023000"),zone)
        assertTrue((unfamiliar as CalendarInvite.Result.Ready).preview.notes.any{it.contains("could not verify the time zone")})
    }
    @Test fun rejectsMultipleOrNestedCalendarContainers() {
        val single=doc("DTSTART:20260329T100000Z")
        val empty="BEGIN:VCALENDAR\nVERSION:2.0\nEND:VCALENDAR"
        assertEquals(CalendarInvite.Result.Invalid,CalendarInvite.parse(empty+"\n"+single,zone))
        assertEquals(CalendarInvite.Result.Invalid,CalendarInvite.parse(
            "BEGIN:VCALENDAR\n"+single+"\nEND:VCALENDAR",zone))
    }
}
