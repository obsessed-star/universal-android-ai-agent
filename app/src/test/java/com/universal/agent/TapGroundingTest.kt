package com.universal.agent

import com.universal.agent.core.TapGrounding
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class TapGroundingTest {
    @Test fun focusedAvailableFreeCaptionUsesActualTextCenterInsteadOfAnOffsetVisualPoint() {
        val targets=target("claim");targets.getJSONObject(0).put("label","Ücretsiz").put("focused",true).put("state","available")
        val page=screen();page.getJSONArray("nodes").getJSONObject(0).put("text","Ücretsiz")
        val args=JSONObject().put("id","visual.1")
        assertEquals("ocr.git.0",TapGrounding.preferObservedText(args,targets,page).getString("id"))
        for(state in listOf("claimed","disabled","unknown")) {
            targets.getJSONObject(0).put("state",state)
            assertEquals(args.toString(),TapGrounding.preferObservedText(args,targets,page).toString())
        }
        targets.getJSONObject(0).put("state","available").put("focused",false)
        assertEquals(args.toString(),TapGrounding.preferObservedText(args,targets,page).toString())
    }
    @Test fun numericTiersAmbiguousBuyCaptionsAndFuzzyClaimLabelsCannotUseCaptionRecovery() {
        for(label in listOf("22","Al","Buy","Git")) {
            val targets=target("claim");targets.getJSONObject(0).put("label",label).put("focused",true).put("state","available")
            val page=screen();page.getJSONArray("nodes").getJSONObject(0).put("text",label)
            val args=JSONObject().put("id","visual.1")
            assertEquals(args.toString(),TapGrounding.preferObservedText(args,targets,page).toString())
        }
    }
    @Test fun observedFinalROcrConfusionUsesTheRealCaptionWithoutFuzzyClaims() {
        val targets=target();targets.getJSONObject(0).put("label","Gorevler")
        val screen=screen();screen.getJSONArray("nodes").getJSONObject(0).put("text","Görevley")
        val args=JSONObject().put("id","visual.1")
        assertEquals("ocr.git.0",TapGrounding.preferObservedText(args,targets,screen).getString("id"))
        targets.getJSONObject(0).put("role","claim")
        assertEquals(args.toString(),TapGrounding.preferObservedText(args,targets,screen).toString())
        targets.getJSONObject(0).put("role","navigate").put("label","Gorevleri")
        assertEquals(args.toString(),TapGrounding.preferObservedText(args,targets,screen).toString())
    }
    @Test fun unaccentedVisionCaptionMapsToUniqueActualTurkishNavigationRow() {
        val targets=target();targets.getJSONObject(0).put("label","Magaza")
        val screen=screen();screen.getJSONArray("nodes").getJSONObject(0).put("text","Mağaza")
        val args=JSONObject().put("id","visual.1")
        assertEquals("ocr.git.0",TapGrounding.preferObservedText(args,targets,screen).getString("id"))
        assertEquals("Mağaza",screen.getJSONArray("nodes").getJSONObject(0).getString("text"))
        screen.getJSONArray("nodes").put(node().put("id","other").put("text","Magaza"))
        assertEquals(args.toString(),TapGrounding.preferObservedText(args,targets,screen).toString())
        targets.getJSONObject(0).put("role","claim")
        assertEquals(args.toString(),TapGrounding.preferObservedText(args,targets,screen).toString())
    }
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
