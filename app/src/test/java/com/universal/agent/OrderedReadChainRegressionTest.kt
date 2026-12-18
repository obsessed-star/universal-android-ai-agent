package com.universal.agent

import com.universal.agent.core.*
import com.universal.agent.ui.TaskRouting
import org.junit.Assert.*
import org.junit.Test

class OrderedReadChainRegressionTest {
    @Test fun everySupportedStatusStepHasAPreview() {
        for(a in PhoneTask.Action.entries.filter(PhoneTask::isSafeListAction)){
            assertTrue(a.name,LightPlan.preview(LightStep.Phone(a)).isNotBlank())
        }
    }
    @Test fun naturalEnglishChainKeepsAllThreeStepsInOrder() {
        val q="First, what is my battery percentage? Then how much storage is free? Then what time is it?"
        val expected=listOf(PhoneTask.Action.BATTERY_LEVEL,PhoneTask.Action.STORAGE_FREE,PhoneTask.Action.CLOCK_TIME).map{LightStep.Phone(it)}
        assertEquals(expected,LightPlan.parse(q))
        assertEquals(TaskRouting.Route.DEVICE,TaskRouting.choose(q,false,false))
    }
    @Test fun unknownOrImperativeTailCannotFallThroughToLocalPrefixOrCloud() {
        val q="First, what is my battery percentage? Then turn on Bluetooth"
        assertNull(LightPlan.parse(q))
        assertTrue(LightPlan.expectsCompleteLocalPlan(q))
        assertEquals(TaskRouting.Route.FORMAT_REJECTED,TaskRouting.choose(q,true,true,true,true))
    }
}
