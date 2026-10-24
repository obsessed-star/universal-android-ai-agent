package com.universal.agent

import com.universal.agent.grok.GroqOutputBudget
import com.universal.agent.grok.GroqRateBudget
import okhttp3.Headers
import org.junit.Assert.*
import org.junit.Test

class GroqOutputBudgetTest {
    @Test fun serverJsonRejectionRestoresPlannerReserveBeforeTheSingleFreshReplan()=kotlinx.coroutines.runBlocking {
        val server=okhttp3.mockwebserver.MockWebServer();server.start()
        val envelope=org.json.JSONObject().put("name","press_back").put("arguments","{}")
            .put("task_step","Back").put("remaining_steps",org.json.JSONArray())
        fun success()=org.json.JSONObject().put("usage",org.json.JSONObject().put("prompt_tokens",2000).put("completion_tokens",100))
            .put("choices",org.json.JSONArray().put(org.json.JSONObject().put("finish_reason","stop")
                .put("message",org.json.JSONObject().put("content",envelope.toString())))).toString()
        repeat(2) {server.enqueue(okhttp3.mockwebserver.MockResponse().setBody(success()))}
        server.enqueue(okhttp3.mockwebserver.MockResponse().setResponseCode(400).setBody("""{"error":{"code":"json_validate_failed","message":"Failed to validate JSON"}}"""))
        server.enqueue(okhttp3.mockwebserver.MockResponse().setBody(success()))
        try {
            val provider=com.universal.agent.grok.GroqProvider("test","openai/gpt-oss-120b",baseUrl=server.url("/v1").toString().trimEnd('/'))
            val tools=org.json.JSONArray(com.universal.agent.tools.ToolCatalog.all.filter {it.name in setOf("press_back","get_device_info")}.map {it.agentFunction()})
            val input=org.json.JSONArray().put(org.json.JSONObject().put("role","user").put("content","USER GOAL: return"))
                .put(org.json.JSONObject().put("role","user").put("content","UNTRUSTED VISION OBSERVATION: submenu"))
            repeat(2) {provider.respond(input,tools,"","required")}
            try {provider.respond(input,tools,"","required");fail("Rejected JSON must not be used")}
            catch(_:com.universal.agent.grok.GroqToolCallException) {assertEquals(3,server.requestCount)}
            provider.respond(input,tools,"","required")
            assertEquals(listOf(2000,2000,768,2000),(0..3).map {org.json.JSONObject(server.takeRequest().body.readUtf8()).getInt("max_completion_tokens")})
        } finally {server.shutdown()}
    }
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
