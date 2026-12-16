package com.universal.agent

import android.provider.Settings
import com.universal.agent.core.DisplayStatus
import com.universal.agent.core.LightPlan
import com.universal.agent.core.LightStep
import com.universal.agent.core.PhoneTask.Action
import org.junit.Assert.*
import org.junit.Test

class DisplayStatusTest {
    @Test fun automaticDoesNotReuseAStoredManualValue() {
        val manual = Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
        val auto = Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC
        assertEquals("Brightness setting: 43/255", DisplayStatus.summary(manual, 43, true))
        assertEquals("Adaptive brightness is off", DisplayStatus.summary(manual, 43, false))
        assertEquals("Adaptive brightness is on", DisplayStatus.summary(auto, 43, false))
        assertEquals("Adaptive brightness is on. This setting doesn't show the current brightness.",
            DisplayStatus.summary(auto, 43, true))
        assertNull(DisplayStatus.summary(manual, 300, true))
        assertNull(DisplayStatus.summary(-1, 43, true))
    }

    @Test fun readsScreenSettingsWithoutInterpretingRequestsToChangeThem() {
        val level = LightStep.Phone(Action.BRIGHTNESS_LEVEL_STATUS)
        val mode = LightStep.Phone(Action.AUTO_BRIGHTNESS_STATUS)
        assertEquals(listOf(level), LightPlan.parse("Parlaklık kaçta?"))
        assertEquals(listOf(mode), LightPlan.parse("Uyarlanabilir parlaklık etkin mi?"))
        assertEquals(listOf(level, mode), LightPlan.parse("1. Ekran parlakligi ne kadar?\n2. Otomatik parlaklik acik mi?"))
        assertNull(LightPlan.parse("Otomatik parlaklığı aç"))
        assertNull(LightPlan.parse("Parlaklık kaçta?; Otomatik parlaklığı kapat"))
    }
}