package com.universal.agent
import com.universal.agent.core.CalendarInvite
import com.universal.agent.ui.TaskRouting
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test
class CalendarInviteTest{
    private val ist=ZoneId.of("Europe/Istanbul")
    private fun file(fields:String)="BEGIN:VCALENDAR\r\nVERSION:2.0\r\n"+fields+"\r\nEND:VCALENDAR"
    @Test fun routesDistinctInviteCommandsAndDoesNotTreatThemAsImport(){
        for(s in listOf("Takvim davetini oku","Toplantı davetini özetle","Bu etkinlik daveti ne zaman ve nerede?",
            ".ics dosyasını aç","Davet dosyasını göster","Bu daveti incele","Takvim davetni oku","Etkinlik davetini aç")){
            assertTrue(s,CalendarInvite.matches(s))
            assertEquals(s,TaskRouting.Route.CALENDAR_INVITE,TaskRouting.choose(s,true,true,true,true))
        }
        assertFalse(CalendarInvite.matches("Takvim davetini kabul et"))
        assertFalse(CalendarInvite.matches("Takvim davetini oku ve herkese gönder"))
    }
    @Test fun handlesFoldedTurkishLinesAndConvertsOnlyKnownTimeZones(){
        val r=CalendarInvite.parse(file("BEGIN:VEVENT\r\nSUMMARY:Kütüphane \r\n toplantısı\r\nLOCATION:Salon 2\\, Samsun\r\nDTSTART:20261222T170000Z\r\nDTEND:20261222T172000Z\r\nEND:VEVENT"),ist)
        val event=(r as CalendarInvite.Result.Ready).preview
        assertEquals("Kütüphane toplantısı",event.title)
        assertEquals("Salon 2, Samsun",event.place)
        assertTrue(event.start.contains("17:00:00 (UTC)"))
        assertTrue(event.start.contains("20:00:00 (Europe/Istanbul)"))
        assertTrue(event.end!!.contains("20:20:00 (Europe/Istanbul)"))
    }
    @Test fun keepsFloatingAndAllDayDistinctAndRejectsBadOrMultipleEvents(){
        fun parse(body:String)=CalendarInvite.parse(file("BEGIN:VEVENT\r\n"+body+"\r\nEND:VEVENT"),ist)
        val floating=(parse("DTSTART:20261222T170000") as CalendarInvite.Result.Ready).preview
        assertTrue(floating.start.contains("no time zone specified"))
        val dates=(parse("DTSTART;VALUE=DATE:20261222\r\nDTEND;VALUE=DATE:20261223") as CalendarInvite.Result.Ready).preview
        assertTrue(dates.start.contains("all day"))
        assertTrue(dates.notes.any{it.contains("exclude the end date")})
        assertEquals(CalendarInvite.Result.Invalid,parse("DTSTART:20260230T170000"))
        assertEquals(CalendarInvite.Result.Multiple,CalendarInvite.parse(file(
            "BEGIN:VEVENT\r\nDTSTART:20261222T170000\r\nEND:VEVENT\r\nBEGIN:VEVENT\r\nDTSTART:20261223T170000\r\nEND:VEVENT"),ist))
    }
}