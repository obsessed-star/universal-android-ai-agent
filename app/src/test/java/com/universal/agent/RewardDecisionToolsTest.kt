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
    @Test fun rootCategoriesCannotBeAuditedBeforeTheyAreActuallyVisited() {
        val coverage=JSONObject().put("areas",JSONArray().put(JSONArray(listOf("game","Shop","pending"))))
        val page=screen().put("taskMemory",JSONObject().put("rewardCoverage",coverage))
        val pending=RewardDecisionTools.prepare(tools(),input(page))
        assertFalse((0 until pending.length()).any {pending.getJSONObject(it).getString("name")=="audit_reward_area"})
        coverage.getJSONArray("areas").getJSONArray(0).put(2,"conditional")
        val closed=definition(RewardDecisionTools.prepare(tools(),input(page)),"audit_reward_area")
        assertEquals("[\"catalog\"]",closed.getJSONObject("parameters").getJSONObject("properties").getJSONObject("status").getJSONArray("enum").toString())
    }
    @Test fun completedFrontierOffersOnlyCatalogClosureAndNeverRepeatsAnAreaAudit() {
        val coverage=JSONObject().put("areas",JSONArray().put(JSONArray(listOf("game","Event","conditional"))))
            .put("lastSelectedArea","Event").put("currentAreaAlreadyAudited",true)
        val page=screen().put("taskMemory",JSONObject().put("rewardCoverage",coverage))
        val prepared=RewardDecisionTools.prepare(tools(),input(page))
        val statuses=definition(prepared,"audit_reward_area").getJSONObject("parameters").getJSONObject("properties")
            .getJSONObject("status").getJSONArray("enum")
        assertEquals("[\"catalog\"]",statuses.toString())
        assertThrows(IllegalArgumentException::class.java) {RewardDecisionTools.validateSelection(prepared,"audit_reward_area",
            progress().put("area","Event").put("status","conditional").put("evidence_ids",JSONArray().put("fresh")))}
        coverage.put("catalogAudited",true)
        val next=RewardDecisionTools.prepare(tools(),input(page))
        assertFalse((0 until next.length()).any {next.getJSONObject(it).getString("name")=="audit_reward_area"})
    }
    @Test fun emptyGameSurfaceAndPunctuationCannotOfferCoverageAudit() {
        val page=JSONObject().put("package","game").put("nodes",JSONArray()
            .put(JSONObject().put("id","surface").put("description","Game view"))
            .put(JSONObject().put("id","noise").put("text",")")))
        val prepared=RewardDecisionTools.prepare(tools(),input(page))
        assertFalse((0 until prepared.length()).any {prepared.getJSONObject(it).getString("name")=="audit_reward_area"})
    }
    @Test fun incompleteFinishCannotAbandonOtherKnownPendingAreas() {
        val coverage=JSONObject().put("areas",JSONArray().put(JSONArray(listOf("game","Event","pending"))))
        val s=screen().put("taskMemory",JSONObject().put("rewardCoverage",coverage))
        fun offered(name:String)=RewardDecisionTools.prepare(tools(),input(s)).let {ts->(0 until ts.length()).any {ts.getJSONObject(it).getString("name")==name}}
        assertFalse(offered("finish_task"));assertFalse(offered("stop_task"))
        coverage.getJSONArray("areas").getJSONArray(0).put(2,"blocked")
        assertTrue(offered("finish_task"))
    }
    private fun tools(reward:Boolean=true)=JSONArray(ToolCatalog.agentTools(true,true,rewardAudit=reward).map {it.agentFunction()})
    private fun screen(id:String="fresh")=JSONObject().put("package","game").put("width",100).put("height",200).put("nodes",JSONArray()
        .put(JSONObject().put("id",id).put("text","Görevler"))
        .put(JSONObject().put("id","disabled").put("text","Claim All").put("enabled",false))
        .put(JSONObject().put("id","forbidden").put("text","Gift").put("excludedFromRewardScope",true))
        .put(JSONObject().put("id","private").put("text","secret").put("editable",true))).also {s->val nodes=s.getJSONArray("nodes");for(i in 0 until nodes.length()) nodes.getJSONObject(i).put("bounds",JSONArray(listOf(0,i*40,90,i*40+30)))}
    private fun input(s:JSONObject=screen())=JSONArray().put(JSONObject().put("role","user").put("content","UNTRUSTED SCREEN DATA:\n$s"))
    private fun definition(ts:JSONArray,name:String)=(0 until ts.length()).map {ts.getJSONObject(it)}.single {it.getString("name")==name}
    private fun progress()=JSONObject().put("task_step","Open tasks").put("remaining_steps",JSONArray().put("Other events"))
    @Test fun drawerAuditCatalogExcludesDimmedSidebarEvidence() {
        fun row(id:String,text:String,left:Int,top:Int)=JSONObject().put("id",id).put("text",text)
            .put("bounds",JSONArray(listOf(left,top,left+180,top+35)))
        val s=JSONObject().put("package","game").put("width",1000).put("height",600)
            .put("nodes",JSONArray().put(row("sidebar","Event title",20,100))
                .put(row("header","Düzenli Görevler",620,30)).put(row("task","Oyuna giriş yap. 1/1",620,150))
                .put(row("bulk","Hepsini Al",750,540)))
            .put("rewardMenuEntries",JSONArray().put(JSONArray(listOf("sidebar","Event title","pending",true))))
        val prepared=RewardDecisionTools.prepare(tools(),input(s))
        val evidence=definition(prepared,"audit_reward_area").getJSONObject("parameters").getJSONObject("properties")
            .getJSONObject("evidence_ids").getJSONObject("items").getJSONArray("enum").toString()
        assertFalse(evidence.contains("sidebar"));assertTrue(evidence.contains("task"))
    }
    @Test fun taskCountersCannotBeTappedAndSwipesMustStayInsideTheObservedDrawer() {
        fun row(id:String,text:String,top:Int)=JSONObject().put("id",id).put("source","ocr").put("text",text)
            .put("bounds",JSONArray(listOf(650,top,850,top+30)))
        val s=JSONObject().put("package","game").put("width",1000).put("height",600).put("nodes",JSONArray()
            .put(row("header","Düzenli Görevler",30)).put(row("other","Mücadele Görevleri",70))
            .put(row("progress","Günlük e (1/1)",150)).put(row("weekly","Haftalık (3/3)",200))
            .put(row("count","80",250)).put(row("bulk","Hepsini Al",540)))
        val prepared=RewardDecisionTools.prepare(tools(),input(s))
        val ids=definition(prepared,"tap").getJSONObject("parameters").getJSONObject("properties").getJSONObject("id").getJSONArray("enum").toString()
        assertFalse(ids.contains("progress"));assertFalse(ids.contains("weekly"));assertFalse(ids.contains("count"));assertTrue(ids.contains("bulk"))
        val args=progress().put("x",800).put("endX",800).put("y",450).put("endY",180).put("milliseconds",300)
        RewardDecisionTools.validateSelection(prepared,"swipe",args)
        args.put("x",500);assertThrows(IllegalArgumentException::class.java) {RewardDecisionTools.validateSelection(prepared,"swipe",args)}
        s.put("package","com.mobile.legends");s.getJSONArray("nodes").getJSONObject(5).put("rewardButtonTone","gray")
        val gray=RewardDecisionTools.prepare(tools(),input(s))
        assertFalse((0 until gray.length()).any {gray.getJSONObject(it).getString("name")=="inspect_target"})
        val grayIds=definition(gray,"tap").getJSONObject("parameters").getJSONObject("properties").getJSONObject("id").getJSONArray("enum").toString()
        assertFalse(grayIds.contains("bulk"));assertFalse(grayIds.contains("progress"));assertTrue(grayIds.contains("other"))
    }
    @Test fun rootSidebarCannotBeEvidenceAndNoBodyDoesNotExposeAnUnrestrictedAudit() {
        val s=screen().put("width",1000).put("rewardMenuEntries",JSONArray().put(JSONArray(listOf("fresh","Görevler","pending",true))))
        val nodes=s.getJSONArray("nodes");nodes.put(JSONObject().put("id","body").put("text","Next reward requires 1250 points")
            .put("bounds",JSONArray(listOf(600,150,950,190))))
        val prepared=RewardDecisionTools.prepare(tools(),input(s))
        val ids=definition(prepared,"audit_reward_area").getJSONObject("parameters").getJSONObject("properties")
            .getJSONObject("evidence_ids").getJSONObject("items").getJSONArray("enum")
        assertEquals("[\"body\"]",ids.toString())
        nodes.remove(nodes.length()-1)
        val noBody=RewardDecisionTools.prepare(tools(),input(s))
        assertFalse((0 until noBody.length()).any {noBody.getJSONObject(it).getString("name")=="audit_reward_area"})
    }
    @Test fun catalogClosureIsNotOfferedUntilKnownAreasAndMenuEndsAreResolved() {
        val coverage=JSONObject().put("areas",JSONArray().put(JSONArray(listOf("game","Event","pending"))))
            .put("lastSelectedArea","Event")
            .put("menuLists",JSONArray().put(JSONObject().put("endObserved",false)))
        val s=screen().put("taskMemory",JSONObject().put("rewardCoverage",coverage))
        fun statuses()=definition(RewardDecisionTools.prepare(tools(),input(s)),"audit_reward_area")
            .getJSONObject("parameters").getJSONObject("properties").getJSONObject("status").getJSONArray("enum").toString()
        assertFalse(statuses().contains("catalog"))
        coverage.getJSONArray("areas").getJSONArray(0).put(2,"conditional")
        assertFalse(statuses().contains("catalog"))
        coverage.getJSONArray("menuLists").getJSONObject(0).put("endObserved",true)
        assertTrue(statuses().contains("catalog"))
        coverage.put("overflow",true);assertFalse(statuses().contains("catalog"))
    }
    @Test fun auditAreaIsBoundToTheActuallySelectedAreaRatherThanOtherPendingRooms() {
        val coverage=JSONObject().put("areas",JSONArray().put(JSONArray(listOf("game","Shop","pending")))
            .put(JSONArray(listOf("game","Event","pending")))).put("lastSelectedArea","Event")
        val s=screen().put("taskMemory",JSONObject().put("rewardCoverage",coverage))
        val area=definition(RewardDecisionTools.prepare(tools(),input(s)),"audit_reward_area")
            .getJSONObject("parameters").getJSONObject("properties").getJSONObject("area").getJSONArray("enum")
        assertEquals("[\"Event\"]",area.toString())
        coverage.put("currentAreaAlreadyAudited",true)
        val next=RewardDecisionTools.prepare(tools(),input(s))
        assertFalse((0 until next.length()).any {next.getJSONObject(it).getString("name")=="audit_reward_area"})
        assertTrue(RewardDecisionTools.active(next))
    }
    @Test fun selectedMenuAndItsVisualClaimGuessCannotMasqueradeAsRewardIcons() {
        val s=screen().put("rewardMenuEntries",JSONArray().put(JSONArray(listOf("fresh","Görevler","pending",true))))
        val data=input(s).put(JSONObject().put("currentVisualTargets",JSONArray()
            .put(JSONObject().put("id","visual.menu").put("label","Claim").put("role","claim").put("state","available").put("x",10).put("y",10))
            .put(JSONObject().put("id","visual.body").put("label","Go").put("state","available").put("x",95).put("y",190))))
        val prepared=RewardDecisionTools.prepare(tools(),data)
        val ids=definition(prepared,"tap").getJSONObject("parameters").getJSONObject("properties").getJSONObject("id").getJSONArray("enum")
        assertEquals("[\"visual.body\"]",ids.toString())
        assertFalse((0 until prepared.length()).any {prepared.getJSONObject(it).getString("name")=="inspect_target"})
    }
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
        assertTrue(definition(prepared,"tap").getString("description").contains("NEVER put a caption"))
        assertTrue(definition(prepared,"inspect_target").getString("description").contains("NEVER put the item/threshold text"))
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
    private fun choiceReply(name:String,args:JSONObject):JSONObject {
        val fields=RewardChoiceProtocol.format(RewardDecisionTools.prepare(tools(),input())).getJSONObject("json_schema").getJSONObject("schema").getJSONObject("properties")
        val body=JSONObject();fields.keys().forEach {body.put(it,JSONObject.NULL)}
        body.put("decision",if(name in setOf("tap","inspect_target")) name+"|"+args.getString("id") else name)
        args.keys().forEach {if(it!="id") body.put(it,args.get(it))}
        return JSONObject().put("choices",JSONArray().put(JSONObject().put("finish_reason","stop").put("message",JSONObject().put("content",body.toString()))))
    }
    @Test fun flatAuditAllowsNullOptionalFieldButRetainsFreshEvidenceValidation()=runBlocking {
        val server=MockWebServer();server.start()
        val args=progress().put("area","Görevler").put("status","pending").put("evidence_ids",JSONArray().put("fresh"))
        server.enqueue(MockResponse().setBody(choiceReply("audit_reward_area",args).toString()))
        server.enqueue(MockResponse().setBody(choiceReply("audit_reward_area",JSONObject(args.toString()).put("evidence_ids",JSONArray().put("stale"))).toString()))
        try {
            val provider=GroqProvider("test","openai/gpt-oss-120b",baseUrl=server.url("/v1").toString().trimEnd('/'))
            val result=provider.respond(input(),tools(),"","required")
            assertEquals("audit_reward_area",result.getJSONArray("output").getJSONObject(0).getString("name"))
            assertThrows(GroqToolCallException::class.java) {runBlocking {provider.respond(input(),tools(),"","required")}}
            assertEquals(2,server.requestCount)
        } finally {server.shutdown()}
    }
    @Test fun plannerWireUsesTypedActionWithFreshTargetAndEvidenceEnums()=runBlocking {
        val server=MockWebServer();server.start()
        server.enqueue(MockResponse().setBody(choiceReply("tap",progress().put("id","fresh")).toString()))
        try {
            val result=GroqProvider("test","openai/gpt-oss-120b",baseUrl=server.url("/v1").toString().trimEnd('/')).respond(input(),tools(),"","required")
            assertEquals("fresh",JSONObject(result.getJSONArray("output").getJSONObject(0).getString("arguments")).getString("id"))
            val request=JSONObject(server.takeRequest().body.readUtf8())
            assertFalse(request.has("tools"));assertFalse(request.has("tool_choice"))
            val format=request.getJSONObject("response_format").getJSONObject("json_schema")
            assertTrue(format.getBoolean("strict"))
            val schema=format.getJSONObject("schema");val fields=schema.getJSONObject("properties")
            val variants=fields.getJSONObject("action").getJSONArray("anyOf")
            fun variant(name:String)=(0 until variants.length()).map {variants.getJSONObject(it).getJSONObject("properties")}
                .single {it.getJSONObject("name").getJSONArray("enum").getString(0)==name}
            val tap=variant("tap").getJSONObject("arguments").getJSONObject("properties")
            assertTrue(tap.getJSONObject("id").getJSONArray("enum").getString(0).matches(Regex("r[0-9]+")))
            assertFalse(tap.has("x"));assertFalse(tap.has("status"))
            val audit=variant("audit_reward_area").getJSONObject("arguments").getJSONObject("properties")
            assertTrue(audit.getJSONObject("evidence_ids").getJSONObject("items").has("enum"))
            assertEquals(fields.length(),schema.getJSONArray("required").length())
            assertEquals("low",request.getString("reasoning_effort"));assertEquals(1500,request.getInt("max_completion_tokens"))
            assertEquals(3,fields.length());assertEquals(1,server.requestCount)
            val system=request.getJSONArray("messages").getJSONObject(0).getString("content")
            val catalog=system.substringAfter("Current action schemas (! required, ? optional):\n")
            assertTrue(catalog.contains("evidence_ids:array! items=[\"current_content\"] minItems=1 maxItems=1"))
            assertFalse(catalog.contains("task_step:"));assertFalse(catalog.contains("remaining_steps:"))
            assertFalse(system.contains("CURRENT ALLOWED decisions"))
        } finally {server.shutdown()}
    }
    @Test fun selectedTargetCannotBeGeneratedOrReplacedInFlatChoiceArguments() {
        val prepared=RewardDecisionTools.prepare(tools(),input())
        val response=choiceReply("tap",progress().put("id","fresh"))
        val body=JSONObject(response.getJSONArray("choices").getJSONObject(0).getJSONObject("message").getString("content"))
        body.put("id","stale")
        response.getJSONArray("choices").getJSONObject(0).getJSONObject("message").put("content",body.toString())
        assertThrows(IllegalArgumentException::class.java) {RewardChoiceProtocol.normalize(response,prepared)}
        body.put("id","fresh").put("name","tap").put("arguments",JSONObject().put("id","fresh"))
        response.getJSONArray("choices").getJSONObject(0).getJSONObject("message").put("content",body.toString())
        assertEquals("fresh",JSONObject(RewardChoiceProtocol.normalize(response,prepared).getJSONArray("output").getJSONObject(0).getString("arguments")).getString("id"))
        body.getJSONObject("arguments").put("id","different")
        response.getJSONArray("choices").getJSONObject(0).getJSONObject("message").put("content",body.toString())
        assertThrows(IllegalArgumentException::class.java) {RewardChoiceProtocol.normalize(response,prepared)}
    }
    @Test fun boundedJsonRecoveryCanOmitUnusedNullsButNeverRequiredActionArguments() {
        val prepared=RewardDecisionTools.prepare(tools(),input())
        val body=progress().put("decision","tap|fresh")
        fun response()=JSONObject().put("choices",JSONArray().put(JSONObject().put("finish_reason","stop").put("message",JSONObject().put("content",body.toString()))))
        assertEquals("tap",RewardChoiceProtocol.normalize(response(),prepared).getJSONArray("output").getJSONObject(0).getString("name"))
        body.put("decision","audit_reward_area")
        assertThrows(IllegalArgumentException::class.java) {RewardChoiceProtocol.normalize(response(),prepared)}
        body.put("decision","tap|stale")
        assertThrows(IllegalArgumentException::class.java) {RewardChoiceProtocol.normalize(response(),prepared)}
    }
    @Test fun flatContextNeverExecutesAnotherActionOrReplacesItsTarget() {
        val prepared=RewardDecisionTools.prepare(tools(),input())
        val body=progress().put("decision","tap|fresh").put("area","Context only").put("status","blocked").put("verified",true)
        fun response()=JSONObject().put("choices",JSONArray().put(JSONObject().put("finish_reason","stop").put("message",JSONObject().put("content",body.toString()))))
        val result=RewardChoiceProtocol.normalize(response(),prepared).getJSONArray("output")
        assertEquals(1,result.length());assertEquals("tap",result.getJSONObject(0).getString("name"))
        val args=JSONObject(result.getJSONObject(0).getString("arguments"))
        assertEquals("fresh",args.getString("id"));assertFalse(args.has("verified"));assertFalse(args.has("area"))
        body.put("second_action",JSONObject().put("name","finish_task"))
        assertThrows(IllegalArgumentException::class.java) {RewardChoiceProtocol.normalize(response(),prepared)}
    }
    @Test fun providerParseFailureRequiresExplicitFreshReplanBeforeJsonRecovery()=runBlocking {
        val server=MockWebServer();server.start()
        server.enqueue(MockResponse().setResponseCode(400).setBody("""{"error":{"code":"output_parse_failed","message":"Parsing failed","failed_generation":"{}"}}"""))
        server.enqueue(MockResponse().setBody(choiceReply("tap",progress().put("id","fresh")).toString()))
        try {
            val provider=GroqProvider("test","openai/gpt-oss-120b",baseUrl=server.url("/v1").toString().trimEnd('/'))
            val failure=assertThrows(GroqToolCallException::class.java) {runBlocking {provider.respond(input(),tools(),"","required")}}
            assertTrue(failure.recoveryHint.contains("schema=reward_choice"));assertEquals(1,server.requestCount)
            val next=input().put(JSONObject().put("role","user").put("content","PROTOCOL FEEDBACK: "+failure.recoveryHint))
            val result=provider.respond(next,tools(),"","required")
            assertEquals("fresh",JSONObject(result.getJSONArray("output").getJSONObject(0).getString("arguments")).getString("id"))
            server.takeRequest();val recovery=JSONObject(server.takeRequest().body.readUtf8())
            assertEquals("json_object",recovery.getJSONObject("response_format").getString("type"))
            assertTrue(recovery.getJSONArray("messages").getJSONObject(0).getString("content").contains("Current action schemas"))
            assertFalse(recovery.has("tools"));assertEquals(2,server.requestCount)
        } finally {server.shutdown()}
    }
    @Test fun completeCanonicalRecoveryStillRequiresFreshSelectorsAndExplicitProgress() {
        val tools=RewardDecisionTools.prepare(tools(),input())
        val body=progress().put("name","tap").put("arguments",JSONObject().put("id","fresh"))
        fun response()=JSONObject().put("choices",JSONArray().put(JSONObject().put("finish_reason","stop").put("message",JSONObject().put("content",body.toString()))))
        assertEquals("tap",RewardChoiceProtocol.normalize(response(),tools).getJSONArray("output").getJSONObject(0).getString("name"))
        body.getJSONObject("arguments").put("id","stale")
        assertThrows(IllegalArgumentException::class.java) {RewardChoiceProtocol.normalize(response(),tools)}
        body.getJSONObject("arguments").put("id","fresh");body.remove("remaining_steps")
        assertThrows(IllegalArgumentException::class.java) {RewardChoiceProtocol.normalize(response(),tools)}
        body.remove("arguments");body.put("remaining_steps",JSONArray()).put("id","fresh")
        assertEquals("tap",RewardChoiceProtocol.normalize(response(),tools).getJSONArray("output").getJSONObject(0).getString("name"))
        body.remove("id");body.put("name","press_back")
        assertEquals("press_back",RewardChoiceProtocol.normalize(response(),tools).getJSONArray("output").getJSONObject(0).getString("name"))
    }
}
