package com.universal.agent

import com.universal.agent.core.TapGrounding
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class TapGroundingTest {
    private fun target(role:String="navigate")=JSONArray().put(JSONObject().put("id","visual.1").put("label","Git").put("role",role).put("x",2226).put("y",470))
    private fun node()=JSONObject().put("id","ocr.git.0").put("text","Git").put("source","ocr")
    private fun screen()=JSONObject().put("nodes",JSONArray().put(node()))
    @Test fun observedUniqueNavigationLabelWinsOverInferredCoordinates() {
        for(args in listOf(JSONObject().put("id","visual.1"),JSONObject().put("x",2226).put("y",470))) {
            val result=TapGrounding.preferObservedText(args,target(),screen())
            assertEquals("ocr.git.0",result.getString("id"));assertFalse(result.has("x"));assertFalse(result.has("y"))
        }
    }
    @Test fun claimLabelsNeverReplaceRewardIconsAndInventedCoordinatesAreNotMatched() {
        val args=JSONObject().put("id","visual.1")
        assertEquals(args.toString(),TapGrounding.preferObservedText(args,target("claim"),screen()).toString())
        val point=JSONObject().put("x",2200).put("y",470)
        assertEquals(point.toString(),TapGrounding.preferObservedText(point,target(),screen()).toString())
    }
    @Test fun ambiguousSensitiveAndDifferentCaptionsKeepOriginalSelection() {
        val args=JSONObject().put("id","visual.1")
        val duplicate=screen();duplicate.getJSONArray("nodes").put(node())
        assertEquals(args.toString(),TapGrounding.preferObservedText(args,target(),duplicate).toString())
        for(flag in listOf("editable","password")) {
            val sensitive=screen();sensitive.getJSONArray("nodes").getJSONObject(0).put(flag,true)
            assertEquals(args.toString(),TapGrounding.preferObservedText(args,target(),sensitive).toString())
        }
        val other=screen();other.getJSONArray("nodes").getJSONObject(0).put("text","Gitti")
        assertEquals(args.toString(),TapGrounding.preferObservedText(args,target(),other).toString())
    }
}
