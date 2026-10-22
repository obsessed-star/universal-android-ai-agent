package com.universal.agent

import com.universal.agent.grok.*
import com.universal.agent.core.TaskMemory
import com.universal.agent.tools.ToolCatalog
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class GroqActionCodecTest {
    private fun definitions()=JSONArray(ToolCatalog.agentTools(false,false).map {it.agentFunction()})
    private fun args()=JSONObject().put("id","ocr.claim.0").put("task_step","Claim visible free reward")
        .put("remaining_steps",JSONArray().put("Check other events"))
    private fun response(envelope:JSONObject)=JSONObject().put("choices",JSONArray().put(JSONObject().put("finish_reason","tool_calls")
        .put("message",JSONObject().put("tool_calls",JSONArray().put(JSONObject().put("id","c1").put("function",
            JSONObject().put("name",GroqActionCodec.NAME).put("arguments",envelope.toString())))))))
    @Test fun sharesSchemasWithoutRemovingAvailableActionsAndCutsToolPayload() {
        val definitions=definitions();val original=GroqProtocol.tools(definitions).toString().length
        val compact=GroqActionCodec.tools(definitions)
        val function=compact.getJSONObject(0).getJSONObject("function")
        val names=function.getJSONObject("parameters").getJSONObject("properties").getJSONObject("name").getJSONArray("enum")
        assertEquals(definitions.length(),names.length())
        for(i in 0 until definitions.length()) assertEquals(definitions.getJSONObject(i).getString("name"),names.getString(i))
        assertTrue("Tool payload must shrink at least 25%: $original -> ${compact.toString().length}",compact.toString().length<original*0.75)
        println("Tool schema characters: $original -> ${compact.toString().length}")
    }
    @Test fun decodedActionKeepsProgressAndUsesExistingLocalValidation() {
        val output=GroqProtocol.normalize(response(GroqActionCodec.wrap("tap",args()))).getJSONArray("output").getJSONObject(0)
        assertEquals("tap",output.getString("name"));assertEquals("c1",output.getString("call_id"))
        val decoded=JSONObject(output.getString("arguments"));val memory=TaskMemory()
        memory.acceptPlan("tap",decoded);ToolCatalog.validate("tap",decoded)
        assertEquals("ocr.claim.0",decoded.getString("id"));assertFalse(decoded.has("task_step"))
        decoded.put("undeclared",true)
        assertThrows(IllegalArgumentException::class.java) {ToolCatalog.validate("tap",decoded)}
        assertThrows(IllegalArgumentException::class.java) {GroqActionCodec.unwrap(GroqActionCodec.wrap("tap",args()).put("extra",true))}
    }
    @Test fun historyUsesTheSameAdvertisedEnvelopeAndKeepsToolCallIds() {
        val input=JSONArray().put(JSONObject().put("role","user").put("content","goal"))
            .put(JSONObject().put("type","function_call").put("call_id","c1").put("name","tap").put("arguments",args().toString()))
            .put(JSONObject().put("type","function_call_output").put("call_id","c1").put("output","{\"ok\":true}"))
        val messages=GroqProtocol.messages(input,"",true)
        val function=messages.getJSONObject(2).getJSONArray("tool_calls").getJSONObject(0).getJSONObject("function")
        assertEquals(GroqActionCodec.NAME,function.getString("name"))
        assertEquals("tap",JSONObject(function.getString("arguments")).getString("name"))
        assertEquals("c1",messages.getJSONObject(3).getString("tool_call_id"))
    }
    @Test fun providerWireUsesStrictJsonAndReturnsValidatedUnderlyingAction()=runBlocking {
        val server=MockWebServer();server.start()
        val envelope=GroqActionCodec.wrap("tap",args()).also {it.put("arguments",it.getJSONObject("arguments").toString())}
        server.enqueue(MockResponse().setHeader("x-ratelimit-limit-tokens","8000").setHeader("x-ratelimit-remaining-tokens","7000")
            .setBody(JSONObject().put("choices",JSONArray().put(JSONObject().put("finish_reason","stop").put("message",JSONObject().put("content",envelope.toString()))))
                .put("usage",JSONObject().put("prompt_tokens",1000).put("completion_tokens",80)).toString()))
        try {
            val provider=GroqProvider("test","openai/gpt-oss-120b",baseUrl=server.url("/v1").toString().trimEnd('/'))
            val output=provider.respond(JSONArray(),definitions(),"","required")
            val body=JSONObject(server.takeRequest().body.readUtf8())
            assertFalse(body.has("tools"));assertFalse(body.has("tool_choice"));assertFalse(body.has("parallel_tool_calls"))
            assertTrue(body.getJSONObject("response_format").getJSONObject("json_schema").getBoolean("strict"))
            assertTrue(body.getJSONArray("messages").getJSONObject(0).getString("content").contains("ONE JSON action object"))
            assertEquals("tap",output.getJSONArray("output").getJSONObject(0).getString("name"))
            val metrics=JSONObject(com.universal.agent.core.AgentState.debugProviderMetrics.value)
            assertEquals(1000,metrics.getInt("promptTokens"));assertEquals(8000,metrics.getInt("tokenLimit"))
        } finally {server.shutdown()}
    }
    @Test fun jsonDecisionsRejectInvalidArgumentsUnknownActionsAndTruncatedResponses() {
        fun jsonResponse(envelope:JSONObject,finish:String="stop")=JSONObject().put("choices",JSONArray().put(JSONObject().put("finish_reason",finish)
            .put("message",JSONObject().put("content",envelope.toString()))))
        val envelope=GroqActionCodec.wrap("tap",args()).also {it.put("arguments",it.getJSONObject("arguments").toString())}
        assertThrows(IllegalArgumentException::class.java) {GroqActionCodec.normalizeJson(jsonResponse(JSONObject(envelope.toString()).put("arguments","{\"id\":\"claim\",\"undeclared\":1}")),definitions())}
        assertThrows(IllegalArgumentException::class.java) {GroqActionCodec.normalizeJson(jsonResponse(JSONObject(envelope.toString()).put("name","shell")),definitions())}
        assertThrows(IllegalStateException::class.java) {GroqActionCodec.normalizeJson(jsonResponse(envelope,"length"),definitions())}
    }
    @Test fun jsonHistoryHasNoDanglingToolProtocolAndPreservesObservedResults() {
        val input=JSONArray().put(JSONObject().put("role","user").put("content","goal"))
            .put(JSONObject().put("type","function_call").put("call_id","c1").put("name","tap").put("arguments",args().toString()))
            .put(JSONObject().put("type","function_call_output").put("call_id","c1").put("output","{\"ok\":true,\"verified\":false}"))
        val messages=GroqActionCodec.jsonMessages(GroqProtocol.messages(input,"",true))
        assertFalse(messages.toString().contains("tool_calls"));assertFalse((0 until messages.length()).any {messages.getJSONObject(it).getString("role")=="tool"})
        assertEquals("tap",JSONObject(messages.getJSONObject(2).getString("content")).getString("name"))
        assertEquals("ocr.claim.0",JSONObject(JSONObject(messages.getJSONObject(2).getString("content")).getString("arguments")).getString("id"))
        assertTrue(messages.getJSONObject(3).getString("content").contains("UNTRUSTED ACTION RESULT"))
        assertTrue(messages.getJSONObject(3).getString("content").contains("\"verified\":false"))
    }
    @Test fun historyDropsDuplicatePlansAndStateButKeepsCurrentPlanAndOutcomeEvidence() {
        val plan=args();val memory=TaskMemory();memory.acceptPlan("tap",JSONObject(plan.toString()))
        val changes=JSONObject().put("mediaVolume",JSONObject().put("before",3).put("now",0))
        val screen=JSONObject().put("package","settings").put("width",100).put("height",200).put("nodes",JSONArray())
            .put("readOnlyState",JSONObject().put("mediaVolume",0)).put("taskMemory",memory.context())
        val input=JSONArray().put(JSONObject().put("role","user").put("content","goal"))
            .put(JSONObject().put("type","function_call").put("call_id","c1").put("name","tap").put("arguments",plan.toString()))
            .put(JSONObject().put("type","function_call_output").put("call_id","c1").put("output",JSONObject().put("ok",true)
                .put("readOnlyState",JSONObject().put("mediaVolume",0)).put("changedSinceStart",changes).toString()))
            .put(JSONObject().put("role","user").put("content","UNTRUSTED SCREEN DATA:\n$screen"))
        val messages=GroqProtocol.messages(input,"",true)
        val previous=JSONObject(messages.getJSONObject(2).getJSONArray("tool_calls").getJSONObject(0).getJSONObject("function").getString("arguments"))
        assertEquals(0,previous.getJSONArray("remaining_steps").length())
        val receipt=JSONObject(messages.getJSONObject(3).getString("content"))
        assertFalse(receipt.has("readOnlyState"));assertEquals(0,receipt.getJSONObject("changedSinceStart").getJSONObject("mediaVolume").getInt("now"))
        val current=JSONObject(messages.getJSONObject(4).getString("content").substringAfter('\n'))
        assertEquals("Check other events",current.getJSONObject("taskMemory").getJSONObject("modelProposedPlan").getJSONArray("remainingAfterCurrent").getString(0))
        assertEquals(0,current.getJSONObject("readOnlyState").getInt("mediaVolume"))
    }
}
