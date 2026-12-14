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

    @Test fun naturalAlarmNavigationDoesNotAllowChangingAlarms() {
        val plan = listOf(LightStep.Phone(PhoneTask.Action.ALARMS))
        assertEquals(plan, LightPlan.parse("Alarm ekranına gider misin?"))
        assertEquals(plan, LightPlan.parse("Kurulu alarmlarımı açabilir misin?"))
        assertNull(LightPlan.parse("Alarmı kapat"))
        assertNull(LightPlan.parse("Alarm listesini aç sonra tümünü sil"))
    }
}