package com.universal.agent

import com.universal.agent.core.LocalTaskPlanner
import com.universal.agent.grok.GroqRateBudget
import com.universal.agent.grok.GroqProvider
import kotlinx.coroutines.runBlocking
import okhttp3.Headers
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class TaskBudgetTest {
    @Test fun rejectedGenerationQuotaHeadersAreHonoredAndHeaderlessErrorsDoNotClearThem() {
        val headers=Headers.Builder().add("x-ratelimit-limit-tokens","6000").add("x-ratelimit-remaining-tokens","300")
            .add("x-ratelimit-reset-tokens","57s").build()
        GroqRateBudget.record("rejected-quota",headers,400,1000)
        assertEquals(7100,GroqRateBudget.waitMillis("rejected-quota",1000,1000))
        GroqRateBudget.record("rejected-quota",Headers.Builder().build(),400,1100)
        assertEquals(7000,GroqRateBudget.waitMillis("rejected-quota",1000,1100))
    }
    @Test fun successfulGroqCallsDoNotInsertEightSecondCooldownAndKeepSelectedComplexModel()=runBlocking {
        val server=MockWebServer();server.start()
        try {
            repeat(2) {server.enqueue(MockResponse().addHeader("x-ratelimit-limit-tokens","8000")
                .addHeader("x-ratelimit-remaining-tokens","7000").addHeader("x-ratelimit-reset-tokens","7.5s")
                .setBody("""{"usage":{"prompt_tokens":100},"choices":[{"finish_reason":"tool_calls","message":{"tool_calls":[{"id":"c","function":{"name":"press_back","arguments":"{}"}}]}}]}"""))}
            val waits=mutableListOf<Long>()
            val provider=GroqProvider("gsk_fake_only","openai/gpt-oss-120b",baseUrl=server.url("/v1").toString().trimEnd('/'),onWait={waits.add(it)})
            GroqRateBudget.clear("openai/gpt-oss-120b")
            repeat(2) {provider.awaitReady();provider.respond(JSONArray(),JSONArray(),"test")}
            assertTrue(waits.isEmpty())
            repeat(2) {val request=JSONObject(server.takeRequest().body.readUtf8());assertEquals("openai/gpt-oss-120b",request.getString("model"));assertEquals("low",request.getString("reasoning_effort"))}
        } finally {GroqRateBudget.clear("openai/gpt-oss-120b");server.shutdown()}
    }
    @Test fun encryptedBackupSwitchRetriesOnlyOnceAndNeverReusesSameKey()=runBlocking {
        val provider=GroqProvider("fake-primary","fallback-test",fallbackKey="fake-backup")
        assertTrue(provider.tryAlternateQuotaKey());assertFalse(provider.tryAlternateQuotaKey())
        assertFalse(GroqProvider("same","same-key",fallbackKey="same").tryAlternateQuotaKey())
    }
    @Test fun complexTasksAllow120StepsWithinTwentyMinutes() {
        assertEquals(120,com.universal.agent.core.AgentLimits.MAX_STEPS)
        assertEquals(20*60*1000L,com.universal.agent.core.AgentLimits.TIMEOUT_MS)
    }
    @Test fun localModeOnlyAcceptsNavigation() {
        assertEquals("general",LocalTaskPlanner.section("Telefonun ayarlarını aç."))
        assertEquals("bluetooth",LocalTaskPlanner.section("Bluetooth ayarlarını aç"))
        assertEquals("display",LocalTaskPlanner.section("Ekran ayarlarını göster"))
        listOf("ekran arka plan fotoğrafını değiştir", "karanlık modu aç", "Bluetooth'u aç", "Ayarları aç ve tüm dosyaları sil").forEach { assertNull(it,LocalTaskPlanner.section(it)) }
    }
    @Test fun noArtificialSpacingWhenTokensAreAvailable() {
        val headers=Headers.Builder().add("x-ratelimit-remaining-tokens","300").add("x-ratelimit-reset-tokens","1m2.5s").build()
        GroqRateBudget.record("test-budget",headers,200,1000)
        assertEquals(0,GroqRateBudget.waitMillis("test-budget",200,1000))
        assertEquals(62500,GroqRateBudget.waitMillis("test-budget",1000,1000))
        assertEquals(0,GroqRateBudget.waitMillis("test-budget",1000,100000))
        assertEquals(125,GroqRateBudget.durationMillis("125ms"))
    }
    @Test fun waitsOnlyForTokenDeficitAndCountsElapsedTime() {
        val headers=Headers.Builder().add("x-ratelimit-limit-tokens","6000").add("x-ratelimit-remaining-tokens","300")
            .add("x-ratelimit-reset-tokens","57s").build()
        GroqRateBudget.record("refill",headers,200,1000)
        assertEquals(7100,GroqRateBudget.waitMillis("refill",1000,1000))
        assertEquals(3100,GroqRateBudget.waitMillis("refill",1000,5000))
        assertEquals(0,GroqRateBudget.waitMillis("refill",1000,8200))
        assertEquals(0,GroqRateBudget.waitMillis("refill",200,1000))
    }
    @Test fun dailyRequestExhaustionStillHonorsResetAnd429StillHonorsRetryAfter() {
        val headers=Headers.Builder().add("x-ratelimit-remaining-requests","0").add("x-ratelimit-reset-requests","2m")
            .add("x-ratelimit-limit-tokens","6000").add("x-ratelimit-remaining-tokens","5000").add("retry-after","3").build()
        GroqRateBudget.record("daily",headers,429,1000)
        assertEquals(120000,GroqRateBudget.waitMillis("daily",1000,1000))
        assertEquals(125,GroqRateBudget.retryAfterMillis(Headers.Builder().add("retry-after","0.125").build()))
        assertEquals(2500,GroqRateBudget.retryAfterMillis(Headers.Builder().add("x-ratelimit-reset-tokens","2.5s").build()))
    }
    @Test fun noRetryWhenGroqReturns429AndNoRawMessageLeak()=runBlocking {
        val server=MockWebServer();server.start()
        try {
            server.enqueue(MockResponse().setResponseCode(429).addHeader("retry-after","31").setBody("""{"error":{"code":"rate_limit_exceeded","message":"private-content"}}"""))
            val provider=GroqProvider("gsk_test_not_real","test-429",baseUrl=server.url("/v1").toString().trimEnd('/'))
            try {provider.respond(JSONArray(),JSONArray(),"");fail("must fail")} catch(e:IllegalStateException) {
                assertTrue(e.message.orEmpty().contains("31 seconds"));assertFalse(e.message.orEmpty().contains("private-content"))
                assertTrue(e is com.universal.agent.grok.GroqRateLimitException)
                assertEquals(31000L,(e as com.universal.agent.grok.GroqRateLimitException).retryAfterMillis)
            }
            assertEquals(1,server.requestCount)
            assertTrue(GroqRateBudget.waitMillis(provider.quotaBucket("test-429"),1000,System.currentTimeMillis())>29000)
        }finally{server.shutdown()}
    }
}
