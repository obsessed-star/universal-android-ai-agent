package com.universal.agent

import android.app.NotificationManager
import com.universal.agent.core.LightPlan
import com.universal.agent.core.LightStep
import com.universal.agent.core.PhoneTask
import org.junit.Assert.*
import org.junit.Test

class PhoneModeStatusTest {
    @Test fun readsOnlyExplicitModeQuestionsAndNeverChangesThem() {
        val dnd = listOf(LightStep.Phone(PhoneTask.Action.DND_STATUS))
        val saver = listOf(LightStep.Phone(PhoneTask.Action.POWER_SAVER_STATUS))
        assertEquals(dnd, LightPlan.parse("Rahatsız etmeyin açık mı?"))
        assertEquals(dnd, LightPlan.parse("Rahatsiz etme modu etkin mi?"))
        assertEquals(saver, LightPlan.parse("Düşük güç modu etkin mi?"))
        assertEquals(saver, LightPlan.parse("Guc tasarrufu acik mi?"))
        assertEquals(dnd + saver, LightPlan.parse("Rahatsız etmeyin açık mı?\nPil tasarrufu açık mı?"))
        assertNull(LightPlan.parse("Rahatsız etmeyin modunu aç"))
        assertNull(LightPlan.parse("Pil tasarrufunu kapat"))
        assertNull(LightPlan.parse("Telefonu sessize al"))
        assertNull(LightPlan.parse("Pil tasarrufu açık mı; rahatsız etmeyin modunu kapat"))
    }

    @Test fun reportsFiltersSeparatelyAndDoesNotTreatUnknownAsOff() {
        assertEquals("Rahatsız etmeyin kapalı", PhoneTask.dndStatus(NotificationManager.INTERRUPTION_FILTER_ALL))
        assertEquals("Rahatsız etmeyin açık (öncelikli bildirimler)", PhoneTask.dndStatus(NotificationManager.INTERRUPTION_FILTER_PRIORITY))
        assertEquals("Rahatsız etmeyin açık (yalnızca alarmlar)", PhoneTask.dndStatus(NotificationManager.INTERRUPTION_FILTER_ALARMS))
        assertEquals("Rahatsız etmeyin açık (kesinti yok)", PhoneTask.dndStatus(NotificationManager.INTERRUPTION_FILTER_NONE))
        assertNull(PhoneTask.dndStatus(NotificationManager.INTERRUPTION_FILTER_UNKNOWN))
    }
}