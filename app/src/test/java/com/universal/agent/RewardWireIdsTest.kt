package com.universal.agent

import com.universal.agent.grok.*
import com.universal.agent.tools.ToolCatalog
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class RewardWireIdsTest {
    @Test fun singletonAuditAreaIsBoundLocallyAndCannotBeOverridden() {
        val original=tools()
        val audit=(0 until original.length()).map {original.getJSONObject(it)}.single {it.getString("name")=="audit_reward_area"}
        audit.getJSONObject("parameters").getJSONObject("properties").getJSONObject("area").put("enum",JSONArray().put("Observed event"))
        val wire=RewardWireIds(original,bindSingleArea=true)
        assertEquals("Observed event",wire.boundAuditArea)
        val offered=(0 until wire.tools.length()).map {wire.tools.getJSONObject(it)}.single {it.getString("name")=="audit_reward_area"}.getJSONObject("parameters")
        assertFalse(offered.getJSONObject("properties").has("area"))
        assertFalse(offered.getJSONArray("required").toString().contains("area"))
        val args=JSONObject().put("status","conditional").put("evidence_ids",JSONArray().put("current_content"))
            .put("task_step","Inspect").put("remaining_steps",JSONArray())
        fun action()=JSONObject().put("output",JSONArray().put(JSONObject().put("type","function_call")
            .put("name","audit_reward_area").put("arguments",args.toString())))
        assertEquals("Observed event",JSONObject(wire.decode(action()).getJSONArray("output").getJSONObject(0).getString("arguments")).getString("area"))
        for(value in listOf("a0","Observed event","Another event")) {
            args.put("area",value)
            assertThrows(IllegalArgumentException::class.java) {wire.decode(action())}
        }
        assertTrue(audit.getJSONObject("parameters").getJSONObject("properties").has("area"))
    }
    private fun tools():JSONArray {
        val screen=JSONObject().put("package","game").put("nodes",JSONArray()
            .put(JSONObject().put("id","ocr.abcdef.0").put("text","Claim").put("enabled",true)))
        return RewardDecisionTools.prepare(JSONArray(ToolCatalog.agentTools(true,rewardAudit=true).map {it.agentFunction()}),
            JSONArray().put(JSONObject().put("role","user").put("content","UNTRUSTED SCREEN DATA:\n$screen")))
    }
    private fun action(id:String)=JSONObject().put("output",JSONArray().put(JSONObject().put("type","function_call")
        .put("name","tap").put("arguments",JSONObject().put("id",id).put("task_step","Claim").put("remaining_steps",JSONArray()).toString())))
    @Test fun shortIdReturnsOriginalAndDoesNotAuthorizeUnknownTargets() {
        val wire=RewardWireIds(tools())
        val args=JSONObject(wire.decode(action("r0")).getJSONArray("output").getJSONObject(0).getString("arguments"))
        assertEquals("ocr.abcdef.0",args.getString("id"))
        assertThrows(IllegalArgumentException::class.java) {wire.decode(action("r99"))}
        assertThrows(IllegalArgumentException::class.java) {wire.decode(action("ocr.abcdef.0"))}
    }
    @Test fun mappingDoesNotRewriteCaptionSubstringsOrMutateSource() {
        val wire=RewardWireIds(tools());val screen=JSONObject().put("id","ocr.abcdef.0").put("text","caption ocr.abcdef.0 suffix")
        val source=JSONArray().put(JSONObject().put("role","user").put("content",screen.toString()))
        val mapped=JSONObject(wire.messages(source).getJSONObject(0).getString("content"))
        assertEquals("r0",mapped.getString("id"));assertEquals(screen.getString("text"),mapped.getString("text"))
        assertEquals("ocr.abcdef.0",JSONObject(source.getJSONObject(0).getString("content")).getString("id"))
    }
    @Test fun contextOnlyRowsCannotLeakUnOfferedSelectorsOrAlternateActionIds() {
        val wire=RewardWireIds(tools())
        val compact=JSONObject().put("rows",JSONArray()
            .put(JSONArray().put("ocr.abcdef.0").put("Claim").put(JSONArray(listOf(0,0,20,20))).put("o").put(JSONObject().put("a","alternate-private-id")))
            .put(JSONArray().put("ocr.selected-sidebar").put("Selected event title").put(JSONArray(listOf(30,0,60,20))).put("o")))
            .put("rewardMenuEntries",JSONArray().put(JSONArray(listOf("ocr.selected-sidebar","Selected event title","pending",true))))
        val source=JSONArray().put(JSONObject().put("role","user").put("content","UNTRUSTED SCREEN DATA:\n$compact"))
        val mapped=JSONObject(wire.messages(source).getJSONObject(0).getString("content").substringAfter('\n'))
        assertEquals("r0",mapped.getJSONArray("rows").getJSONArray(0).getString(0))
        assertFalse(mapped.getJSONArray("rows").getJSONArray(0).getJSONObject(4).has("a"))
        assertTrue(mapped.getJSONArray("rows").getJSONArray(1).isNull(0))
        assertTrue(mapped.getJSONArray("rewardMenuEntries").getJSONArray(0).isNull(0))
        assertEquals("Selected event title",mapped.getJSONArray("rows").getJSONArray(1).getString(1))
        assertFalse(mapped.toString().contains("ocr.selected-sidebar"))
        assertFalse(mapped.toString().contains("alternate-private-id"))
        assertEquals("ocr.selected-sidebar",compact.getJSONArray("rows").getJSONArray(1).getString(0))
    }
    @Test fun areaAliasIsDecodedWithoutRewritingVisibleTitlesOrAcceptingUnknownAreas() {
        val original=tools()
        val audit=(0 until original.length()).map {original.getJSONObject(it)}.single {it.getString("name")=="audit_reward_area"}
        audit.getJSONObject("parameters").getJSONObject("properties").getJSONObject("area").put("enum",JSONArray().put("Kayan Yıldız Tırmanışı"))
        val wire=RewardWireIds(original)
        assertEquals("Kayan Yıldız Tırmanışı",JSONObject(wire.areaCatalog).getString("a0"))
        val args=JSONObject().put("area","a0").put("status","conditional").put("evidence_ids",JSONArray().put("current_content"))
            .put("task_step","İncele").put("remaining_steps",JSONArray())
        fun action()=JSONObject().put("output",JSONArray().put(JSONObject().put("type","function_call")
            .put("name","audit_reward_area").put("arguments",args.toString())))
        val decoded=JSONObject(wire.decode(action()).getJSONArray("output").getJSONObject(0).getString("arguments"))
        assertEquals("Kayan Yıldız Tırmanışı",decoded.getString("area"))
        assertEquals("ocr.abcdef.0",decoded.getJSONArray("evidence_ids").getString(0))
        args.put("evidence_ids",JSONArray().put("r0"));assertThrows(IllegalArgumentException::class.java) {wire.decode(action())}
        args.put("evidence_ids",JSONArray().put("current_content"))
        args.put("area","a99");assertThrows(IllegalArgumentException::class.java) {wire.decode(action())}
        val text=wire.messages(JSONArray().put(JSONObject().put("content",JSONObject().put("text","Kayan Yıldız Tırmanışı").toString())))
        assertEquals("Kayan Yıldız Tırmanışı",JSONObject(text.getJSONObject(0).getString("content")).getString("text"))
    }
}
