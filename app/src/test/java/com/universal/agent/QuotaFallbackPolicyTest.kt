package com.universal.agent

import com.universal.agent.core.RemotePlan
import com.universal.agent.core.RemotePlanUnavailable
import com.universal.agent.grok.QuotaFallbackPolicy
import com.universal.agent.grok.ZaiCloud
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test

class QuotaFallbackPolicyTest {
    @Test fun onlyFreeProviderSpecificModelsAreEligible() {
        assertEquals(listOf("gemini","zai","typhoon","openrouter"),QuotaFallbackPolicy.order)
        assertTrue(QuotaFallbackPolicy.isFree("gemini",com.universal.agent.grok.GeminiCloud.MODEL))
        assertTrue(QuotaFallbackPolicy.isFree("gemini",com.universal.agent.grok.GeminiCloud.LITE_MODEL))
        assertFalse(QuotaFallbackPolicy.isFree("gemini",com.universal.agent.grok.GeminiCloud.PRO_MODEL))
        assertTrue(QuotaFallbackPolicy.isFree("zai",ZaiCloud.FREE_MODEL))
        assertFalse(QuotaFallbackPolicy.isFree("zai",ZaiCloud.PAID_MODEL))
        assertTrue(QuotaFallbackPolicy.isFree("openrouter","openai/gpt-oss-120b:free"))
        assertFalse(QuotaFallbackPolicy.isFree("openrouter","openai/gpt-oss-120b"))
        assertFalse(QuotaFallbackPolicy.isFree("openrouter","unlisted/example:free"))
        assertFalse(QuotaFallbackPolicy.isFree("claude","claude-sonnet-4-6"))
        assertFalse(QuotaFallbackPolicy.isFree("xai","grok-4.7"))
        assertFalse(QuotaFallbackPolicy.isFree("groq","qwen/qwen3.8-27b"))
    }

    @Test fun onlyConfirmedRateLimitCanTriggerFallback() = runBlocking {
        var status = 429
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(status).message("Fake")
                .body("""{"error":{"message":"test only"}}""".toResponseBody("application/json".toMediaType())).build()
        }.build()
        for(code in listOf(429,401,403,500)) {
            status=code
            val ex = runCatching {
                RemotePlan(client).groq("zai-mock.token","Please find the stopwatch controls",
                    targetOnly=true,zaiModel=ZaiCloud.FREE_MODEL)
            }.exceptionOrNull() as RemotePlanUnavailable
            assertEquals(code==429,ex.isQuota)
        }
    }
}
