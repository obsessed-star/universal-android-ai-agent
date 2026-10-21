package com.universal.agent

import com.universal.agent.grok.GrokProvider
import com.universal.agent.tools.ToolCatalog
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ProtocolTest {
    @Test fun sentImagesAreNotRepeatedInLaterRequests() {
        val history=JSONArray().put(JSONObject().put("role","user").put("content","goal"))
            .put(JSONObject().put("role","user").put("content",JSONArray().put(JSONObject().put("type","input_image").put("image_url","data:test"))))
            .put(JSONObject().put("type","function_call_output").put("call_id","c1").put("output","ok"))
        com.universal.agent.grok.ResponsesHistory.dropSentImages(history)
        assertEquals(2,history.length());assertEquals("goal",history.getJSONObject(0).getString("content"));assertEquals("c1",history.getJSONObject(1).getString("call_id"))
    }
    @Test fun rejectsUnknownTool() { assertThrows(IllegalStateException::class.java) {ToolCatalog.validate("shell",JSONObject())} }
    @Test fun rejectsUnknownParameter() { assertThrows(IllegalArgumentException::class.java) {ToolCatalog.validate("press_home",JSONObject().put("command","rm"))} }
    @Test fun rejectsMissingParameter() { assertThrows(IllegalArgumentException::class.java) {ToolCatalog.validate("type_text",JSONObject().put("id","0.1"))} }
    @Test fun rejectsWrongType() { assertThrows(IllegalArgumentException::class.java) {ToolCatalog.validate("tap",JSONObject().put("x","1").put("y",2))} }
    @Test fun rejectsTapWithoutTarget() { assertThrows(IllegalArgumentException::class.java) {ToolCatalog.validate("tap",JSONObject())} }
    @Test fun acceptsDynamicElement() {ToolCatalog.validate("tap",JSONObject().put("id","0.2.1"))}
    @Test fun rejectsOversizedContent() {assertThrows(IllegalArgumentException::class.java){ToolCatalog.validate("type_text",JSONObject().put("id","0").put("text","x".repeat(16001)))}}
    @Test fun catalogHasUniqueNamesAndCorrectSchemas() {
        assertEquals(ToolCatalog.all.size,ToolCatalog.all.map{it.name}.toSet().size)
        for(def in ToolCatalog.all){assertEquals("object",def.schema().getString("type"));assertFalse(def.schema().getBoolean("additionalProperties"));assertEquals(def.name,def.function().getString("name"));assertTrue(def.mcp().has("inputSchema"))}
    }
    @Test fun quotaErrorsAreExplicitAndDoNotClaimFreeUsage() { assertTrue(GrokProvider.errorMessage(402).contains("durdu"));assertTrue(GrokProvider.errorMessage(429).contains("Otomatik tekrar yapılmadı")) }
    @Test fun responsesProtocolAndToolContinuation() = runBlocking {
        val server=MockWebServer();server.start()
        try {
            server.enqueue(MockResponse().setBody("""{"status":"completed","output":[{"type":"function_call","name":"open_settings","arguments":"{\"section\":\"general\"}","call_id":"c1"}]}"""))
            server.enqueue(MockResponse().setBody("""{"status":"completed","output":[]}"""))
            var counted=0
            val provider=GrokProvider("test-only-not-a-real-key","test-model",{counted++},server.url("/v1").toString().trimEnd('/'))
            val input=JSONArray().put(JSONObject().put("role","user").put("content","Open settings"))
            val tools=JSONArray(ToolCatalog.all.map{it.function()})
            val response=provider.respond(input,tools,"instructions")
            val first=server.takeRequest();val body=JSONObject(first.body.readUtf8())
            assertEquals("/v1/responses",first.path);assertEquals("Bearer test-only-not-a-real-key",first.getHeader("Authorization"))
            assertFalse(body.getBoolean("store"));assertFalse(body.getBoolean("parallel_tool_calls"));assertEquals("test-model",body.getString("model"))
            val call=response.getJSONArray("output").getJSONObject(0)
            input.put(call).put(JSONObject().put("type","function_call_output").put("call_id",call.getString("call_id")).put("output","{\"ok\":true}"))
            provider.respond(input,tools,"instructions")
            assertEquals("c1",JSONObject(server.takeRequest().body.readUtf8()).getJSONArray("input").getJSONObject(2).getString("call_id"));assertEquals(2,counted)
        } finally {server.shutdown()}
    }
    @Test fun unauthorizedStopsWithoutRetryOrEchoingServerSecrets() = runBlocking {
        val server=MockWebServer();server.start()
        try {
            server.enqueue(MockResponse().setResponseCode(401).setBody("sensitive-server-message"))
            val provider=GrokProvider("test", "test",baseUrl=server.url("/v1").toString().trimEnd('/'))
            try {provider.respond(JSONArray(),JSONArray(),"");fail("must throw")}catch(e:Exception){assertTrue(e.message.orEmpty().contains("401"));assertFalse(e.message.orEmpty().contains("sensitive-server-message"))}
            assertEquals(1,server.requestCount)
        } finally {server.shutdown()}
    }
    @Test fun droppedConnectionStopsWithoutRetry() = runBlocking {
        val server=MockWebServer();server.start()
        try {
            server.enqueue(MockResponse().setSocketPolicy(okhttp3.mockwebserver.SocketPolicy.DISCONNECT_AT_START))
            val provider=GrokProvider("test","test",baseUrl=server.url("/v1").toString().trimEnd('/'))
            try{provider.respond(JSONArray(),JSONArray(),"");fail("must stop")}catch(e:java.io.IOException){assertTrue(e.message.orEmpty().contains("İşlem durdu"))}
            assertEquals(1,server.requestCount)
        }finally{server.shutdown()}
    }
    @Test fun exhaustedLocalRequestLimitPreventsNetworkCall()=runBlocking {
        val server=MockWebServer();server.start()
        try {
            val provider=GrokProvider("test","test",{error("local request limit")},server.url("/v1").toString().trimEnd('/'))
            try{provider.respond(JSONArray(),JSONArray(),"");fail("must stop")}catch(e:IllegalStateException){assertEquals("local request limit",e.message)}
            assertEquals(0,server.requestCount)
        }finally{server.shutdown()}
    }
}
