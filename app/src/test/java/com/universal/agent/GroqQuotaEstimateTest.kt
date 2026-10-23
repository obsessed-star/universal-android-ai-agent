package com.universal.agent
import com.universal.agent.grok.GroqQuotaEstimate
import com.universal.agent.grok.GroqRateBudget
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
class GroqQuotaEstimateTest {
    @org.junit.Test fun dailyQuotaIsIdentifiedWithoutInventingAPerMinuteRefillBudget() {
        val body=org.json.JSONObject().put("error",org.json.JSONObject().put("message","Rate limit on tokens per day (TPD): Limit 200000, Used 198387, Requested 6181.")).toString()
        org.junit.Assert.assertEquals("TPD",GroqQuotaEstimate.quotaKind(body))
        org.junit.Assert.assertNull(GroqQuotaEstimate.tokenLimit(body))
        org.junit.Assert.assertEquals("RPD",GroqQuotaEstimate.quotaKind("""{"error":{"message":"requests per day (RPD)"}}"""))
    }
    @Test fun outputTokenLimitWithoutUsedCountIsNotAnOrdinaryTotalTokenCooldown() {
        val body="""{"error":{"message":"Request too large on output tokens per minute (OTPM): Limit 1000, Requested 1070."}}"""
        val parsed=GroqQuotaEstimate.tokenLimit(body)!!
        assertTrue(parsed.outputOnly);assertFalse(parsed.inputOnly)
        assertEquals(1000L,parsed.limit);assertEquals(1070L,parsed.requested)
        val model="test-output-separate";GroqRateBudget.clear(model)
        GroqRateBudget.recordTokenError(model,body,now=1000)
        assertEquals(0L,GroqRateBudget.waitMillis(model,5000,1000,estimatedOutputTokens=400))
        GroqRateBudget.recordOutputUsage(model,700,now=1000)
        assertTrue(GroqRateBudget.waitMillis(model,0,1000,estimatedOutputTokens=400) in 6000..6200)
        assertEquals(0L,GroqRateBudget.waitMillis(model,0,1000,estimatedOutputTokens=200))
        GroqRateBudget.clear(model)
    }
    @Test fun explicitAdmissionCostRaisesOnlyItsOwnEstimateWithoutReducingCooldowns() {
        val key="test:visual";GroqQuotaEstimate.clear(key)
        try {
            assertEquals(4000L,GroqQuotaEstimate.estimate(key,4000))
            GroqQuotaEstimate.learn(key,4000,6000)
            assertTrue(GroqQuotaEstimate.estimate(key,4000)>=6000)
            assertEquals(4000L,GroqQuotaEstimate.estimate("test:text",4000))
            val learned=GroqQuotaEstimate.estimate(key,4000)
            GroqQuotaEstimate.learn(key,4000,2000)
            assertEquals(learned,GroqQuotaEstimate.estimate(key,4000))
        } finally {GroqQuotaEstimate.clear(key)}
    }
    @Test fun separateInputLimitSurvivesTotalHeadersAndChargesSuccessfulRequests() {
        val model="test-hidden-input";GroqRateBudget.clear(model)
        val headers=okhttp3.Headers.Builder().add("x-ratelimit-limit-tokens","8000").add("x-ratelimit-remaining-tokens","5000").add("x-ratelimit-reset-tokens","22.5s").build()
        val body="""{"error":{"type":"tokens","message":"on input tokens per minute (ITPM): Limit 7000, Used 3000, Requested 5000."}}"""
        try {
            GroqRateBudget.record(model,headers,200,now=1000)
            GroqRateBudget.recordTokenError(model,body,now=1000)
            assertTrue(GroqRateBudget.waitMillis(model,5000,1000) in 8600..8800)
            assertEquals(0L,GroqRateBudget.waitMillis(model,5000,10000))
            GroqRateBudget.record(model,headers,200,now=10000,estimatedTokens=5000)
            assertTrue(GroqRateBudget.waitMillis(model,5000,10000)>40000)
        } finally {GroqRateBudget.clear(model)}
    }
    @Test fun onlyExplicitPerMinuteTokenErrorsCanCalibrateTheBudget() {
        fun body(type:String,limit:String)=JSONObject().put("error",JSONObject().put("type",type).put("message","Rate limit on $limit: Limit 8000, Used 3000, Requested 6123.")).toString()
        assertEquals(6123L,GroqQuotaEstimate.requestedTokens(body("tokens","(TPM)")))
        assertEquals(0L,GroqQuotaEstimate.requestedTokens(body("tokens","(TPD)")))
        assertEquals(6123L,GroqQuotaEstimate.requestedTokens(body("input_tokens","(ITPM)")))
        assertEquals(0L,GroqQuotaEstimate.requestedTokens("invalid"))
    }
}
