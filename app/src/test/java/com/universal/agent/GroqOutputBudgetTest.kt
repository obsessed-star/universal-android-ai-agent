package com.universal.agent

import com.universal.agent.grok.GroqOutputBudget
import com.universal.agent.grok.GroqRateBudget
import okhttp3.Headers
import org.junit.Assert.*
import org.junit.Test

class GroqOutputBudgetTest {
    @Test fun explicitOutputLimitCapsEveryStageAndCannotBeUndercutByItsFloor() {
        val prefix="test-ceiling-model"
        GroqOutputBudget.cap(prefix,1000)
        assertEquals(1000L,GroqOutputBudget.limit("$prefix/low",2400,1024))
        assertEquals(800L,GroqOutputBudget.limit("$prefix/none",800,512))
        assertEquals(2400L,GroqOutputBudget.limit("other-model/low",2400,1024))
    }
    @Test fun twoValidatedOutputsReduceReservationWithReasoningHeadroom() {
        val key="test-output-focus";GroqOutputBudget.invalidate(key)
        GroqOutputBudget.validated(key,802)
        assertEquals(2400L,GroqOutputBudget.limit(key,2400,1024))
        GroqOutputBudget.validated(key,624)
        assertEquals(1152L,GroqOutputBudget.limit(key,2400,1024))
        assertEquals(800L,GroqOutputBudget.limit("other-stage",800,512))
        GroqOutputBudget.validated(key,1500)
        assertEquals(2112L,GroqOutputBudget.limit(key,2400,1024))
        GroqOutputBudget.invalidate(key)
        assertEquals(2400L,GroqOutputBudget.limit(key,2400,1024))
    }
    @Test fun missingUsageDoesNotShrinkAndSimpleResponsesCannotUndercutFloor() {
        val key="test-output-floor";GroqOutputBudget.invalidate(key)
        GroqOutputBudget.validated(key,0);GroqOutputBudget.validated(key,-1)
        assertEquals(800L,GroqOutputBudget.limit(key,800,512))
        repeat(2) {GroqOutputBudget.validated(key,50)}
        assertEquals(512L,GroqOutputBudget.limit(key,800,512))
        GroqOutputBudget.invalidate(key)
    }
    @Test fun smallerActualRequestReservationReducesQuotaWaitWithoutIgnoringRetryAfter() {
        val model="test-output-quota";GroqRateBudget.clear(model)
        val headers=Headers.Builder().add("x-ratelimit-limit-tokens","8000")
            .add("x-ratelimit-remaining-tokens","1579").add("x-ratelimit-reset-tokens","48.157s").build()
        GroqRateBudget.record(model,headers,200,now=1000)
        val before=GroqRateBudget.waitMillis(model,4936,1000)
        val after=GroqRateBudget.waitMillis(model,4936-2400+1152,1000)
        assertTrue(before-after in 9300L..9400L)
        GroqRateBudget.record(model,headers.newBuilder().add("retry-after","30").build(),429,now=1000)
        assertTrue(GroqRateBudget.waitMillis(model,3688,1000)>=30000L)
        GroqRateBudget.clear(model)
    }
}
