package com.universal.agent

import com.universal.agent.core.RewardCoverage
import com.universal.agent.core.TaskMemory
import com.universal.agent.tools.ToolCatalog
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class RewardCoverageTest {
    private fun screen(vararg labels:String)=JSONObject().put("package","game").put("nodes",JSONArray(labels.mapIndexed {i,s->
        JSONObject().put("id","row$i").put("text",s)
    }))
    private fun audit(area:String,status:String,vararg discovered:String)=JSONObject().put("area",area).put("status",status)
        .put("evidence_ids",JSONArray().put("row0")).also {if(discovered.isNotEmpty()) it.put("discovered",JSONArray(discovered.toList()))}
    @Test fun oneReceiptAndEmptyModelPlanCannotCloseAnUnauditedCatalog() {
        val memory=TaskMemory()
        memory.observe(screen("Etkinlikler","Günlük","Tebrikler!"))
        assertTrue(memory.hasRewardReceipt())
        memory.acceptPlan("finish_task",JSONObject().put("verified",true).put("task_step","Bitti").put("remaining_steps",JSONArray()))
        assertNotNull(memory.rewardCoverage.completionIssue())
        assertEquals(2,memory.rewardCoverage.context().getJSONArray("areas").length())
    }
    @Test fun discoveredNamedEventsSurviveNavigationAndBlockCompletionUntilAudited() {
        val ledger=RewardCoverage();val root=screen("Etkinlikler","Yıldönümü","Günlük")
        ledger.observe(root)
        ledger.audit(audit("Etkinlikler","exhausted","Yıldönümü"),root)
        ledger.audit(audit("Günlük","conditional"),root)
        ledger.audit(audit("Etkinlikler","catalog"),root)
        assertTrue(ledger.completionIssue()!!.contains("Yıldönümü"))
        val event=screen("Yıldönümü","47/50");ledger.observe(event)
        ledger.audit(audit("Yıldönümü","blocked"),event)
        assertNotNull(ledger.completionIssue())
        ledger.audit(audit("Yıldönümü","conditional"),event)
        assertNull(ledger.completionIssue())
        ledger.observe(screen("Mağaza"))
        assertNotNull(ledger.completionIssue())
        assertFalse(ledger.context().getBoolean("catalogAudited"))
    }
    @Test fun inventedAreasStaleEvidenceAndPrivateFieldsCannotCloseWork() {
        val ledger=RewardCoverage();val root=screen("Etkinlikler")
        ledger.observe(root)
        assertThrows(IllegalArgumentException::class.java) {ledger.audit(audit("Unseen event","exhausted"),root)}
        assertThrows(IllegalArgumentException::class.java) {ledger.audit(audit("Etkinlikler","exhausted","Invented"),root)}
        assertThrows(IllegalArgumentException::class.java) {ledger.audit(audit("Etkinlikler","exhausted").put("evidence_ids",JSONArray().put("stale")),root)}
        root.getJSONArray("nodes").getJSONObject(0).put("password",true)
        assertThrows(IllegalArgumentException::class.java) {ledger.audit(audit("Etkinlikler","exhausted"),root)}
    }
    @Test fun unrelatedPhoneTasksDoNotGainRewardAuditToolsOrCompletionGates() {
        assertFalse(TaskMemory.requiresRewardCoverage("Alarmı saat 8'e kur"))
        assertFalse(TaskMemory.requiresRewardCoverage("Bu sandıktaki ödülü al"))
        assertTrue(TaskMemory.requiresRewardCoverage("Mobile Legends günlük ödüllerini topla"))
        assertFalse(ToolCatalog.agentTools(true).any {it.name=="audit_reward_area"})
        assertFalse(ToolCatalog.deviceTools.any {it.name=="audit_reward_area"})
        assertTrue(ToolCatalog.agentTools(true,rewardAudit=true).any {it.name=="audit_reward_area"})
    }
}
