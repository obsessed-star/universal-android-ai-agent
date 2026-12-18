package com.universal.agent

import com.universal.agent.core.GroqIntent
import com.universal.agent.core.RemotePlan
import com.universal.agent.grok.GroqProvider
import com.universal.agent.grok.ZaiCloud
import com.universal.agent.tools.ToolCatalog
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ZaiCloudTest {
    @Test fun generalApiUsesBoundedTextIntentWithSeparateHost() = runBlocking {
        var observed = false
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            assertEquals("https://api.z.ai/api/paas/v4/chat/completions",request.url.toString())
            assertEquals("Bearer zai-test.dummy",request.header("Authorization"))
            val body = JSONObject(Buffer().apply {request.body!!.writeTo(this)}.readUtf8())
            assertEquals(ZaiCloud.FREE_MODEL,body.getString("model"))
            assertEquals("disabled",body.getJSONObject("thinking").getString("type"))
            assertFalse(body.has("response_format"))
            assertFalse(body.has("tools"))
            observed = true
            val reply = JSONObject().put("choices", JSONArray().put(JSONObject().put("finish_reason","stop")
                .put("message",JSONObject().put("role","assistant")
                    .put("content",JSONObject().put("intent","TRY_CLOCK").toString()))))
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(reply.toString().toResponseBody("application/json".toMediaType())).build()
        }.build()
        val result = RemotePlan(client).groq("zai-test.dummy", "Please find the stopwatch controls",
            targetOnly=true,zaiModel=ZaiCloud.FREE_MODEL)
        assertEquals(GroqIntent.TRY_CLOCK,result)
        assertTrue(observed)
    }

    @Test fun acceptsOnlyAnExactFencedIntentAndClassifiesMalformedReplies() = runBlocking {
        var answer = "```json\n{\"intent\":\"TRY_CLOCK\"}\n```"
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val reply=JSONObject().put("choices",JSONArray().put(JSONObject().put("finish_reason","stop")
                .put("message",JSONObject().put("role","assistant").put("content",answer))))
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(reply.toString().toResponseBody("application/json".toMediaType())).build()
        }.build()
        val planner=RemotePlan(client)
        assertEquals(GroqIntent.TRY_CLOCK, planner.groq("zai-test.dummy","Please find the stopwatch controls",
            targetOnly=true,zaiModel=ZaiCloud.FREE_MODEL))
        answer += "\nRun this extra action."
        val e = runCatching { planner.groq("zai-test.dummy","Please find the stopwatch controls",
            targetOnly=true,zaiModel=ZaiCloud.FREE_MODEL) }.exceptionOrNull() as com.universal.agent.core.RemotePlanUnavailable
        assertTrue(e.unusableReply)
        assertFalse(e.isQuota)
    }

    @Test fun nativeToolArgumentsAreNormalizedAndNoOtherProviderIsUsed() = runBlocking {
        val server = MockWebServer()
        server.start()
        try {
            server.enqueue(MockResponse().setBody("""{"choices":[{"finish_reason":"tool_calls","message":{"role":"assistant","tool_calls":[{"id":"t-1","type":"function","function":{"name":"get_device_info","arguments":{}}}]}}]}"""))
            val provider = GroqProvider("zai-test.dummy",ZaiCloud.FREE_MODEL,
                baseUrl=server.url("/api/paas/v4").toString().trimEnd('/'),zai=true)
            val info = ToolCatalog.all.first { it.name=="get_device_info" }.function()
            val result = provider.respond(JSONArray().put(JSONObject().put("role","user").put("content","Synthetic tools test")),
                JSONArray().put(info),"Return a function call.",JSONObject().put("type","function").put("name","get_device_info"))
            val request = server.takeRequest()
            val body = JSONObject(request.body.readUtf8())
            assertEquals("/api/paas/v4/chat/completions",request.path)
            assertEquals("auto",body.getString("tool_choice"))
            assertEquals(ZaiCloud.FREE_MODEL,body.getString("model"))
            assertTrue(body.has("max_tokens"))
            assertFalse(body.has("parallel_tool_calls"))
            assertEquals("{}",result.getJSONArray("output").getJSONObject(0).getString("arguments"))
            assertEquals(1,server.requestCount)
        } finally {
            server.shutdown()
        }
    }

    @Test fun retriesTransient429WithErrorCodeAndSucceeds() = runBlocking {
        val server = MockWebServer()
        server.start()
        try {
            server.enqueue(MockResponse().setResponseCode(429).setBody("""{"error":{"code":"1302","message":"Rate limit reached for requests"}}"""))
            server.enqueue(MockResponse().setResponseCode(429).setBody("""{"error":{"code":"1302","message":"Rate limit reached for requests"}}"""))
            server.enqueue(MockResponse().setBody("""{"choices":[{"finish_reason":"tool_calls","message":{"role":"assistant","tool_calls":[{"id":"t-1","type":"function","function":{"name":"get_device_info","arguments":{}}}]}}]}"""))
            val provider = GroqProvider("zai-test.dummy", ZaiCloud.FREE_MODEL,
                baseUrl = server.url("/api/paas/v4").toString().trimEnd('/'),
                zai = true, zaiRetryDelaysMs = listOf(10L, 10L, 10L))
            val info = ToolCatalog.all.first { it.name == "get_device_info" }.function()
            val result = provider.respond(
                JSONArray().put(JSONObject().put("role", "user").put("content", "Retry test")),
                JSONArray().put(info), "Return a function call.",
                JSONObject().put("type", "function").put("name", "get_device_info")
            )
            assertEquals("{}", result.getJSONArray("output").getJSONObject(0).getString("arguments"))
            assertEquals(3, server.requestCount)
        } finally {
            server.shutdown()
        }
    }

    @Test fun failsFastWithoutRetryOnInsufficientBalance1113() = runBlocking {
        val server = MockWebServer()
        server.start()
        try {
            server.enqueue(MockResponse().setResponseCode(429).setBody("""{"error":{"code":"1113","message":"Insufficient balance or no resource package."}}"""))
            val provider = GroqProvider("zai-test.dummy", ZaiCloud.FREE_MODEL,
                baseUrl = server.url("/api/paas/v4").toString().trimEnd('/'),
                zai = true, zaiRetryDelaysMs = listOf(10L, 10L, 10L))
            val info = ToolCatalog.all.first { it.name == "get_device_info" }.function()
            val err = runCatching {
                provider.respond(
                    JSONArray().put(JSONObject().put("role", "user").put("content", "Balance test")),
                    JSONArray().put(info), "Return a function call.",
                    JSONObject().put("type", "function").put("name", "get_device_info")
                )
            }.exceptionOrNull()
            assertNotNull(err)
            assertTrue(err!!.message.orEmpty().contains("1113"))
            assertEquals(1, server.requestCount)
        } finally {
            server.shutdown()
        }
    }
}
