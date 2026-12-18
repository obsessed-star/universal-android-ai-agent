package com.universal.agent

import com.universal.agent.core.*
import com.universal.agent.ui.TaskRouting
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class CalendarContactsClockWordingTest {
    @Test fun calendarDayUsesExactDateAndRejectsImpossibleOrCombinedRequests() {
        val t=checkNotNull(CalendarDayTask.parse("Open the calendar for 2027-02-28"))
        assertEquals(LocalDate.of(2027,2,28),t.target.date(LocalDate.of(2026,12,18)))
        assertNull(CalendarDayTask.parse("Open the calendar for 2027-02-29"))
        assertNull(CalendarDayTask.parse("Open the calendar for 2027-02-28 and delete events"))
    }
    @Test fun englishContactPreviewPreservesTheNameAndDoesNotMatchSending() {
        val p="Prepare a contact draft: Test Kişi | +1 (202) 555-0147"
        assertEquals(TaskRouting.Route.CONTACT_DRAFT,TaskRouting.choose(p,false,false))
        assertEquals(ContactDraft.Draft("Test Kişi","+12025550147"),ContactDraft.parse(p))
        assertNull(ContactDraft.parse("Prepare a contact draft and call: Test Kişi | +1 (202) 555-0147"))
    }
    @Test fun noonAndMidnightAreDistinctAndBareTwelveIsStillAmbiguous() {
        assertEquals("12:15",DailyAlarm.parse("Öğlen 12:15'e alarm kur")?.time())
        assertEquals("00:10",DailyAlarm.parse("Gece 12:10'a alarm kur")?.time())
        assertNull(DailyAlarm.parse("12 alarm kur"))
        assertNull(DailyAlarm.parse("Öğlen 7'ye alarm kur"))
    }
}
