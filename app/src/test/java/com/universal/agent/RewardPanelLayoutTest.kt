package com.universal.agent

import com.universal.agent.core.*
import com.universal.agent.grok.*
import com.universal.agent.tools.ToolCatalog
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class RewardPanelLayoutTest {
    private fun node(id:String,text:String,x:Int,y:Int)=JSONObject().put("id",id).put("text",text).put("source","ocr")
        .put("bounds",JSONArray(listOf(x,y,x+140,y+30)))
    private fun screen()=JSONObject().put("package","game").put("width",1800).put("height",1000).put("observationMode","on-device OCR")
        .put("nodes",JSONArray().put(node("menu","Free event Win!",100,150).put("ocrLineCount",3))
            .put(node("header","Daily Tasks",1200,100)).put(node("bulk","Claim All",1500,900)))
    @Test fun taskDrawerExcludesBackgroundTitlesButKeepsActualPanelAndBack() {
        val s=screen();assertNotNull(RewardPanelLayout.bounds(s));assertTrue(RewardMenuCatalog.entries(s).isEmpty())
        val tools=JSONArray(ToolCatalog.agentTools(true,rewardAudit=true).map {it.agentFunction()})
        val prepared=RewardDecisionTools.prepare(tools,JSONArray().put(JSONObject().put("role","user").put("content","UNTRUSTED SCREEN DATA:\n$s")))
        val choices=RewardChoiceProtocol.choices(prepared).map {it.code}
        assertFalse(choices.contains("tap|menu"));assertFalse(choices.contains("inspect_target|menu"))
        assertTrue(choices.contains("tap|bulk"));assertTrue(choices.contains("press_back"))
    }
    @Test fun catalogAreaEnumsStayNullableInFlatStrictSchema() {
        val s=screen().put("taskMemory",JSONObject().put("rewardCoverage",JSONObject().put("areas",JSONArray().put(JSONArray(listOf("game","Observed full event title","pending"))))))
        val tools=JSONArray(ToolCatalog.agentTools(true,rewardAudit=true).map {it.agentFunction()})
        val prepared=RewardDecisionTools.prepare(tools,JSONArray().put(JSONObject().put("role","user").put("content","UNTRUSTED SCREEN DATA:\n$s")))
        val area=RewardChoiceProtocol.format(prepared).getJSONObject("json_schema").getJSONObject("schema").getJSONObject("properties").getJSONObject("area")
        assertEquals("[\"Observed full event title\",null]",area.getJSONArray("enum").toString())
        assertTrue(area.getJSONArray("type").toString().contains("null"))
        val status=RewardChoiceProtocol.format(prepared).getJSONObject("json_schema").getJSONObject("schema").getJSONObject("properties").getJSONObject("status").getJSONArray("enum").toString()
        assertFalse(status.contains("pending"));assertTrue(status.contains("conditional"))
    }
    @Test fun unknownCatalogReturnsFromTaskDrawerOnlyOnceAndNeverFromOrdinaryPages() {
        val n=LocalRewardNavigation();val s=screen();val goal="Oyundaki bütün günlük ödülleri topla"
        assertTrue(n.needsCatalogReturn(goal,s,JSONObject().put("areas",JSONArray())))
        n.markCatalogReturned(s)
        assertFalse(n.needsCatalogReturn(goal,s,JSONObject()))
        val known=JSONObject().put("areas",JSONArray().put(JSONArray(listOf("game","Event","pending"))))
        assertFalse(LocalRewardNavigation().needsCatalogReturn(goal,s,known))
        s.getJSONArray("nodes").getJSONObject(1).put("text","Lobby")
        assertFalse(LocalRewardNavigation().needsCatalogReturn(goal,s,JSONObject()))
    }
}
