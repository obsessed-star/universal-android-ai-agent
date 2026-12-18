package com.universal.agent

import com.universal.agent.core.RemotePlan
import com.universal.agent.core.RemotePlanUnavailable
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException

class RemotePlanFailureTest {
    @Test fun authAndOutageFailuresHaveDifferentInstructionsAndDoNotRetry() = runBlocking {
        for ((code, expected) in listOf(401 to "saved key", 403 to "selected model", 503 to "temporarily unavailable")) {
            var calls = 0
            val client = OkHttpClient.Builder().retryOnConnectionFailure(false).addInterceptor { chain ->
                calls++
                Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                    .code(code).message("Mock error")
                    .body("""{"error":{"message":"internal-mock-body"}}""".toResponseBody("application/json".toMediaType())).build()
            }.build()
            val error = runCatching {
                RemotePlan(client).groq("typhoon-mock.key", "Please find the stopwatch controls", typhoon = true)
            }.exceptionOrNull() as RemotePlanUnavailable
            assertTrue(error.message.orEmpty().contains("Typhoon AI"))
            assertTrue(error.message.orEmpty().contains(expected))
            assertFalse(error.message.orEmpty().contains("internal-mock-body"))
            assertFalse(error.isQuota)
            assertFalse(error.unusableReply)
            assertEquals(1, calls)
        }
    }

    @Test fun networkFailureDoesNotMasqueradeAsAnInvalidModelResponse() = runBlocking {
        val client = OkHttpClient.Builder().retryOnConnectionFailure(false)
            .addInterceptor { throw IOException("sensitive mock transport detail") }.build()
        val error = runCatching {
            RemotePlan(client).groq("typhoon-mock.key", "Please find the stopwatch controls", typhoon = true)
        }.exceptionOrNull() as RemotePlanUnavailable
        assertTrue(error.message.orEmpty().contains("Check your internet connection"))
        assertFalse(error.message.orEmpty().contains("sensitive mock"))
        assertFalse(error.unusableReply)
        assertFalse(error.isQuota)
    }
}
