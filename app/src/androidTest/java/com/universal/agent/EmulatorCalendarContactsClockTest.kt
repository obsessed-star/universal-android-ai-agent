package com.universal.agent

import android.os.ParcelFileDescriptor
import android.os.SystemClock
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import com.universal.agent.core.*
import java.time.LocalDate
import java.time.ZonedDateTime
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EmulatorCalendarContactsClockTest {
    @Test fun selectedDayHasTheExactCalendarPreview() {
        val target=checkNotNull(CalendarDayTask.parse("Open the calendar for 2027-02-28")).target
        assertEquals(LocalDate.of(2027,2,28),target.date(LocalDate.of(2026,12,18)))
        assertTrue(CalendarDayTask.preview(target).contains("February 28, 2027"))
        assertFalse(CalendarDayTask.dayHeadingMatches("Monday, March 1, 2027 Open schedule view",LocalDate.of(2027,2,28)))
    }
    @Test fun clockPreviewMovesMidnightToNextDayAndNoonStaysToday() {
        val now=ZonedDateTime.parse("2027-01-31T11:30:00+03:00[Europe/Istanbul]")
        assertEquals(ZonedDateTime.parse("2027-01-31T12:15:00+03:00[Europe/Istanbul]"),
            checkNotNull(DailyAlarm.parse("Öğlen 12:15'e alarm kur")).next(now))
        assertEquals(ZonedDateTime.parse("2027-02-01T00:10:00+03:00[Europe/Istanbul]"),
            checkNotNull(DailyAlarm.parse("Gece 12:10'a alarm kur")).next(now))
    }
    @Test fun opensNativeContactEditorWithSyntheticFieldsWithoutSaving() {
        val i=InstrumentationRegistry.getInstrumentation()
        assertTrue(android.os.Build.MODEL.contains("sdk",true) || android.os.Build.FINGERPRINT.contains("generic"))
        val p=checkNotNull(ContactDraft.parse("Prepare a contact draft: Test Kişi | +1 (202) 555-0147"))
        assertEquals(ContactDraft.Draft("Test Kişi","+12025550147"),p)
        ActivityScenario.launch(MainActivity::class.java).use{ scenario ->
            scenario.onActivity { assertTrue("No compatible contact editor",ContactDraft.open(it,p)) }
            try {
                val deadline=SystemClock.elapsedRealtime()+7000
                var resumed:String?
                do {
                    resumed=ParcelFileDescriptor.AutoCloseInputStream(i.uiAutomation.executeShellCommand("dumpsys activity activities"))
                        .bufferedReader().useLines{ l -> l.firstOrNull{it.contains("topResumedActivity=")} }
                    if(resumed?.let{it.contains(" com.android.contacts/")||it.contains(" com.google.android.contacts/")}==true)break
                    SystemClock.sleep(180)
                } while(SystemClock.elapsedRealtime()<deadline)
                assertTrue("Contact editor was not resumed: "+resumed,
                    resumed?.let{it.contains(" com.android.contacts/")||it.contains(" com.google.android.contacts/")}==true)
            } finally {UiDevice.getInstance(i).pressHome()}
        }
    }
}
