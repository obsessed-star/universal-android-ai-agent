package com.universal.agent

import com.universal.agent.control.UiActionTargets
import com.universal.agent.core.DeviceObservation
import com.universal.agent.core.ScreenConsistency
import com.universal.agent.grok.GroqProtocol
import com.universal.agent.tools.ToolCatalog
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class BugfixRegressionTest {
    private fun node(id: String, click: Boolean, vararg bounds: Int)=JSONObject().put("id",id).put("clickable",click).put("bounds",JSONArray(bounds.toList()))
    @Test fun ocrTapAllowsSmallRecognitionJitterButRejectsMovedOrChangedTargets() {
        fun screen(x:Int,text:String="Claim")=JSONObject().put("package","game").put("windowId",7).put("nodes",JSONArray().put(node("ocr.claim.0",true,x,100,x+100,150).put("text",text).put("source","ocr")))
        val args=JSONObject().put("id","ocr.claim.0")
        assertTrue(ScreenConsistency.canExecute("tap",screen(100),screen(104),args))
        assertFalse(ScreenConsistency.canExecute("tap",screen(100),screen(180),args))
        assertFalse(ScreenConsistency.canExecute("tap",screen(100),screen(100,"Buy"),args))
    }
    @Test fun inertCaptionLinksToItsOwnPreviewInsteadOfAnotherTile() {
        val nodes=JSONArray().put(node("0.1",true,10,10,100,150)).put(node("0.2",false,10,160,100,185))
            .put(node("0.3",true,110,10,200,150))
        assertEquals("0.1",UiActionTargets.resolve(nodes,"0.2",30))
        assertEquals("0.2",UiActionTargets.resolve(nodes,"0.2",5))
    }
    @Test fun textInsideClickableButtonUsesItsAncestor() {
        val nodes=JSONArray().put(node("0.1",true,10,10,100,80)).put(node("0.1.0",false,20,20,90,60))
        assertEquals("0.1",UiActionTargets.resolve(nodes,"0.1.0",20))
    }
    @Test fun readonlyChangesReflectActualFieldValues() {
        val before=JSONObject().put("brightness",120).put("homeWallpaperId",7).put("lockWallpaperId",8)
        val after=JSONObject().put("brightness",120).put("homeWallpaperId",9).put("lockWallpaperId",8)
        val changes=DeviceObservation.changes(before,after)
        assertEquals(1,changes.length());assertEquals(9,changes.getJSONObject("homeWallpaperId").getInt("now"))
        assertFalse(changes.has("lockWallpaperId"))
    }
    @Test fun outcomeEvidenceSurvivesScreenCompaction() {
        val screen=JSONObject().put("package","settings").put("width",100).put("height",200).put("nodes",JSONArray())
            .put("changedSinceStart",JSONObject().put("autoRotate",JSONObject().put("before",1).put("now",0)))
        assertTrue(GroqProtocol.compactScreen(screen).getJSONObject("changedSinceStart").has("autoRotate"))
    }
    @Test fun movingClockDoesNotPreventReadOnlyTaskCompletion() {
        val a=JSONObject().put("package","clock").put("windowId",4).put("nodes",JSONArray().put(JSONObject().put("id","0").put("text","00:01.23")))
        val b=JSONObject(a.toString());b.getJSONArray("nodes").getJSONObject(0).put("text","00:01.89")
        assertTrue(ScreenConsistency.canExecute("finish_task",a,b))
        assertFalse(ScreenConsistency.canExecute("tap",a,b))
    }
    @Test fun emptyEvidenceCannotClaimSuccess() {
        assertThrows(IllegalArgumentException::class.java) { ToolCatalog.validate("finish_task",JSONObject().put("verified",true).put("summary","done").put("evidence","")) }
    }
    @Test fun tapSequenceRejectsEmptyOversizedAndNonStringTargets() {
        listOf(JSONArray(),JSONArray((1..9).map { "digit_$it" }),JSONArray().put(7)).forEach {
            assertThrows(IllegalArgumentException::class.java) { ToolCatalog.validate("tap_sequence",JSONObject().put("ids",it)) }
        }
        ToolCatalog.validate("tap_sequence",JSONObject().put("ids",JSONArray().put("digit_1").put("digit_3")))
    }
    @Test fun bothResourceAndTreeIdsResolveButAmbiguousLabelsDoNot() {
        val nodes=JSONArray().put(node("0.1",true,0,0,50,50).put("viewId","calculator:id/digit_1").put("text","1"))
            .put(node("0.2",true,50,0,100,50).put("viewId","calculator:id/digit_2").put("text","1"))
        assertEquals("0.1",com.universal.agent.control.UiElements.find(nodes,"digit_1")?.getString("id"))
        assertEquals("0.1",com.universal.agent.control.UiElements.find(nodes,"calculator:id/digit_1")?.getString("id"))
        assertEquals("0.1",com.universal.agent.control.UiElements.find(nodes,"0.1")?.getString("id"))
        assertNull(com.universal.agent.control.UiElements.find(nodes,"1"))
    }
    @Test fun numericCalculatorResultsAreReadableButPasswordsAndOtherInputsAreHidden() {
        assertFalse(com.universal.agent.security.UiRedaction.hide(false,true,"com.google.android.calculator","calculator:id/result_preview","36"))
        assertTrue(com.universal.agent.security.UiRedaction.hide(true,true,"com.google.android.calculator","calculator:id/result_preview","36"))
        assertTrue(com.universal.agent.security.UiRedaction.hide(false,true,"bank","bank:id/result_preview","123456"))
        assertTrue(com.universal.agent.security.UiRedaction.hide(false,true,"com.google.android.calculator","calculator:id/result_preview","gsk_secret"))
    }
}
