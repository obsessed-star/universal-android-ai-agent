package com.universal.agent

import com.universal.agent.core.LocalTaskPlanner
import com.universal.agent.grok.GroqRateBudget
import com.universal.agent.grok.GroqProvider
import kotlinx.coroutines.runBlocking
import okhttp3.Headers
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Test

class TaskBudgetTest {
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
    @Test fun respectsTokenResetAndMinRequestSpacing() {
        val headers=Headers.Builder().add("x-ratelimit-remaining-tokens","300").add("x-ratelimit-reset-tokens","1m2.5s").build()
        GroqRateBudget.record("test-budget",headers,200,1000)
        assertEquals(8000,GroqRateBudget.waitMillis("test-budget",200,1000))
        assertEquals(62500,GroqRateBudget.waitMillis("test-budget",1000,1000))
        assertEquals(0,GroqRateBudget.waitMillis("test-budget",1000,100000))
        assertEquals(125,GroqRateBudget.durationMillis("125ms"))
    }
    @Test fun noRetryWhenGroqReturns429AndNoRawMessageLeak()=runBlocking {
        val server=MockWebServer();server.start()
        try {
            server.enqueue(MockResponse().setResponseCode(429).addHeader("retry-after","31").setBody("""{"error":{"code":"rate_limit_exceeded","message":"private-content"}}"""))
            val provider=GroqProvider("gsk_test_not_real","test-429",baseUrl=server.url("/v1").toString().trimEnd('/'))
            try {provider.respond(JSONArray(),JSONArray(),"");fail("must fail")} catch(e:IllegalStateException) {
                assertTrue(e.message.orEmpty().contains("31 saniye"));assertFalse(e.message.orEmpty().contains("private-content"))
            }
            assertEquals(1,server.requestCount)
            assertTrue(GroqRateBudget.waitMillis("test-429",1000,System.currentTimeMillis())>29000)
        }finally{server.shutdown()}
    }
}
