package com.universal.agent

import com.universal.agent.core.AlarmDestination
import com.universal.agent.core.LightPlan
import com.universal.agent.core.LightStep
import com.universal.agent.core.PhoneTask
import org.junit.Assert.*
import org.junit.Test

class AlarmDestinationTest {
    @Test fun selectedAlarmTabAndListMustBothBeVisibleFromTheVerifiedApp() {
        val pkg = "com.android.deskclock"
        val list = setOf("$pkg:id/alarms_recycler_view")
        assertTrue(AlarmDestination.matches(pkg, listOf("Alarm"), list))
        assertTrue(AlarmDestination.matches(pkg, listOf("Alarmlar"), setOf("$pkg:id/alarms_empty_view")))
        assertFalse(AlarmDestination.matches(pkg, listOf("Stopwatch"), list))
        assertFalse(AlarmDestination.matches(pkg, listOf("Alarm"), setOf("$pkg:id/desk_clock_pager")))
        assertFalse(AlarmDestination.matches(pkg, listOf("Alarm", "Stopwatch"), list))
        assertFalse(AlarmDestination.matches("other.clock", listOf("Alarm"), list))
    }

    @Test fun nextAlarmQuestionsAreNotAlarmChangesOrNavigation() {
        fun actions(goal: String) = LightPlan.parse(goal)?.map { (it as? LightStep.Phone)?.action?.name }
        assertEquals(listOf("NEXT_ALARM_STATUS"), actions("Bir sonraki alarmım kaçta?"))
        assertEquals(listOf("NEXT_ALARM_STATUS"), actions("Kurulu alarm var mı?"))
        assertEquals(listOf("NEXT_ALARM_STATUS","CLOCK_TIME"), actions("1. Sonraki alarm ne zaman?\n2. Saat kaç?"))
        assertEquals(listOf("NEXT_ALARM_STATUS","ALARMS"), actions("Sonraki alarm kaçta, sonra alarm listesini aç"))
        assertNull(LightPlan.parse("Yarına alarm kur"))
        assertNull(LightPlan.parse("Sonraki alarmı ertele"))
        assertNull(LightPlan.parse("Sonraki alarm kaçta; alarmı kapat"))
    }

    @Test fun nextAlarmIncludesDateAndUsesLocalTimeAcrossMidnight() {
        val whenUtc = java.time.Instant.parse("2026-12-14T22:05:00Z").toEpochMilli()
        assertEquals("Next alarm: Tuesday, 15 December 2026 at 01:05",
            com.universal.agent.core.DeviceClock.nextAlarm(whenUtc, java.time.ZoneId.of("Europe/Istanbul")))
        assertEquals("Android reports no scheduled alarms.",
            com.universal.agent.core.DeviceClock.nextAlarm(null, java.time.ZoneId.of("UTC")))
    }

    @Test fun restoresTaskOutcomeWithoutCallingInterruptedWorkSuccessful() {
        fun restore(name: String, wasRunning: Boolean) =
            com.universal.agent.core.TaskCompletion.recover(name, "Önceki sonuç", wasRunning)
        assertNull(restore("", false))
        assertNull(restore("unrecognized", false))
        assertEquals("Partial result", restore("PARTIAL_SUCCESS", false)?.title)
        assertEquals("Önceki sonuç", restore("SUCCESS", false)?.summary)
        assertEquals("Stopped", restore("SUCCESS", true)?.title)
        assertTrue(restore("SUCCESS", true)?.summary.orEmpty().contains("did not resume it automatically"))
    }

    @Test fun naturalAlarmNavigationDoesNotAllowChangingAlarms() {
        val plan = listOf(LightStep.Phone(PhoneTask.Action.ALARMS))
        assertEquals(plan, LightPlan.parse("Alarm ekranına gider misin?"))
        assertEquals(plan, LightPlan.parse("Kurulu alarmlarımı açabilir misin?"))
        assertNull(LightPlan.parse("Alarmı kapat"))
        assertNull(LightPlan.parse("Alarm listesini aç sonra tümünü sil"))
    }
}