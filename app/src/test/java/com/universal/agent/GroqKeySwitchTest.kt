package com.universal.agent

import com.universal.agent.grok.GroqProvider
import com.universal.agent.grok.GroqRateBudget
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Headers
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Test

class GroqKeySwitchTest {
    @Test fun thirdCredentialIsSelectedWhenFirstTwoHaveLongCooldowns()=runBlocking {
        val server=MockWebServer();server.start()
        try {
            server.enqueue(MockResponse().setBody("""{"choices":[{"finish_reason":"stop","message":{"content":"ready"}}]}"""))
            val selected=mutableListOf<String>()
            val provider=GroqProvider("pool-primary","pool-model",baseUrl=server.url("/v1").toString().trimEnd('/'),
                fallbackKeys=listOf("pool-backup1","pool-backup2","pool-backup2"),onQuotaKeyChanged={selected.add(it)})
            val primary=provider.quotaBucket("pool-model")
            val first=provider.quotaBucket("pool-model","pool-backup1")
            GroqRateBudget.record(primary,cooldown(80),429)
            GroqRateBudget.record(first,cooldown(60),429)
            assertEquals(0L,provider.readyWaitMillis())
            assertEquals(emptyList<String>(),selected)
            assertNotNull(withTimeoutOrNull(3000) {provider.respond(JSONArray(),JSONArray(),"")})
            assertEquals(listOf("pool-backup2"),selected)
            assertEquals("Bearer pool-backup2",server.takeRequest().getHeader("Authorization"))
            assertTrue(GroqRateBudget.waitMillis(primary,4000,System.currentTimeMillis())>75000)
            assertTrue(GroqRateBudget.waitMillis(first,4000,System.currentTimeMillis())>55000)
        } finally {server.shutdown()}
    }
    @Test fun poolRotatesAfterConsecutiveActualRejectionsWithoutErasingCooldowns()=runBlocking {
        val selected=mutableListOf<String>()
        val provider=GroqProvider("rotate1","rotate-model",fallbackKeys=listOf("rotate2","rotate3"),onQuotaKeyChanged={selected.add(it)})
        GroqRateBudget.record(provider.quotaBucket("rotate-model"),cooldown(60),429)
        assertTrue(provider.tryAlternateQuotaKey())
        GroqRateBudget.record(provider.quotaBucket("rotate-model"),cooldown(60),429)
        assertTrue(provider.tryAlternateQuotaKey())
        assertEquals(listOf("rotate2","rotate3"),selected)
        GroqRateBudget.record(provider.quotaBucket("rotate-model"),cooldown(60),429)
        assertFalse(provider.tryAlternateQuotaKey())
    }
    @Test fun hybridPreflightUsesConcurrentRefillAndNeverAddsBothModelWaits() {
        val provider=GroqProvider("hybrid-primary","openai/gpt-oss-120b",visionModel="qwen/qwen3.8-27b")
        GroqRateBudget.record(provider.quotaBucket("qwen/qwen3.8-27b"),cooldown(10),429)
        GroqRateBudget.record(provider.quotaBucket("openai/gpt-oss-120b"),cooldown(25),429)
        val wait=provider.readyWaitMillis(true)
        assertTrue(wait in 24000L..25000L)
    }
    private fun cooldown(seconds:Int)=Headers.Builder().add("retry-after",seconds.toString()).build()
    @Test fun longKnownWaitSelectsBackupBeforeSendingAndKeepsOriginalCooldown()=runBlocking {
        val server=MockWebServer();server.start()
        try {
            server.enqueue(MockResponse().setBody("""{"choices":[{"finish_reason":"stop","message":{"content":"ready"}}]}"""))
            var switches=0;val waits=mutableListOf<Long>()
            val provider=GroqProvider("test-primary","test-model",baseUrl=server.url("/v1").toString().trimEnd('/'),
                fallbackKey="test-backup",onQuotaKeyChanged={switches++},onWait={waits.add(it)})
            val original=provider.quotaBucket("test-model")
            GroqRateBudget.record(original,cooldown(60),429)
            withTimeoutOrNull(3000) {
                provider.awaitReady()
                assertEquals(0,switches);assertEquals(original,provider.quotaBucket("test-model"))
                provider.respond(JSONArray(),JSONArray(),"")
            } ?: fail("Backup should be ready")
            assertEquals(1,switches);assertTrue(waits.isEmpty())
            assertEquals("Bearer test-backup",server.takeRequest().getHeader("Authorization"))
            assertTrue(GroqRateBudget.waitMillis(original,4000,System.currentTimeMillis())>55000)
            assertFalse(provider.tryAlternateQuotaKey())
        } finally {server.shutdown()}
    }
    @Test fun bothLimitedKeysKeepTheirCooldownAndDoNotOscillate()=runBlocking {
        var switches=0
        val provider=GroqProvider("primary-both","both-limited",fallbackKey="backup-both",onQuotaKeyChanged={switches++})
        val original=provider.quotaBucket("both-limited")
        val backup=provider.quotaBucket("both-limited","backup-both")
        GroqRateBudget.record(original,cooldown(30),429)
        GroqRateBudget.record(backup,cooldown(60),429)
        assertNull(withTimeoutOrNull(100) {provider.awaitReady();true})
        assertEquals(0,switches);assertEquals(original,provider.quotaBucket("both-limited"))
        assertFalse(provider.tryAlternateQuotaKey())
        assertTrue(GroqRateBudget.waitMillis(backup,1000,System.currentTimeMillis())>55000)
    }
    @Test fun shortWaitDoesNotSwitchCredentials()=runBlocking {
        var switches=0
        val provider=GroqProvider("primary-short","short-wait",fallbackKey="backup-short",onQuotaKeyChanged={switches++})
        GroqRateBudget.record(provider.quotaBucket("short-wait"),cooldown(3),429)
        assertNull(withTimeoutOrNull(100) {provider.awaitReady();true})
        assertEquals(0,switches)
    }
    @Test fun quotaIdentitySeparatesEndpointsAndKeysWithoutContainingTheSecret() {
        val provider=GroqProvider("test-secret-value","model")
        val bucket=provider.quotaBucket("model")
        assertFalse(bucket.contains("test-secret-value"))
        assertNotEquals(bucket,provider.quotaBucket("model","another-secret"))
        assertNotEquals(bucket,GroqProvider("test-secret-value","model",baseUrl="https://other.invalid").quotaBucket("model"))
    }
    @Test fun recoveredOriginalKeyCanBeReusedWithoutErasingEitherBudget()=runBlocking {
        var switches=0
        val provider=GroqProvider("recover-primary","recover-model",fallbackKey="recover-backup",onQuotaKeyChanged={switches++})
        val primary=provider.quotaBucket("recover-model")
        val backup=provider.quotaBucket("recover-model","recover-backup")
        GroqRateBudget.record(primary,cooldown(60),429)
        provider.awaitQuota("recover-model",4000,1000)
        assertEquals(backup,provider.quotaBucket("recover-model"))
        // Time passing is represented by old server timestamps; no cooldown is cleared.
        GroqRateBudget.record(primary,cooldown(1),429,now=System.currentTimeMillis()-2000)
        GroqRateBudget.record(backup,cooldown(60),429)
        provider.awaitQuota("recover-model",4000,1000)
        assertEquals(primary,provider.quotaBucket("recover-model"));assertEquals(2,switches)
        assertTrue(GroqRateBudget.waitMillis(backup,4000,System.currentTimeMillis())>55000)
    }
}
