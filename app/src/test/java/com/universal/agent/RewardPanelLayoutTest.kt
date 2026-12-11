package com.universal.agent

import com.universal.agent.core.*
import com.universal.agent.grok.*
import com.universal.agent.tools.ToolCatalog
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class RewardPanelLayoutTest {
    @Test fun inlineLoginAndMatchTabsDoNotHideTheEventCatalogOrInventADrawer() {
        for(title in listOf("Giriş Görevleri","Maç Görevleri","Login Tasks","Match Tasks")) {
            val s=JSONObject(javaClass.getResource("/reward-pixels/menu.json")!!.readText())
            s.getJSONArray("nodes").put(node("header",title,2000,100)).put(node("bulk","Hepsini Al",2300,1100))
            assertNull(title,RewardPanelLayout.bounds(s));assertTrue(RewardMenuCatalog.entries(s).size>=3)
        }
    }
    @Test fun actualHeaderlessDrawerExcludesItsVisibleBackgroundWithoutAuthorizingRewards() {
        val s=JSONObject(javaClass.getResource("/reward-policy/mlbb-headerless-drawer.json")!!.readText())
        assertNotNull(RewardPanelLayout.bounds(s));assertTrue(RewardMenuCatalog.entries(s).isEmpty())
        val coverage=RewardCoverage();coverage.observe(s)
        assertEquals(0,coverage.context().getJSONArray("areas").length())
        val tools=JSONArray(ToolCatalog.agentTools(true,rewardAudit=true).map {it.agentFunction()})
        val offered=RewardDecisionTools.prepare(tools,JSONArray().put(JSONObject().put("role","user").put("content","UNTRUSTED SCREEN DATA:\n$s")))
        val choices=RewardChoiceProtocol.choices(offered).map {it.code}
        val background=(0 until s.getJSONArray("nodes").length()).map {s.getJSONArray("nodes").getJSONObject(it)}
            .single {it.getString("text").startsWith("Layla")}
        assertFalse(choices.contains("tap|"+background.getString("id")))
        val bulk=(0 until s.getJSONArray("nodes").length()).map {s.getJSONArray("nodes").getJSONObject(it)}.single {it.getString("text")=="Hepsini AI"}
        bulk.put("rewardButtonTone","gray")
        val selected=JSONObject().put("lastSelectedArea","Event").put("areas",JSONArray().put(JSONArray(listOf(s.getString("package"),"Event","pending"))))
        val router=LocalRewardNavigation();val goal="MLBB tüm ücretsiz günlük ödülleri topla"
        assertFalse(router.needsCatalogReturn(goal,s,selected))
        selected.put("currentAreaAlreadyAudited",true)
        assertTrue(router.needsCatalogReturn(goal,s,selected))
        router.markCatalogReturned(s,selected);assertFalse(router.needsCatalogReturn(goal,s,selected))
        val counters=s.getJSONArray("nodes")
        for(i in counters.length()-1 downTo 0) if(counters.getJSONObject(i).getString("text").contains("/1")) counters.remove(i)
        assertNull(RewardPanelLayout.bounds(s))
    }
    @Test fun oneCyanTaskHeaderBesideAVisibleCatalogIsAnInlinePanel() {
        val s=JSONObject(javaClass.getResource("/reward-pixels/menu.json")!!.readText())
            .put("observationMode","on-device OCR")
        val header=node("header","Mücadele Görevleri",1740,190).put("rewardTabTone","cyan")
        s.getJSONArray("nodes").put(header).put(node("bulk","Hepsini Al",2300,1100))
        assertNull(RewardPanelLayout.bounds(s))
        assertTrue(RewardMenuCatalog.entries(s).size>=3)
        header.put("rewardTabTone","gold")
        assertNotNull(RewardPanelLayout.bounds(s))
        assertTrue(RewardMenuCatalog.entries(s).isEmpty())
        val rows=s.getJSONArray("nodes")
        rows.put(node("counter","X5",790,1110))
        listOf(30,100,200,300).forEachIndexed {index,threshold->
            rows.put(node("milestone$index",threshold.toString(),1000+index*180,1115))
        }
        assertNull(RewardPanelLayout.bounds(s))
        assertTrue(RewardMenuCatalog.entries(s).size>=3)
    }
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
        val s=screen().put("taskMemory",JSONObject().put("rewardCoverage",JSONObject().put("lastSelectedArea","Observed full event title")
            .put("areas",JSONArray().put(JSONArray(listOf("game","Observed full event title","pending"))))))
        val tools=JSONArray(ToolCatalog.agentTools(true,rewardAudit=true).map {it.agentFunction()})
        val prepared=RewardDecisionTools.prepare(tools,JSONArray().put(JSONObject().put("role","user").put("content","UNTRUSTED SCREEN DATA:\n$s")))
        val area=RewardChoiceProtocol.argumentFields(prepared).getJSONObject("area")
        assertEquals("[\"Observed full event title\",null]",area.getJSONArray("enum").toString())
        assertTrue(area.getJSONArray("type").toString().contains("null"))
        val status=RewardChoiceProtocol.argumentFields(prepared).getJSONObject("status").getJSONArray("enum").toString()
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
