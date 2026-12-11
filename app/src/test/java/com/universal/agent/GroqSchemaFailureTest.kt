package com.universal.agent

import com.universal.agent.grok.GroqSchemaFailure
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class GroqSchemaFailureTest {
    @Test fun evidenceDiagnosticKeepsOnlyKnownProtocolAliasesAndNeverScreenText() {
        val args=JSONObject().put("id","r7").put("evidence_ids",org.json.JSONArray(listOf("current_content","r3","ocr.private","PRIVATE_SCREEN","gsk_private")))
        val raw=JSONObject().put("action",JSONObject().put("name","audit_reward_area").put("arguments",args))
        val hint=GroqSchemaFailure.describe(JSONObject().put("failed_generation",raw.toString()),"reward_choice")
        assertTrue(hint.contains("evidence=current_content,r3,original-row,other,other"))
        assertTrue(hint.contains("id=r7"))
        assertFalse(hint.contains("PRIVATE"));assertFalse(hint.contains("gsk_"));assertFalse(hint.contains("ocr.private"))
    }
    @Test fun rewardFailureReportsStructureWithoutReplayingAction() {
        val raw=JSONObject().put("decision","PRIVATE_TARGET").put("arguments",JSONObject().put("area","PRIVATE_SCREEN"))
            .put("task_step","PRIVATE_PLAN").put("remaining_steps",org.json.JSONArray())
        val hint=GroqSchemaFailure.describe(JSONObject().put("failed_generation",raw.toString()),"reward_choice")
        assertTrue(hint.contains("arguments=object"));assertTrue(hint.contains("decision=string"))
        assertFalse(hint.contains("PRIVATE"));assertTrue(hint.contains("encoded as a string"))
    }

    @Test fun evidenceEnumFailureGivesSafeSpecificFeedback() {
        val error=JSONObject().put("message","jsonschema: '/action/arguments/evidence_ids/0' does not validate with /items/enum: value must be one of PRIVATE_ROW")
            .put("failed_generation",JSONObject().put("action",JSONObject().put("name","audit_reward_area").put("arguments",JSONObject())).toString())
        val hint=GroqSchemaFailure.describe(error,"reward_choice")
        assertTrue(hint.contains("evidence_ids contains an unoffered row"));assertFalse(hint.contains("PRIVATE_ROW"))
    }
    @Test fun currentTargetEnumFeedbackDoesNotReplayScreenOrRejectedId() {
        val error=JSONObject().put("message","parameters for tool tap did not match schema: [`/id`: value must be one of 'PRIVATE_TARGET']")
            .put("failed_generation","{\"id\":\"PRIVATE_REJECTED\"}")
        val hint=GroqSchemaFailure.describe(error,"")
        assertTrue(hint.contains("id is not an offered current target"))
        assertFalse(hint.contains("PRIVATE_TARGET"));assertFalse(hint.contains("PRIVATE_REJECTED"))
    }
    @Test fun missingRequiredNativeFieldsReachRecoveryWithoutProviderValuesOrUnknownNames() {
        val error=JSONObject().put("message","Tool call validation failed: missing properties: 'status', 'PRIVATE_SCREEN_VALUE', 'evidence_ids'] gsk_private")
            .put("failed_generation","{\"area\":\"PRIVATE AREA\"}")
        val detail=GroqSchemaFailure.describe(error,"android_action")
        assertTrue(detail.contains("missing required fields=status,evidence_ids"))
        assertFalse(detail.contains("PRIVATE"));assertFalse(detail.contains("gsk_"))
        assertFalse(detail.contains("PRIVATE AREA"))
    }

    @Test fun truncatedVisualDescriptionRequestsOneLargerBudgetWithoutReplayingItsText() {
        val detail=GroqSchemaFailure.describe(JSONObject().put("failed_generation","{\"description\":\"PRIVATE_TRUNCATED_TEXT"),"screen_observation")
        assertTrue(detail.contains("parse=unterminated_string"))
        assertTrue(detail.contains("possible_output_limit"));assertFalse(detail.contains("PRIVATE_TRUNCATED_TEXT"))
    }
    @Test fun providerOutputLimitSentinelIsClassifiedWithoutCopyingItsText() {
        val detail=GroqSchemaFailure.describe(JSONObject().put("failed_generation","max completion tokens reached before valid output"),"screen_observation")
        assertTrue(detail.contains("possible_output_limit"))
        assertFalse(detail.contains("before valid output"))
    }
    @Test fun rejectedScreenTextAndProposedActionsAreNeverCopiedIntoFeedback() {
        val rejected=JSONObject().put("description","PRIVATE SCREEN TEXT gsk_private_value")
            .put("blockingOverlay","true").put("foregroundBounds",JSONObject().put("left",0).put("top",0).put("right",1000.5).put("bottom",1000))
        val detail=GroqSchemaFailure.describe(JSONObject().put("failed_generation",rejected.toString()),"screen_observation")
        assertFalse(detail.contains("PRIVATE"));assertFalse(detail.contains("gsk_"))
        assertTrue(detail.contains("blockingOverlay=missing/wrong type"));assertTrue(detail.contains("right:1000.5"))
    }
    @Test fun malformedAndAbsentRejectedGenerationStillGiveBoundedDiagnostics() {
        val detail=GroqSchemaFailure.describe(JSONObject().put("failed_generation","```json\nPRIVATE SCREEN"),"screen_observation")
        assertTrue(detail.contains("syntax invalid"));assertTrue(detail.contains("markdown fence"));assertFalse(detail.contains("PRIVATE"))
        assertTrue(detail.contains("parse=object_prefix"));assertTrue(detail.contains("firstCodePoint=96"))
        assertTrue(GroqSchemaFailure.describe(JSONObject(),"screen_observation").contains("unavailable"))
    }
}
