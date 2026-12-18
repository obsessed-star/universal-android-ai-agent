package com.universal.agent

import com.universal.agent.core.LightPlan
import com.universal.agent.core.LightStep
import com.universal.agent.core.PhoneTask
import org.junit.Assert.*
import org.junit.Test

class AppSwitchWordingTest {
    @Test fun naturalAppSwitchesRemainInTheRequestedOrder() {
        assertEquals(listOf(
            LightStep.Phone(PhoneTask.Action.PHOTOS),
            LightStep.Phone(PhoneTask.Action.CAMERA),
            LightStep.Phone(PhoneTask.Action.HOME)
        ), LightPlan.parse("Galeriye geç, ardından kameraya gir, sonra ana ekrana dön"))
        assertEquals(listOf(LightStep.Phone(PhoneTask.Action.CAMERA)), LightPlan.parse("kameraya gec"))
        assertEquals(listOf(LightStep.Phone(PhoneTask.Action.CAMERA), LightStep.Phone(PhoneTask.Action.PHOTOS)),
            LightPlan.parse("Kameraya gec, sonra galeriyi ac"))
    }

    @Test fun alarmNavigationAcceptsNaturalAppReferenceWithoutChangingTheAlarm() {
        assertEquals(listOf(LightStep.Phone(PhoneTask.Action.ALARMS), LightStep.Phone(PhoneTask.Action.HOME)),
            LightPlan.parse("Saat uygulamasındaki alarmları göster, sonra beni ana ekrana götür"))
        assertNull(LightPlan.parse("Saat uygulamasındaki alarmları göster ve kapat"))
    }

    @Test fun noCaptureOrFileActionCanBeAttachedToNavigation() {
        assertNull(LightPlan.parse("Kameraya geç ve bir fotoğraf çek"))
        assertNull(LightPlan.parse("Galeriye geç ve ilk fotoğrafı gönder"))
        assertNull(LightPlan.parse("Galeriye geçme"))
    }
}
