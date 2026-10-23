package com.universal.agent

import com.universal.agent.core.LocalRewardActions
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class LocalRewardActionsTest {
    private val goal="Mobile Legends günlük ödüllerini topla"
    private fun screen(vararg labels:String)=JSONObject().put("package","game").put("windowId",7)
        .put("nodes",JSONArray(labels.mapIndexed {i,s->JSONObject().put("id","row$i").put("text",s)
            .put("source","ocr").put("bounds",JSONArray(listOf(50,100+i*50,150,140+i*50)))}))
    @Test fun uniqueExplicitTaskClaimWithCompletedCounterIsEligible() {
        val actions=LocalRewardActions()
        assertEquals("row2",actions.candidate(goal,screen("Düzenli Görevler","Haftalık 5/5","Hepsini Al"))!!.getString("id"))
        assertNotNull(actions.candidate(goal,screen("Daily tasks","20 / 20","Claim All")))
    }
    @Test fun incompleteCounterPreviewPurchaseAndInviteAreLeftToPlanner() {
        val actions=LocalRewardActions()
        for(counter in listOf("0/1","8/15","0/0","2026/10")) assertNull(actions.candidate(goal,screen("Düzenli Görevler",counter,"Hepsini Al")))
        for(label in listOf("Davet","Ödül Önizlemesi","Satın Al","Onayla"))
            assertNull(actions.candidate(goal,screen("Düzenli Görevler","1/1","Hepsini Al",label)))
        assertNull(actions.candidate(goal,screen("Mağaza","1/1","Hepsini Al")))
    }
    @Test fun ambiguousDisabledAndSensitiveControlsAreNeverUsed() {
        val actions=LocalRewardActions()
        assertNull(actions.candidate(goal,screen("Düzenli Görevler","1/1","Hepsini Al","Hepsini Al")))
        for(field in listOf("password","editable")) {
            val s=screen("Düzenli Görevler","1/1","Hepsini Al")
            s.getJSONArray("nodes").getJSONObject(0).put(field,true)
            assertNull(actions.candidate(goal,s))
        }
        val disabled=screen("Düzenli Görevler","1/1","Hepsini Al")
        disabled.getJSONArray("nodes").getJSONObject(2).put("enabled",false)
        assertNull(actions.candidate(goal,disabled))
    }
    @Test fun unchangedTasksCannotRetryByChangingOcrHashesOrPerformanceOverlay() {
        val actions=LocalRewardActions();val s=screen("Düzenli Görevler","Haftalık 5/5","Hepsini Al","144FPS")
        actions.markAttempt(s)
        val later=screen("Düzenli Görevler","Haftalık 5/5","Hepsini Al","120FPS")
        later.getJSONArray("nodes").getJSONObject(2).put("id","changed.ocr.hash")
        assertNull(actions.candidate(goal,later))
        assertNotNull(LocalRewardActions().candidate(goal,later))
    }
    @Test fun acknowledgedReceiptsNeedActualReceivedHeadingAndGoalAuthorization() {
        val actions=LocalRewardActions()
        assertNotNull(actions.candidate(goal,screen("Tebrikler! Bu Ödülü Kazandın","Şanslı Bilet","×2","Tamam")))
        assertNull(actions.candidate(goal,screen("Tebrikler","Şanslı Bilet","Tamam")))
        assertNull(actions.candidate("Ödülleri toplama, sadece oku",screen("Düzenli Görevler","1/1","Hepsini Al")))
    }
}
