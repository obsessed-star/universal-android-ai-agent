package com.universal.agent

import com.universal.agent.core.LocalReminder
import com.universal.agent.core.RemotePlan
import com.universal.agent.ui.TaskRouting
import org.junit.Assert.*
import org.junit.Test

class OfflineReminderWordingTest {
    @Test fun naturalMixedDurationAndLiteralLabelStayLocal() {
        val command = "1 saat 30 dakika sonra hatırlat: Fırını  kontrol et!"
        assertEquals(LocalReminder.Request("Fırını  kontrol et!", 5400), LocalReminder.parse(command))
        assertEquals(TaskRouting.Route.LOCAL_REMINDER, TaskRouting.choose(command, true, true, true, true))
        assertFalse(RemotePlan.eligible(command))
        assertEquals(LocalReminder.Request("Kapıyı  kontrol et.", 300),
            LocalReminder.parse("5 dakika sonra hatırlat: Kapıyı  kontrol et."))
    }

    @Test fun doesNotAllowInvalidMixedDurationOrRequestsLongerThanOneDay() {
        assertNull(LocalReminder.parse("1 saat 60 dakika sonra hatırlat: Deneme"))
        assertNull(LocalReminder.parse("24 saat 1 dakika sonra hatırlat: Deneme"))
        assertNull(LocalReminder.parse("0 saat 0 dakika sonra hatırlat: Deneme"))
    }
}
