package com.universal.agent

import com.universal.agent.grok.*
import kotlinx.coroutines.runBlocking
import okhttp3.Headers
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class QuotaWaitTest {
    @Test fun longCooldownYieldsForLocalInterruptionWithoutWaitingForCloud()=runBlocking {
        var now=0L;var checks=0
        assertThrows(QuotaWaitInterrupted::class.java) {runBlocking {
            QuotaWait.await(473000,observer={++checks==3},pause={now+=it},clock={now})
        }}
        assertEquals(4000L,now);assertEquals(3,checks)
    }
    @Test fun absentInterruptionPreservesTheWholeCooldownAndDoesNotPollAfterIt()=runBlocking {
        var now=0L;var checks=0;val pauses=mutableListOf<Long>()
        QuotaWait.await(4500,observer={checks++;false},pause={pauses.add(it);now+=it},clock={now})
        assertEquals(4500L,now);assertEquals(listOf(2000L,2000L,500L),pauses);assertEquals(3,checks)
        QuotaWait.await(0,observer={fail("No wait needs no observation");false})
    }
    @Test fun providerPreflightAndMeasuredRequestWaitBothYieldWithoutClearingCooldown()=runBlocking {
        var requests=0
        val provider=GroqProvider("quota-observer-test","openai/gpt-oss-120b",beforeRequest={requests++},baseUrl="https://quota-wait-test.invalid")
        val bucket=provider.quotaBucket("openai/gpt-oss-120b")
        GroqRateBudget.record(bucket,Headers.Builder().add("retry-after","473").build(),429)
        provider.setQuotaWaitObserver {true}
        try {
            assertThrows(QuotaWaitInterrupted::class.java) {runBlocking {provider.awaitReady()}}
            assertThrows(QuotaWaitInterrupted::class.java) {runBlocking {provider.awaitQuota("openai/gpt-oss-120b",100,100)}}
            assertThrows(QuotaWaitInterrupted::class.java) {runBlocking {
                provider.respond(JSONArray().put(JSONObject().put("role","user").put("content","Continue")),JSONArray(),"")
            }}
            assertEquals(0,requests)
            assertTrue(provider.readyWaitMillis()>470000)
        } finally {GroqRateBudget.clear(bucket)}
    }
}
