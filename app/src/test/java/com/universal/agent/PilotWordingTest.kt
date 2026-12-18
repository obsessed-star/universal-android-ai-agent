package com.universal.agent

import com.universal.agent.core.LightPlan
import com.universal.agent.core.LightStep
import com.universal.agent.core.PhoneTask
import com.universal.agent.core.GroqAppHint
import com.universal.agent.core.GroqDecision
import com.universal.agent.core.GroqIntent
import com.universal.agent.ui.TaskRouting
import org.junit.Assert.*
import org.junit.Test

class PilotWordingTest {
    @Test fun sidewaysRotationQuestionChecksAutoRotateWithoutChangingIt() {
        for (command in listOf(
            "Telefonu yan çevirince ekran da dönüyor mu?",
            "Telefonu yana döndürünce ekran da dönüyor mu?",
            "Telefonu yatay cevirince ekran da donuyor mu?"
        )) {
            assertEquals(command, listOf(LightStep.Phone(PhoneTask.Action.AUTO_ROTATE_STATUS)), LightPlan.parse(command))
            assertEquals(command, TaskRouting.Route.DEVICE, TaskRouting.choose(command, false, false))
        }
        assertNull(LightPlan.parse("Telefonu yan çevirince ekran da dönüyor mu ve ayarı değiştir"))
    }

    @Test fun notificationDurationDoesNotOpenTheNotificationShade() {
        val command = "Show me where Android sets how long notifications stay on screen."
        assertEquals(GroqDecision.ScopeHint(GroqAppHint.SETTINGS),
            GroqIntent.NOTIFICATION_PANEL.resolve(null, true, command))
        val shade = "Open the notification shade"
        assertEquals(GroqDecision.Device(checkNotNull(LightPlan.parse(shade))),
            GroqIntent.NOTIFICATION_PANEL.resolve(null, true, shade))
        assertTrue(GroqIntent.NOTIFICATION_PANEL.resolve(null, true,
            "Do not open the notification shade") is GroqDecision.Stop)
    }

    @Test fun displayTimeoutQuestionRemainsReadOnlyAndWorksOffline() {
        for (command in listOf(
            "Ekran ne kadar süre sonra kapanıyor?",
            "Telefonumun ekranı ne kadar süre sonra kapanıyor?",
            "Ekran ne kadar sure sonra kapaniyor?"
        )) {
            assertEquals(command, listOf(LightStep.Phone(PhoneTask.Action.SCREEN_TIMEOUT_STATUS)), LightPlan.parse(command))
            assertEquals(command, TaskRouting.Route.DEVICE, TaskRouting.choose(command, false, false))
        }
        assertNull(LightPlan.parse("Ekran ne kadar süre sonra kapanıyor ve ayarı değiştir"))
    }
}
