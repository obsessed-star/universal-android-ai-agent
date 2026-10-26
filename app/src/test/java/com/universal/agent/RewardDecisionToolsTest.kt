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

class RewardDecisionToolsTest {
    private fun tools(reward:Boolean=true)=JSONArray(ToolCatalog.agentTools(true,true,rewardAudit=reward).map {it.agentFunction()})
    private fun screen(id:String="fresh")=JSONObject().put("package","game").put("width",100).put("height",200).put("nodes",JSONArray()
        .put(JSONObject().put("id",id).put("text","Görevler"))
        .put(JSONObject().put("id","disabled").put("text","Claim All").put("enabled",false))
        .put(JSONObject().put("id","forbidden").put("text","Gift").put("excludedFromRewardScope",true))
        .put(JSONObject().put("id","private").put("text","secret").put("editable",true))).also {s->val nodes=s.getJSONArray("nodes");for(i in 0 until nodes.length()) nodes.getJSONObject(i).put("bounds",JSONArray(listOf(0,i*40,90,i*40+30)))}
    private fun input(s:JSONObject=screen())=JSONArray().put(JSONObject().put("role","user").put("content","UNTRUSTED SCREEN DATA:\n$s"))
    private fun definition(ts:JSONArray,name:String)=(0 until ts.length()).map {ts.getJSONObject(it)}.single {it.getString("name")==name}
    private fun progress()=JSONObject().put("task_step","Open tasks").put("remaining_steps",JSONArray().put("Other events"))
    @Test fun ineffectiveTapIsRemovedButReadOnlyInspectionAndOtherNavigationRemain() {
        val s=screen().put("ineffectiveTapIds",JSONArray().put("fresh"))
        val data=input(s).put(JSONObject().put("currentVisualTargets",JSONArray()
            .put(JSONObject().put("id","visual.same").put("label","Görevler").put("state","available"))
            .put(JSONObject().put("id","visual.other").put("label","Back").put("state","available"))))
        val prepared=RewardDecisionTools.prepare(tools(),data)
        val taps=definition(prepared,"tap").getJSONObject("parameters").getJSONObject("properties").getJSONObject("id").getJSONArray("enum")
        assertEquals("[\"visual.other\"]",taps.toString())
        val inspection=definition(prepared,"inspect_target").getJSONObject("parameters").getJSONObject("properties").getJSONObject("id").getJSONArray("enum")
        assertTrue(inspection.toString().contains("fresh"))
        val changed=RewardDecisionTools.prepare(tools(),input())
        assertTrue(definition(changed,"tap").toString().contains("fresh"))
    }
    @Test fun rewardCatalogRemovesUnrelatedToolsCoordinatesAndUnavailableTargets() {
        val source=tools();val prepared=RewardDecisionTools.prepare(source,input())
        assertTrue(prepared.length()<source.length())
        assertFalse((0 until prepared.length()).any {prepared.getJSONObject(it).getString("name")=="type_text"})
        val tap=definition(prepared,"tap").getJSONObject("parameters")
        assertFalse(tap.getJSONObject("properties").has("x"));assertFalse(tap.getJSONObject("properties").has("y"))
        assertEquals("[\"fresh\"]",tap.getJSONObject("properties").getJSONObject("id").getJSONArray("enum").toString())
        assertTrue(definition(source,"tap").getJSONObject("parameters").getJSONObject("properties").has("x"))
    }
    @Test fun staleVisionCannotReenterTheNewScreenCatalog() {
        val old=JSONObject().put("currentVisualTargets",JSONArray().put(JSONObject().put("id","visual.old").put("state","available")))
        val data=JSONArray().put(old).put(input().getJSONObject(0)).put(JSONObject().put("currentVisualTargets",JSONArray()
            .put(JSONObject().put("id","visual.now").put("state","available"))
            .put(JSONObject().put("id","visual.claimed").put("state","claimed"))))
        val spec=definition(RewardDecisionTools.prepare(tools(),data),"tap").getJSONObject("parameters").getJSONObject("properties").getJSONObject("id").toString()
        assertTrue(spec.contains("visual.now"));assertFalse(spec.contains("visual.old"));assertFalse(spec.contains("visual.claimed"))
    }
    @Test fun localValidationRejectsStaleIdsAndCoordinateOnlyTapEvenIfProviderIgnoresEnums() {
        val prepared=RewardDecisionTools.prepare(tools(),input())
        RewardDecisionTools.validateSelection(prepared,"tap",progress().put("id","fresh"))
        assertThrows(IllegalArgumentException::class.java) {RewardDecisionTools.validateSelection(prepared,"tap",progress().put("id","old"))}
        assertThrows(IllegalArgumentException::class.java) {RewardDecisionTools.validateSelection(prepared,"tap",progress().put("x",10).put("y",20))}
        assertThrows(IllegalArgumentException::class.java) {RewardDecisionTools.validateSelection(prepared,"audit_reward_area",progress()
            .put("area","Görevler").put("status","pending").put("evidence_ids",JSONArray().put("old")))}
    }
    @Test fun strictParameterlessActionsUseNullRatherThanAnEmptyPropertiesObject() {
        val defs=RewardDecisionTools.prepare(tools(),input())
        val variants=GroqActionCodec.responseFormat(defs,true).getJSONObject("json_schema").getJSONObject("schema")
            .getJSONObject("properties").getJSONObject("action").getJSONArray("anyOf")
        val back=(0 until variants.length()).map {variants.getJSONObject(it).getJSONObject("properties")}
            .single {it.getJSONObject("name").getJSONArray("enum").getString(0)=="press_back"}
        assertEquals("null",back.getJSONObject("arguments").getString("type"))
        val envelope=progress().put("action",JSONObject().put("name","press_back").put("arguments",JSONObject.NULL))
        val response=JSONObject().put("choices",JSONArray().put(JSONObject().put("finish_reason","stop").put("message",JSONObject().put("content",envelope.toString()))))
        assertEquals("press_back",GroqActionCodec.normalizeJson(response,defs,true).getJSONArray("output").getJSONObject(0).getString("name"))
    }
    @Test fun nonRewardTasksKeepTheirExistingToolProtocol() {
        val original=tools(false)
        assertSame(original,RewardDecisionTools.prepare(original,input()))
    }
    private fun nativeReply(name:String,args:JSONObject)=JSONObject().put("choices",JSONArray().put(JSONObject().put("finish_reason","tool_calls")
        .put("message",JSONObject().put("tool_calls",JSONArray().put(JSONObject().put("id","c1").put("type","function")
            .put("function",JSONObject().put("name",name).put("arguments",args.toString())))))))
    @Test fun nativeAuditCanOmitUnusedOptionalFieldButRetainsFreshEvidenceValidation()=runBlocking {
        val server=MockWebServer();server.start()
        val args=progress().put("area","Görevler").put("status","pending").put("evidence_ids",JSONArray().put("fresh"))
        server.enqueue(MockResponse().setBody(nativeReply("audit_reward_area",args).toString()))
        server.enqueue(MockResponse().setBody(nativeReply("audit_reward_area",JSONObject(args.toString()).put("evidence_ids",JSONArray().put("stale"))).toString()))
        try {
            val provider=GroqProvider("test","openai/gpt-oss-20b",baseUrl=server.url("/v1").toString().trimEnd('/'))
            val result=provider.respond(input(),tools(),"","required")
            assertEquals("audit_reward_area",result.getJSONArray("output").getJSONObject(0).getString("name"))
            assertThrows(GroqToolCallException::class.java) {runBlocking {provider.respond(input(),tools(),"","required")}}
            assertEquals(2,server.requestCount)
        } finally {server.shutdown()}
    }
    @Test fun plannerWireUsesNativeTypedToolsAndFreshEnumsWithoutCustomActionEnvelope()=runBlocking {
        val server=MockWebServer();server.start()
        server.enqueue(MockResponse().setBody(nativeReply("tap",progress().put("id","fresh")).toString()))
        try {
            val result=GroqProvider("test","openai/gpt-oss-120b",baseUrl=server.url("/v1").toString().trimEnd('/')).respond(input(),tools(),"","required")
            assertEquals("fresh",JSONObject(result.getJSONArray("output").getJSONObject(0).getString("arguments")).getString("id"))
            val request=JSONObject(server.takeRequest().body.readUtf8())
            assertFalse(request.has("response_format"));assertTrue(request.has("tools"))
            assertEquals("required",request.getString("tool_choice"));assertFalse(request.getBoolean("parallel_tool_calls"))
            val functions=request.getJSONArray("tools")
            val tap=(0 until functions.length()).map {functions.getJSONObject(it).getJSONObject("function")}.single {it.getString("name")=="tap"}
            val fields=tap.getJSONObject("parameters").getJSONObject("properties")
            assertEquals("[\"fresh\"]",fields.getJSONObject("id").getJSONArray("enum").toString())
            assertFalse(fields.has("x"));assertFalse(fields.has("y"))
            assertEquals("low",request.getString("reasoning_effort"));assertEquals(1500,request.getInt("max_completion_tokens"))
            assertFalse(request.toString().contains("JSON object encoded as a string"));assertEquals(1,server.requestCount)
        } finally {server.shutdown()}
    }
}
