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

class NativeRewardProtocolTest {
    @Test fun nativeAuditValidatesTheOmittedLocallyBoundAreaBeforeDecoding() {
        val original=RewardDecisionTools.prepare(tools(),input())
        val audit=(0 until original.length()).map {original.getJSONObject(it)}.single {it.getString("name")=="audit_reward_area"}
        audit.getJSONObject("parameters").getJSONObject("properties").getJSONObject("area").put("enum",JSONArray().put("Actual event"))
        val wire=RewardWireIds(original,bindSingleArea=true)
        val args=JSONObject().put("status","conditional").put("evidence_ids",JSONArray().put("current_content"))
            .put("task_step","Assess").put("remaining_steps",JSONArray())
        val normalized=NativeRewardProtocol.normalize(response("audit_reward_area",args),wire.tools,wire.boundAuditArea)
        val decoded=wire.decode(normalized)
        val result=JSONObject(decoded.getJSONArray("output").getJSONObject(0).getString("arguments"))
        assertEquals("Actual event",result.getString("area"));assertEquals("fresh",result.getJSONArray("evidence_ids").getString(0))
        assertThrows(Exception::class.java) {
            NativeRewardProtocol.normalize(response("audit_reward_area",args.put("area","invented")),wire.tools,wire.boundAuditArea)
        }
    }
    private fun input()=JSONArray().put(JSONObject().put("role","user").put("content","USER GOAL: Collect daily rewards"))
        .put(JSONObject().put("role","user").put("content","UNTRUSTED SCREEN DATA:\n"+JSONObject().put("package","game")
            .put("width",1000).put("height",600).put("nodes",JSONArray().put(JSONObject().put("id","fresh")
                .put("text","Claim free").put("bounds",JSONArray(listOf(300,300,500,350)))))))
    private fun tools()=JSONArray(ToolCatalog.agentTools(true,true,rewardAudit=true).map {it.agentFunction()})
    private fun args()=JSONObject().put("id","r0").put("task_step","Collect free").put("remaining_steps",JSONArray().put("Other menus"))
    private fun response(name:String="tap",args:JSONObject=args(),count:Int=1,finish:String="tool_calls"):JSONObject {
        val calls=JSONArray();repeat(count) {calls.put(JSONObject().put("id","call$it").put("type","function")
            .put("function",JSONObject().put("name",name).put("arguments",args.toString())))}
        return JSONObject().put("choices",JSONArray().put(JSONObject().put("finish_reason",finish)
            .put("message",JSONObject().put("content",JSONObject.NULL).put("tool_calls",calls))))
    }
    @Test fun nativeTransportDecodesOnlyFreshOfferedAliases() {
        val wire=RewardWireIds(RewardDecisionTools.prepare(tools(),input()))
        val result=wire.decode(NativeRewardProtocol.normalize(response(),wire.tools))
        assertEquals("fresh",JSONObject(result.getJSONArray("output").getJSONObject(0).getString("arguments")).getString("id"))
        for(id in listOf("old","fresh","r999")) assertThrows(IllegalArgumentException::class.java) {
            wire.decode(NativeRewardProtocol.normalize(response(args=args().put("id",id)),wire.tools))
        }
    }
    @Test fun malformedMultipleTruncatedAndUnofferedNativeCallsNeverBecomeActions() {
        val wire=RewardWireIds(RewardDecisionTools.prepare(tools(),input()))
        for(bad in listOf(response(count=0),response(count=2),response(finish="length"),response("type_text"),
            response(args=args().put("x",500)),response(args=args().put("remaining_steps",JSONArray().put(3)))))
            assertThrows(Exception::class.java) {NativeRewardProtocol.normalize(bad,wire.tools)}
        val missing=args();missing.remove("task_step")
        assertThrows(Exception::class.java) {NativeRewardProtocol.normalize(response(args=missing),wire.tools)}
    }
    @Test fun smallerPlannerActuallyUsesNativeRequiredToolsAndStillRejectsStaleOutput()=runBlocking {
        val server=MockWebServer();server.start()
        server.enqueue(MockResponse().setBody(response().toString()))
        server.enqueue(MockResponse().setBody(response(args=args().put("id","r999")).toString()))
        try {
            val provider=GroqProvider("test","openai/gpt-oss-20b",baseUrl=server.url("/v1").toString().trimEnd('/'))
            val result=provider.respond(input(),tools(),"Collect only free rewards","required")
            assertEquals("fresh",JSONObject(result.getJSONArray("output").getJSONObject(0).getString("arguments")).getString("id"))
            val sent=JSONObject(server.takeRequest().body.readUtf8())
            assertEquals("required",sent.getString("tool_choice"));assertFalse(sent.has("response_format"))
            assertFalse(sent.getBoolean("parallel_tool_calls"))
            val tap=(0 until sent.getJSONArray("tools").length()).map {sent.getJSONArray("tools").getJSONObject(it).getJSONObject("function")}
                .single {it.getString("name")=="tap"}
            assertEquals("r0",tap.getJSONObject("parameters").getJSONObject("properties").getJSONObject("id").getJSONArray("enum").getString(0))
            assertFalse(sent.getJSONArray("messages").getJSONObject(0).getString("content").contains("OUTPUT: ONE JSON"))
            assertThrows(GroqToolCallException::class.java) {runBlocking {provider.respond(input(),tools(),"Collect only free rewards","required")}}
            assertEquals(2,server.requestCount)
        } finally {server.shutdown()}
    }
}
