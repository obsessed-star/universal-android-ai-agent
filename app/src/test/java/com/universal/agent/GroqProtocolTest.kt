package com.universal.agent

import com.universal.agent.grok.GroqProtocol
import com.universal.agent.grok.GroqProvider
import com.universal.agent.tools.ToolCatalog
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class GroqProtocolTest {
    @Test fun usesOnlyQwenWithoutFallingBack() {
        val models = com.universal.agent.grok.GroqModels
        val qwen = com.universal.agent.grok.GroqModels.QWEN
        assertEquals(qwen, models.recommend(listOf("openai/gpt-oss-20b", qwen)))
        assertEquals(listOf(qwen), models.toolModels)
        assertThrows(IllegalStateException::class.java) { models.recommend(listOf("openai/gpt-oss-20b", "openai/gpt-oss-120b")) }
    }
    private val tool get()=ToolCatalog.all.first{it.name=="get_device_info"}.function()
    @Test fun nemotronOpenRouterTransportUsesOnlyTheFreeModel()=runBlocking {
        val server=MockWebServer()
        server.start()
        try {
            val model=com.universal.agent.grok.OpenRouterNemotron.MODEL
            server.enqueue(MockResponse().setBody("""{"choices":[{"finish_reason":"tool_calls","message":{"role":"assistant","tool_calls":[{"id":"call_1","type":"function","function":{"name":"get_device_info","arguments":"{}"}}]}}]}"""))
            val provider=GroqProvider("sk-or-v1-test-placeholder",model,
                baseUrl=server.url("/api/v1").toString().trimEnd('/'),openRouter=true)
            val response=provider.respond(JSONArray().put(JSONObject().put("role","user").put("content","Synthetic test only")),
                JSONArray().put(tool),"Return one harmless function call.",JSONObject().put("type","function").put("name","get_device_info"))
            val request=server.takeRequest()
            val body=JSONObject(request.body.readUtf8())
            assertEquals("/api/v1/chat/completions",request.path)
            assertEquals("nvidia/nemotron-3.5-super-vl:free",body.getString("model"))
            assertFalse(body.getJSONObject("provider").getBoolean("require_parameters"))
            assertFalse(body.getJSONObject("provider").getBoolean("allow_fallbacks"))
            assertFalse(body.has("parallel_tool_calls"))
            assertTrue(body.has("max_tokens"))
            assertFalse(body.has("reasoning_effort"))
            assertEquals("get_device_info",response.getJSONArray("output").getJSONObject(0).getString("name"))
        } finally { server.shutdown() }
    }
    @Test fun typhoonUsesNativeToolsAndDoesNotSendGroqParameters()=runBlocking {
        val server=MockWebServer()
        server.start()
        try {
            val model=com.universal.agent.grok.TyphoonCloud.MODEL
            server.enqueue(MockResponse().setBody("""{"choices":[{"finish_reason":"tool_calls","message":{"role":"assistant","tool_calls":[{"id":"call_1","type":"function","function":{"name":"get_device_info","arguments":"{}"}}]}}]}"""))
            val provider=GroqProvider("typhoon-test-placeholder",model,
                baseUrl=server.url("/v1").toString().trimEnd('/'),typhoon=true)
            val response=provider.respond(JSONArray().put(JSONObject().put("role","user").put("content","Synthetic test only")),
                JSONArray().put(tool),"Return one harmless function call.",JSONObject().put("type","function").put("name","get_device_info"))
            val request=server.takeRequest()
            val body=JSONObject(request.body.readUtf8())
            assertEquals("/v1/chat/completions",request.path)
            assertEquals("Bearer typhoon-test-placeholder",request.getHeader("Authorization"))
            assertEquals("typhoon-v2.5-30b-a3b-instruct",body.getString("model"))
            assertEquals(1,body.getJSONArray("tools").length())
            assertTrue(body.has("max_tokens"))
            for (field in listOf("max_completion_tokens","reasoning_effort","parallel_tool_calls","provider","response_format")) {
                assertFalse(field,body.has(field))
            }
            assertEquals("get_device_info",response.getJSONArray("output").getJSONObject(0).getString("name"))
        } finally { server.shutdown() }
    }

    @Test fun typhoonDoesNotAcceptOtherProviderKeysOrImages() {
        val typhoon=com.universal.agent.grok.TyphoonCloud
        assertFalse(typhoon.acceptsKey("sk-or-v1-test"))
        assertFalse(typhoon.acceptsKey("gsk_test"))
        assertFalse(typhoon.acceptsKey("typhoon test"))
        assertTrue(typhoon.acceptsKey("typhoon-test-placeholder"))
        val imageBody=JSONObject("""{"messages":[{"role":"user","content":[{"type":"image_url","image_url":{"url":"data:image/png;base64,AA=="}}]}]}""").put("model",typhoon.MODEL)
        assertThrows(IllegalStateException::class.java) { typhoon.request(imageBody) }
    }

    @Test fun usesGroqEndpointAndChatToolSchema()=runBlocking {
        val server=MockWebServer();server.start()
        try {
            server.enqueue(MockResponse().setBody("""{"choices":[{"finish_reason":"tool_calls","message":{"role":"assistant","content":null,"tool_calls":[{"id":"call_1","type":"function","function":{"name":"get_device_info","arguments":"{}"}}]}}]}"""))
            val provider=GroqProvider("gsk_test_not_real","llama-3.1-8b-instant",baseUrl=server.url("/openai/v1").toString().trimEnd('/'))
            val result=provider.respond(JSONArray().put(JSONObject().put("role","user").put("content","test")),JSONArray().put(tool),"instructions",JSONObject().put("type","function").put("name","get_device_info"))
            val request=server.takeRequest();val body=JSONObject(request.body.readUtf8())
            assertEquals("/openai/v1/chat/completions",request.path)
            assertFalse(body.has("input"));assertFalse(body.has("store"));assertFalse(body.has("instructions"))
            assertEquals("system",body.getJSONArray("messages").getJSONObject(0).getString("role"))
            assertEquals("get_device_info",body.getJSONArray("tools").getJSONObject(0).getJSONObject("function").getString("name"))
            assertEquals("get_device_info",body.getJSONObject("tool_choice").getJSONObject("function").getString("name"))
            assertEquals("call_1",result.getJSONArray("output").getJSONObject(0).getString("call_id"))
        } finally {server.shutdown()}
    }
    @Test fun translatesToolResultsAndImages() {
        val input=JSONArray().put(JSONObject().put("role","user").put("content","goal"))
            .put(JSONObject().put("type","function_call").put("call_id","c1").put("name","get_screen").put("arguments","{}"))
            .put(JSONObject().put("type","function_call_output").put("call_id","c1").put("output","{\"ok\":true}"))
            .put(JSONObject().put("role","user").put("content",JSONArray().put(JSONObject().put("type","input_image").put("image_url","data:image/jpeg;base64,dGVzdA=="))))
        val messages=GroqProtocol.messages(input,"system")
        assertEquals("c1",messages.getJSONObject(2).getJSONArray("tool_calls").getJSONObject(0).getString("id"))
        assertEquals("tool",messages.getJSONObject(3).getString("role"));assertEquals("c1",messages.getJSONObject(3).getString("tool_call_id"))
        assertEquals("data:image/jpeg;base64,dGVzdA==",messages.getJSONObject(4).getJSONArray("content").getJSONObject(0).getJSONObject("image_url").getString("url"))
    }
    @Test fun trimsHistoryWithoutOrphanedToolResults() {
        val input=JSONArray().put(JSONObject().put("role","user").put("content","goal"))
        repeat(8){i ->input.put(JSONObject().put("type","function_call").put("call_id","c$i").put("name","press_back").put("arguments","{}"));input.put(JSONObject().put("type","function_call_output").put("call_id","c$i").put("output","ok"))}
        val messages=GroqProtocol.messages(input,"")
        assertEquals(6,messages.length());assertEquals("goal",messages.getJSONObject(1).getString("content"))
        assertEquals("c6",messages.getJSONObject(2).getJSONArray("tool_calls").getJSONObject(0).getString("id"))
        for(i in listOf(2,4)) assertEquals(messages.getJSONObject(i).getJSONArray("tool_calls").getJSONObject(0).getString("id"),messages.getJSONObject(i+1).getString("tool_call_id"))
    }
    @Test fun compactsLargeUiAndKeepsDynamicIds() {
        val nodes=JSONArray();repeat(100){i->nodes.put(JSONObject().put("id","0.$i").put("text","x".repeat(200)).put("description","desc").put("bounds",JSONArray(listOf(1,2,3,4))).put("clickable",true))}
        val screen=JSONObject().put("package","test").put("width",100).put("height",200).put("nodes",nodes)
        val compact=GroqProtocol.compactScreen(screen)
        assertEquals(50,compact.getJSONArray("rows").length());assertTrue(compact.getBoolean("truncated"));assertEquals("0.0",compact.getJSONArray("rows").getJSONArray(0).getString(0));assertTrue(compact.toString().length<screen.toString().length)
    }
    @Test fun rejectsWrongProviderBeforeAnyRequest()=runBlocking {
        val server=MockWebServer();server.start()
        try {
            val provider=GroqProvider("xai-test","llama-3.1-8b-instant",baseUrl=server.url("/v1").toString().trimEnd('/'))
            try{provider.respond(JSONArray(),JSONArray(),"");fail("must reject")}catch(e:IllegalArgumentException){assertTrue(e.message.orEmpty().contains("xAI"))}
            assertEquals(0,server.requestCount)
        }finally{server.shutdown()}
    }
    @Test fun compactRowsKeepRealTargetsAndOnlyIncludeDistinctOptionalData() {
        val nodes=JSONArray().put(JSONObject().put("id","ocr.claim.0").put("text","Claim").put("source","ocr")
            .put("actionId","ocr.claim.0").put("bounds",JSONArray(listOf(10,20,40,60))))
            .put(JSONObject().put("id","0.1").put("text","").put("description","Open menu").put("viewId","app:id/menu")
                .put("actionId","0").put("bounds",JSONArray(listOf(1,2,3,4))))
        val rows=GroqProtocol.compactScreen(JSONObject().put("package","test").put("width",100).put("height",200).put("nodes",nodes)).getJSONArray("rows")
        assertEquals(4,rows.getJSONArray(0).length())
        assertEquals("ocr.claim.0",rows.getJSONArray(0).getString(0))
        assertEquals(10,rows.getJSONArray(0).getJSONArray(2).getInt(0))
        assertTrue(rows.getJSONArray(0).getString(3).contains("o"))
        val extras=rows.getJSONArray(1).getJSONObject(4)
        assertEquals("Open menu",extras.getString("d"));assertEquals("menu",extras.getString("v"));assertEquals("0",extras.getString("a"))
    }
    @Test fun safelyReportsGroq400And429WithoutRawServerBody() {
        val error=GroqProvider.errorMessage(400,"""{"error":{"code":"tool_use_failed","message":"secret-key-should-not-appear"}}""")
        assertTrue(error.contains("400"));assertTrue(error.contains("tool_use_failed"));assertFalse(error.contains("secret-key"))
        assertTrue(GroqProvider.errorMessage(429,"{}").contains("without retrying"))
    }
    @Test fun malformedGenerationIsNotExecutedOrRetriedByTransport()=runBlocking {
        val server=MockWebServer();server.start()
        server.enqueue(okhttp3.mockwebserver.MockResponse().setResponseCode(400).setBody("""{"error":{"code":"tool_use_failed","message":"Invalid args gsk_fakecredential","failed_generation":"untrusted generation"}}"""))
        try {
            val provider=GroqProvider("test","protocol-recovery-test",baseUrl=server.url("/v1").toString().trimEnd('/'))
            try {provider.respond(JSONArray(),JSONArray(),"");fail("Rejected generation must not normalize")} catch(_:com.universal.agent.grok.GroqToolCallException) { }
            assertEquals(1,server.requestCount)
            val detail=com.universal.agent.core.AgentState.debugProviderError.value
            assertFalse(detail.contains("gsk_fakecredential"));assertTrue(detail.contains("[redacted]"))
            assertFalse(detail.contains("untrusted generation"))
            server.enqueue(okhttp3.mockwebserver.MockResponse().setResponseCode(400).setBody("""{"error":{"code":"json_validate_failed","message":"Failed to validate JSON","failed_generation":"must never execute"}}"""))
            try {provider.respond(JSONArray(),JSONArray(),"");fail("Rejected schema must not normalize")} catch(_:com.universal.agent.grok.GroqToolCallException) { }
            assertEquals(2,server.requestCount)
            assertFalse(com.universal.agent.core.AgentState.debugProviderError.value.contains("must never execute"))
        } finally {server.shutdown()}
    }
    @Test fun limitedResponseIsNotSuccess() {assertThrows(IllegalStateException::class.java){GroqProtocol.normalize(JSONObject("""{"choices":[{"finish_reason":"length","message":{"content":"incomplete"}}]}"""))}}
    @Test fun reasoningOnlyResponseIsNotCompletedOrExecuted() {
        assertThrows(IllegalStateException::class.java) { GroqProtocol.normalize(JSONObject("""{"choices":[{"finish_reason":"stop","message":{"content":null,"reasoning":"not visible output"}}]}""")) }
    }
}
