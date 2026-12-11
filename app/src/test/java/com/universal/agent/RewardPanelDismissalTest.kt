package com.universal.agent

import com.universal.agent.core.*
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class RewardPanelDismissalTest {
    @Test fun actualNanaDrawerAndReturnedOverviewMeetTheClosureContract() {
        fun fixture(name:String)=JSONObject(javaClass.getResource("/reward-panel/$name.json")!!.readText().removePrefix("\uFEFF"))
        val before=fixture("nana-drawer-before");val after=fixture("nana-overview-after")
        assertFalse(RewardPanelDismissal.verifiedClosed(before,before))
        assertTrue(RewardPanelDismissal.verifiedClosed(before,after))
    }
    private val goal="Bütün ücretsiz günlük ödülleri topla"
    private fun node(id:String,text:String,l:Int,t:Int,r:Int,b:Int)=JSONObject().put("id",id).put("text",text)
        .put("source","ocr").put("bounds",JSONArray(listOf(l,t,r,b)))
    private fun drawer()=JSONObject().put("package","fixture.game").put("windowId",9)
        .put("observationMode","on-device OCR").put("width",2688).put("height",1216).put("nodes",JSONArray()
            .put(node("regular","Düzenli Görevler",1749,131,1991,165).put("rewardTabState","selected"))
            .put(node("challenge","Mücadele Görevleri",2160,131,2510,166))
            .put(node("bulk","Hepsini Al",2297,1088,2445,1130).put("rewardButtonTone","gray"))
            .put(node("menu","Observed event",270,200,580,275)))
    @Test fun pointIsOutsideDrawerAndEveryObservedControl() {
        val s=drawer();val original=s.toString();val p=RewardPanelDismissal.candidate(goal,s)!!
        assertTrue(p.x>2688*.33);assertTrue(p.x<RewardPanelLayout.bounds(s)!!.getInt(0))
        val native=JSONObject().put("id","native").put("clickable",true).put("enabled",false)
            .put("bounds",JSONArray(listOf(880,300,1400,800)))
        s.getJSONArray("nodes").put(native)
        assertNull(RewardPanelDismissal.candidate(goal,s))
        assertFalse(native.getBoolean("enabled"));assertFalse(original.contains("backdrop"))
    }
    @Test fun invitationPrivateFieldsUnknownLayoutOrUnrelatedGoalCannotDismiss() {
        assertNull(RewardPanelDismissal.candidate("Sadece oku",drawer()))
        val s=drawer();s.getJSONArray("nodes").put(node("secret","",0,0,10,10).put("password",true))
        assertNull(RewardPanelDismissal.candidate(goal,s))
        val invite=drawer();for(text in listOf("Seni SIRALI oynamaya davet ediyor.","Reddet","Kabul Et"))
            invite.getJSONArray("nodes").put(node(text,text,400,400,1200,450))
        assertNull(RewardPanelDismissal.candidate(goal,invite))
        assertNull(RewardPanelDismissal.candidate(goal,drawer().put("nodes",JSONArray())))
    }
    @Test fun stalePackageWindowAndNewControlInvalidatePoint() {
        val before=drawer();val p=RewardPanelDismissal.candidate(goal,before)!!
        assertTrue(RewardPanelDismissal.sameCandidate(goal,before,drawer(),p))
        assertFalse(RewardPanelDismissal.sameCandidate(goal,before,drawer().put("package","other"),p))
        assertFalse(RewardPanelDismissal.sameCandidate(goal,before,drawer().put("windowId",10),p))
        val after=drawer();after.getJSONArray("nodes").put(node("appeared","New dialog",p.x-20,p.y-20,p.x+20,p.y+20))
        assertFalse(RewardPanelDismissal.sameCandidate(goal,before,after,p))
    }
    @Test fun gestureAcceptanceOrMissingOcrNeverProvesClosed() {
        val before=drawer()
        assertFalse(RewardPanelDismissal.verifiedClosed(before,drawer()))
        assertFalse(RewardPanelDismissal.verifiedClosed(before,drawer().put("nodes",JSONArray())))
        val root=JSONObject(javaClass.getResource("/reward-pixels/menu.json")!!.readText().removePrefix("\uFEFF"))
            .put("package","fixture.game").put("windowId",9)
        assertTrue(RewardPanelDismissal.verifiedClosed(before,root))
        assertFalse(RewardPanelDismissal.verifiedClosed(before,JSONObject(root.toString()).put("package","other")))
    }
    @Test fun fullPageEventNeedsItsTaskEntryAndTwoRetainedAnchorsToProveClosure() {
        val before=drawer();val nodes=before.getJSONArray("nodes")
        nodes.put(node("title","Anniversary Carnival Battle Pass",250,30,1000,80))
        nodes.put(node("tier","Açılma Koşulu: Sv.33",130,270,650,310))
        val after=JSONObject(before.toString()).put("nodes",JSONArray()
            .put(JSONObject(nodes.getJSONObject(4).toString())).put(JSONObject(nodes.getJSONObject(5).toString()))
            .put(node("tasks","Görevler",2400,1000,2580,1040)))
        assertTrue(RewardPanelDismissal.verifiedClosed(before,after))
        val missing=JSONObject(after.toString());missing.getJSONArray("nodes").remove(0)
        assertFalse(RewardPanelDismissal.verifiedClosed(before,missing))
        val header=JSONObject(after.toString());header.getJSONArray("nodes").getJSONObject(2).put("bounds",JSONArray(listOf(2400,100,2580,140)))
        assertFalse(RewardPanelDismissal.verifiedClosed(before,header))
        after.getJSONArray("nodes").put(node("exit","Çıkış",1200,700,1400,740))
        assertFalse(RewardPanelDismissal.verifiedClosed(before,after))
    }
}
