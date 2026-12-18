package com.universal.agent

import com.universal.agent.grok.*
import com.universal.agent.core.AgentInstructions
import com.universal.agent.tools.ToolCatalog
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class CompactRewardProtocolTest {
    private fun tools():JSONArray {
        val s=JSONObject().put("package","game").put("width",1000).put("height",500).put("nodes",JSONArray()
            .put(JSONObject().put("id","fresh").put("text","Claim All").put("enabled",true)))
        return RewardDecisionTools.prepare(JSONArray(ToolCatalog.agentTools(true,rewardAudit=true).map {it.agentFunction()}),
            JSONArray().put(JSONObject().put("role","user").put("content","UNTRUSTED SCREEN DATA:\n$s")))
    }
    private fun reply(decision:String,args:String)=JSONObject().put("choices",JSONArray().put(JSONObject().put("finish_reason","stop")
        .put("message",JSONObject().put("content",JSONObject().put("decision",decision).put("arguments",args)
            .put("task_step","Kontrol").put("remaining_steps",JSONArray()).toString()))))
    @Test fun fourFieldEnvelopeDoesNotRequireUnrelatedNullFields() {
        val fields=RewardChoiceProtocol.format(tools()).getJSONObject("json_schema").getJSONObject("schema").getJSONObject("properties")
        assertEquals(setOf("decision","arguments","task_step","remaining_steps"),fields.keys().asSequence().toSet())
        val out=RewardChoiceProtocol.normalize(reply("tap|fresh","{}"),tools()).getJSONArray("output").getJSONObject(0)
        assertEquals("fresh",JSONObject(out.getString("arguments")).getString("id"))
        assertTrue(AgentInstructions.REWARDS.length<AgentInstructions.DEFAULT.length*.6)
        val before=RewardChoiceProtocol.argumentFields(tools()).toString().length
        val after=fields.toString().length
        assertTrue(after<before)
        println("reward_budget instruction_chars_before=${AgentInstructions.DEFAULT.length} after=${AgentInstructions.REWARDS.length}; schema_properties_before=$before after=$after")
    }
    @Test fun compactArgumentsStillRejectStaleTargetsCoordinatesMissingFieldsAndSecondActions() {
        for(r in listOf(reply("tap|stale","{}"),reply("tap|fresh","{\"id\":\"stale\"}"),
            reply("tap|fresh","{\"x\":1,\"y\":2}"),reply("inspect_navigation","{}"),
            reply("tap|fresh","{\"action\":\"press_home\"}"),reply("tap|fresh","{\"task_step\":\"override\"}")))
            assertThrows(IllegalArgumentException::class.java) {RewardChoiceProtocol.normalize(r,tools())}
    }
    @Test fun plannerSeesExactDecisionCodesEvenWithoutServerSchema() {
        val messages=RewardChoiceProtocol.messages(JSONArray().put(JSONObject().put("role","system").put("content","Rewards")),tools())
        val prompt=messages.getJSONObject(0).getString("content")
        assertTrue(prompt.contains("CURRENT ALLOWED decisions"));assertTrue(prompt.contains("tap|fresh"))
    }
    @Test fun discoveryCanBeEmptyButRequiredEvidenceCannot() {
        ToolCatalog.validate("audit_reward_area",JSONObject().put("area","Event").put("status","blocked")
            .put("evidence_ids",JSONArray().put("fresh")).put("discovered",JSONArray()))
        assertThrows(IllegalArgumentException::class.java) {ToolCatalog.validate("audit_reward_area",JSONObject().put("area","Event")
            .put("status","blocked").put("evidence_ids",JSONArray()).put("discovered",JSONArray()))}
    }
    @Test fun historicalAuditCannotLeakStaleEvidenceIntoTheNextDecision() {
        val args=JSONObject().put("area","Observed event").put("status","conditional")
            .put("id","old-target").put("evidence_ids",JSONArray().put("old-evidence"))
        val source=JSONArray().put(JSONObject().put("role","system").put("content","Rewards"))
            .put(JSONObject().put("role","assistant").put("tool_calls",JSONArray().put(JSONObject()
                .put("function",JSONObject().put("name","audit_reward_area").put("arguments",args.toString())))))
        val history=RewardChoiceProtocol.messages(source,tools()).getJSONObject(1).getString("content")
        assertFalse(history.contains("old-target"));assertFalse(history.contains("old-evidence"))
        assertFalse(history.contains("Observed event"));assertTrue(history.contains("conditional"))
        assertTrue(source.toString().contains("old-evidence"))
    }
    @Test fun compactAuditKeepsFreshEvidenceValidation() {
        val args="{\"area\":\"Claim All\",\"status\":\"blocked\",\"evidence_ids\":[\"stale\"]}"
        assertThrows(IllegalArgumentException::class.java) {RewardChoiceProtocol.normalize(reply("audit_reward_area",args),tools())}
    }
}
