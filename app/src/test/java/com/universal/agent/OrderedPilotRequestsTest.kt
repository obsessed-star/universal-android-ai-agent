package com.universal.agent

import com.universal.agent.core.LightPlan
import com.universal.agent.core.LightStep
import com.universal.agent.core.PhoneTask
import com.universal.agent.ui.TaskRouting
import org.junit.Assert.*
import org.junit.Test

class OrderedPilotRequestsTest {
    @Test fun naturalOrderCueCanStartAReadThenOpenSequence() {
        val expected = listOf(LightStep.Phone(PhoneTask.Action.BATTERY_LEVEL), LightStep.Settings("apps"))
        for (request in listOf(
            "Önce telefonun pil yüzdesi kaç? Ardından uygulama listesini aç",
            "İlk olarak telefonun pil yüzdesi kaç, sonra uygulama listesini aç",
            "Once telefonun pil yuzdesi kac? Sonra uygulama listesini ac"
        )) {
            assertEquals(request, expected, LightPlan.parse(request))
            assertEquals(request, TaskRouting.Route.DEVICE, TaskRouting.choose(request, false, false))
        }
    }

    @Test fun anOrderCueDoesNotPermitExecutingOnlyTheSafePrefix() {
        val mixed = "Önce telefonun pil yüzdesi kaç? Ardından fotoğrafları gönder"
        assertNull(LightPlan.parse(mixed))
        assertTrue(LightPlan.expectsCompleteLocalPlan(mixed))
        assertEquals(TaskRouting.Route.FORMAT_REJECTED, TaskRouting.choose(mixed, true, true, true, true))
        assertNull(LightPlan.parse("Önce telefonun pil yüzdesi kaç"))
    }
}
