package com.universal.agent

import com.universal.agent.core.GroqIntent
import com.universal.agent.core.RemotePlan
import com.universal.agent.grok.GeminiCloud
import com.universal.agent.grok.OrbitModels
import com.universal.agent.grok.QuotaFallbackPolicy
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class GeminiCloudTest {
    @Test fun acceptsOnlyValidGeminiKeys() {
        assertTrue(GeminiCloud.acceptsKey("AIzaSyDummyKeyForUnitTest1234567890"))
        assertTrue(GeminiCloud.acceptsKey("AQ.DummyKeyForUnitTest1234567890"))
        assertFalse(GeminiCloud.acceptsKey("AIzaShort"))
        assertFalse(GeminiCloud.acceptsKey("AQ.Short"))
        assertFalse(GeminiCloud.acceptsKey("AIzaSyDummy KeyWithSpace1234567890"))
        assertFalse(GeminiCloud.acceptsKey("gsk_123456789012345678901234567890"))
        assertFalse(GeminiCloud.acceptsKey("sk-or-v1-123456789012345678901234"))
        assertFalse(GeminiCloud.acceptsKey(""))
    }

    @Test fun normalizesRequestBodyForOpenAiCompatEndpoint() {
        val raw = JSONObject()
            .put("model", GeminiCloud.MODEL)
            .put("max_completion_tokens", 512)
            .put("parallel_tool_calls", true)
            .put("reasoning_effort", "low")
            .put(
                "response_format",
                JSONObject()
                    .put("type", "json_schema")
                    .put("json_schema", JSONObject().put("name", "test"))
            )
            .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", "hi")))

        val normalized = GeminiCloud.request(raw)
        assertFalse(normalized.has("max_completion_tokens"))
        assertEquals(512, normalized.getInt("max_tokens"))
        assertFalse(normalized.has("parallel_tool_calls"))
        assertFalse(normalized.has("reasoning_effort"))
        assertEquals("json_object", normalized.getJSONObject("response_format").getString("type"))
    }

    @Test fun rejectsUnsupportedGeminiModel() {
        val bad = JSONObject().put("model", "gemini-1.0-unknown")
        val err = runCatching { GeminiCloud.request(bad) }.exceptionOrNull()
        assertTrue(err is IllegalArgumentException)
    }

    @Test fun normalizesObjectToolCallArgumentsToJsonString() {
        val response = JSONObject().put(
            "choices", JSONArray().put(
                JSONObject().put(
                    "message", JSONObject().put(
                        "tool_calls", JSONArray().put(
                            JSONObject().put(
                                "function", JSONObject()
                                    .put("name", "tap")
                                    .put("arguments", JSONObject().put("id", "n1"))
                            )
                        )
                    )
                )
            )
        )
        GeminiCloud.normalizeToolArguments(response)
        val args = response.getJSONArray("choices").getJSONObject(0)
            .getJSONObject("message").getJSONArray("tool_calls").getJSONObject(0)
            .getJSONObject("function").get("arguments")
        assertTrue(args is String)
        assertEquals("n1", JSONObject(args as String).getString("id"))
    }

    @Test fun formatsErrorsAndRedactsApiKey() {
        val body = """{"error":{"message":"Invalid key AIzaSySecretValue1234567890123456 in request"}}"""
        val msg401 = GeminiCloud.error(401, body)
        assertTrue(msg401.contains("Gemini rejected the saved API key (401)"))
        assertFalse(msg401.contains("AIzaSySecretValue"))
        assertTrue(msg401.contains("[redacted]"))

        val aqBody = """{"error":{"message":"Invalid key AQ.SecretValue1234567890123456 in request"}}"""
        val msgAq401 = GeminiCloud.error(401, aqBody)
        assertTrue(msgAq401.contains("Gemini rejected the saved API key (401)"))
        assertFalse(msgAq401.contains("AQ.SecretValue"))
        assertTrue(msgAq401.contains("[redacted]"))

        val msg429 = GeminiCloud.error(429, """{"error":{"message":"Quota exceeded"}}""")
        assertTrue(msg429.contains("Gemini quota or rate limit reached (429)"))
        assertTrue(msg429.contains("Quota exceeded"))

        val msg400 = GeminiCloud.error(400, """{"error":{"message":"Bad arg"}}""")
        assertTrue(msg400.contains("Gemini rejected the request (400)"))
    }

    @Test fun registeredInOrbitModelsAndQuotaFallbackPolicy() {
        assertEquals(GeminiCloud.MODELS, OrbitModels.options("gemini"))
        for (model in GeminiCloud.MODELS) {
            assertTrue(OrbitModels.vision("gemini", model))
        }
        assertEquals("gemini", QuotaFallbackPolicy.order.first())
        assertTrue(QuotaFallbackPolicy.isFree("gemini", GeminiCloud.MODEL))
        assertTrue(QuotaFallbackPolicy.isFree("gemini", GeminiCloud.LITE_MODEL))
        assertFalse(QuotaFallbackPolicy.isFree("gemini", GeminiCloud.PRO_MODEL))
    }

    @Test fun remotePlanRoutesGeminiToGoogleOpenAiEndpoint() = runBlocking {
        var observed = false
        val fakeKey = "AIzaSyDummyKeyForUnitTest1234567890"
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            assertEquals(GeminiCloud.BASE_URL + "/chat/completions", request.url.toString())
            assertEquals("Bearer $fakeKey", request.header("Authorization"))
            val body = JSONObject(Buffer().apply { request.body!!.writeTo(this) }.readUtf8())
            assertEquals(GeminiCloud.MODEL, body.getString("model"))
            assertFalse(body.has("max_completion_tokens"))
            assertFalse(body.has("reasoning_effort"))
            assertFalse(body.has("parallel_tool_calls"))
            assertEquals("json_object", body.getJSONObject("response_format").getString("type"))
            observed = true
            val reply = JSONObject().put(
                "choices", JSONArray().put(
                    JSONObject().put("finish_reason", "stop")
                        .put(
                            "message", JSONObject().put("role", "assistant")
                                .put("content", JSONObject().put("intent", "TRY_CLOCK").toString())
                        )
                )
            )
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(reply.toString().toResponseBody("application/json".toMediaType())).build()
        }.build()

        val intent = RemotePlan(client).groq(
            fakeKey,
            "Please find the stopwatch controls",
            targetOnly = true,
            gemini = true
        )
        assertEquals(GroqIntent.TRY_CLOCK, intent)
        assertTrue(observed)
    }

    @Test fun remotePlanRetriesGeminiOnTransient503() = runBlocking {
        var attempts = 0
        val fakeKey = "AQ.DummyKeyForUnitTest1234567890"
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            attempts++
            if (attempts == 1) {
                Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(503).message("Service Unavailable")
                    .body("""{"error":{"message":"Temporarily overloaded"}}""".toResponseBody("application/json".toMediaType())).build()
            } else {
                val reply = JSONObject().put(
                    "choices", JSONArray().put(
                        JSONObject().put("finish_reason", "stop")
                            .put(
                                "message", JSONObject().put("role", "assistant")
                                    .put("content", JSONObject().put("intent", "TRY_CLOCK").toString())
                            )
                    )
                )
                Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                    .body(reply.toString().toResponseBody("application/json".toMediaType())).build()
            }
        }.build()

        val intent = RemotePlan(client).groq(
            fakeKey,
            "Please find the stopwatch controls",
            targetOnly = true,
            gemini = true
        )
        assertEquals(GroqIntent.TRY_CLOCK, intent)
        assertEquals(2, attempts)
    }
}
