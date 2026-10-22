package com.universal.agent

import com.universal.agent.grok.*
import com.universal.agent.tools.ToolCatalog
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class GroqVisionRoutingTest {
    private fun image()=JSONArray().put(JSONObject().put("role","user").put("content",JSONArray().put(JSONObject()
        .put("type","input_image").put("image_url","data:image/jpeg;base64,"+"A".repeat(100_000)))))
    @Test fun imageBytesDoNotBecomeTextTokens() {
        assertTrue(GroqImageBudget.pending(image()))
        val messages=GroqProtocol.messages(image(),"")
        val (textChars,count)=GroqImageBudget.size(messages)
        assertEquals(1,count);assertTrue(textChars<2000)
        assertEquals(2048L,GroqImageBudget.TOKENS_PER_IMAGE)
        assertFalse(GroqImageBudget.pending(JSONArray().put(JSONObject().put("role","user").put("content","plain text"))))
    }
    @Test fun imageRoutesToVisionAndFollowingTextKeepsSelected120B()=runBlocking {
        val server=MockWebServer();server.start()
        repeat(2) {server.enqueue(MockResponse().setBody("""{"usage":{"prompt_tokens":3000},"choices":[{"finish_reason":"tool_calls","message":{"tool_calls":[{"id":"c","function":{"name":"press_back","arguments":"{}"}}]}}]}"""))}
        val provider=GroqProvider("test","openai/gpt-oss-120b",baseUrl=server.url("/v1").toString().trimEnd('/'),visionModel="qwen/qwen3.8-27b")
        try {
            val tools=JSONArray().put(ToolCatalog.all.first {it.name=="press_back"}.function())
            provider.respond(image(),tools,"")
            val visual=JSONObject(server.takeRequest().body.readUtf8())
            assertEquals("qwen/qwen3.8-27b",visual.getString("model"))
            assertTrue(visual.getJSONArray("messages").toString().contains("image_url"))
            provider.respond(JSONArray().put(JSONObject().put("role","user").put("content","text")),tools,"")
            assertEquals("openai/gpt-oss-120b",JSONObject(server.takeRequest().body.readUtf8()).getString("model"))
        } finally {server.shutdown();GroqRateBudget.clear("openai/gpt-oss-120b");GroqRateBudget.clear("qwen/qwen3.8-27b")}
    }
    @Test fun visualStrictActionIsLocallyValidatedAndReportsInvalidField()=runBlocking {
        val server=MockWebServer();server.start()
        fun reply(args:String)=JSONObject().put("choices",JSONArray().put(JSONObject().put("finish_reason","stop")
            .put("message",JSONObject().put("content",JSONObject().put("action",JSONObject().put("name","tap").put("arguments",JSONObject(args)))
                .put("task_step","Inspect navigation").put("remaining_steps",JSONArray()).toString())))).toString()
        server.enqueue(MockResponse().setBody(reply("{\"x\":40,\"y\":80}")))
        server.enqueue(MockResponse().setBody(reply("{\"wrongField\":true}")))
        val provider=GroqProvider("test","openai/gpt-oss-120b",baseUrl=server.url("/v1").toString().trimEnd('/'),visionModel="qwen/qwen3.8-27b")
        val tools=JSONArray(ToolCatalog.all.filter {it.name in setOf("tap","press_back")}.map {it.agentFunction()})
        try {
            val result=provider.respond(image(),tools,"","required")
            assertEquals("tap",result.getJSONArray("output").getJSONObject(0).getString("name"))
            val request=JSONObject(server.takeRequest().body.readUtf8())
            assertEquals("json_schema",request.getJSONObject("response_format").getString("type"))
            assertFalse(request.has("tools"))
            val schema=request.getJSONObject("response_format").getJSONObject("json_schema").getJSONObject("schema")
            val argsSchema=schema.getJSONObject("properties").getJSONObject("action").getJSONArray("anyOf").getJSONObject(0).getJSONObject("properties").getJSONObject("arguments")
            assertEquals("object",argsSchema.getString("type"))
            assertTrue(argsSchema.getJSONObject("properties").getJSONObject("x").getJSONArray("type").toString().contains("null"))
            try {provider.respond(image(),tools,"","required");fail("Invalid field must not execute")}
            catch(e:GroqToolCallException) {assertTrue(e.recoveryHint.contains("wrongField"))}
        } finally {server.shutdown();GroqRateBudget.clear("qwen/qwen3.8-27b")}
    }
    @Test fun imageWithoutAvailableVisionRouteNeverReachesTextModel()=runBlocking {
        val server=MockWebServer();server.start()
        try {
            val provider=GroqProvider("test","openai/gpt-oss-120b",baseUrl=server.url("/v1").toString().trimEnd('/'))
            try {provider.respond(image(),JSONArray(),"");fail("No vision model")} catch(e:IllegalStateException) {assertTrue(e.message.orEmpty().contains("görüntü modeli"))}
            assertEquals(0,server.requestCount)
        } finally {server.shutdown()}
    }
}
