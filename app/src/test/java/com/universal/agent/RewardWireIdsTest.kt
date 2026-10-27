package com.universal.agent

import com.universal.agent.grok.*
import com.universal.agent.tools.ToolCatalog
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class RewardWireIdsTest {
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
}
