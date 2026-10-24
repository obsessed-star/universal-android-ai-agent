package com.universal.agent

import com.universal.agent.core.ScreenConsistency
import com.universal.agent.tools.ToolCatalog
import com.universal.agent.grok.GroqProtocol
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ScreenProgressTest {
    @Test fun realPhoneArtworkJitterDoesNotRearmDisabledClaimAll() {
        val before=JSONObject(javaClass.getResource("/screen-jitter/still-a.json")!!.readText())
        val after=JSONObject(javaClass.getResource("/screen-jitter/still-b.json")!!.readText())
        val args=JSONObject().put("id","ocr.230309c4.0")
        assertTrue(ScreenConsistency.sameProgressContext("tap",args,before,after))
        val ineffective=com.universal.agent.core.IneffectiveActions()
        ineffective.record("tap",args,before,after,JSONObject(),JSONObject())
        assertTrue(ineffective.repeated("tap",args,after,JSONObject()))
        val nodes=after.getJSONArray("nodes")
        (0 until nodes.length()).map {nodes.getJSONObject(it)}.first {it.optString("text")=="560"}.put("text","600")
        assertFalse(ineffective.repeated("tap",args,after,JSONObject()))
    }
    @Test fun movablePerformanceOverlayIsNotACounterChange() {
        val before=screen("12:01","Hepsini Al","game").put("windowId",7).put("observationMode","on-device OCR")
        before.getJSONArray("nodes").put(JSONObject().put("id","fps").put("source","ocr")
            .put("text","G 144FPS").put("bounds",JSONArray(listOf(614,287,714,313))))
        val after=JSONObject(before.toString())
        after.getJSONArray("nodes").getJSONObject(2).put("text","G 120FPS")
        assertEquals(ScreenConsistency.signature(before),ScreenConsistency.signature(after))
        assertTrue(ScreenConsistency.sameProgressContext("tap",JSONObject().put("x",2).put("y",3),before,after))
        after.getJSONArray("nodes").put(JSONObject().put("id","reward").put("text","560"))
        assertFalse(ScreenConsistency.sameProgressContext("tap",JSONObject().put("x",2).put("y",3),before,after))
    }
    @Test fun readOnlyCaptureSurvivesAnimatedOcrButNeverAnotherWindow() {
        val before=JSONObject().put("package","game").put("windowId",3).put("nodes",org.json.JSONArray())
        val after=JSONObject(before.toString()).put("nodes",org.json.JSONArray().put(JSONObject().put("text","animation")))
        for(name in listOf("get_screen","get_ui_hierarchy","find_element")) {
            assertTrue(ScreenConsistency.canExecute(name,before,after))
            assertFalse(ScreenConsistency.canExecute(name,before,JSONObject(after.toString()).put("windowId",4)))
        }
        assertFalse(ScreenConsistency.canExecute("tap",before,after,JSONObject().put("x",40).put("y",40)))
    }

    @Test fun coordinateInsideUniqueObservedLabelGetsFreshTargetChecksInsteadOfWholeScreenJitter() {
        val before=screen("12:01","Hepsini Al","game").put("windowId",7)
        before.getJSONArray("nodes").getJSONObject(1).put("source","ocr").put("bounds",JSONArray(listOf(2000,1090,2220,1140)))
        val anchor=com.universal.agent.control.UiElements.coordinateAnchor(before.getJSONArray("nodes"),2096,1112)
        assertEquals("0.2",anchor!!.getString("id"))
        assertNull(com.universal.agent.control.UiElements.coordinateAnchor(before.getJSONArray("nodes"),1800,1112))
        val after=JSONObject(before.toString())
        after.getJSONArray("nodes").getJSONObject(1).put("bounds",JSONArray(listOf(2002,1091,2222,1141)))
        after.getJSONArray("nodes").put(JSONObject().put("id","unrelated").put("text","Animation label").put("bounds",JSONArray(listOf(1,2,3,4))))
        val args=JSONObject().put("id",anchor.getString("id"))
        assertTrue(ScreenConsistency.canExecute("tap",before,after,args))
        after.getJSONArray("nodes").getJSONObject(1).put("text","Buy")
        assertFalse(ScreenConsistency.canExecute("tap",before,after,args))
        before.getJSONArray("nodes").put(JSONObject(anchor.toString()).put("id","overlap"))
        assertNull(com.universal.agent.control.UiElements.coordinateAnchor(before.getJSONArray("nodes"),2096,1112))
    }
    @Test fun sameGameTabWithOcrJitterIsNotProgressButCounterAndTargetChangesAre() {
        val before=screen("12:01","Nana event","game").put("windowId",7).put("observationMode","on-device OCR")
        before.getJSONArray("nodes").getJSONObject(1).put("source","ocr")
        repeat(15) {before.getJSONArray("nodes").put(JSONObject().put("id","label$it").put("text","Menu label ${('a'.code+it).toChar()}").put("bounds",JSONArray(listOf(10,20,30,40))))}
        val after=JSONObject(before.toString())
        after.getJSONArray("nodes").getJSONObject(1).put("bounds",JSONArray(listOf(3,4,5,6)))
        after.getJSONArray("nodes").put(JSONObject().put("id","noise").put("text","NEW").put("bounds",JSONArray(listOf(10,20,30,40))))
        val args=JSONObject().put("id","0.2")
        assertTrue(ScreenConsistency.sameProgressContext("tap",args,before,after))
        after.getJSONArray("nodes").put(JSONObject().put("id","count").put("text","340").put("bounds",JSONArray(listOf(10,20,30,40))))
        assertFalse(ScreenConsistency.sameProgressContext("tap",args,before,after))
        after.getJSONArray("nodes").remove(after.getJSONArray("nodes").length()-1)
        after.getJSONArray("nodes").getJSONObject(1).put("bounds",JSONArray(listOf(200,200,220,240)))
        assertFalse(ScreenConsistency.sameProgressContext("tap",args,before,after))
    }
    @Test fun swipeDurationIsOptionalAndBoundedRatherThanRejectedAsAnUnknownParameter() {
        val args=JSONObject().put("x",100).put("y",800).put("endX",100).put("endY",200)
        ToolCatalog.validate("swipe",args)
        ToolCatalog.validate("swipe",args.put("milliseconds",500))
        assertThrows(IllegalArgumentException::class.java) {ToolCatalog.validate("swipe",args.put("milliseconds",10000))}
    }
    @Test fun gameFpsDoesNotInvalidateNavigationButChangedTargetsStillDo() {
        val before=screen("12:01").put("windowId",7)
        before.getJSONArray("nodes").put(JSONObject().put("id","fps113").put("source","ocr").put("text","113FPS")
            .put("bounds",JSONArray(listOf(400,5,600,50))))
        val after=JSONObject(before.toString())
        after.getJSONArray("nodes").getJSONObject(2).put("id","fps143").put("text","143FPS")
        assertEquals(ScreenConsistency.signature(before),ScreenConsistency.signature(after))
        after.getJSONArray("nodes").getJSONObject(1).put("text","Different menu")
        assertTrue(ScreenConsistency.canExecute("press_back",before,after))
        assertFalse(ScreenConsistency.canExecute("tap",before,after,JSONObject().put("id","0.2")))
        after.put("windowId",8)
        assertFalse(ScreenConsistency.canExecute("press_back",before,after))
    }
    private fun screen(clock: String, target: String="Bluetooth", pkg: String="settings"): JSONObject = JSONObject()
        .put("package",pkg).put("nodes",JSONArray().put(JSONObject().put("id","0.1").put("text",clock))
            .put(JSONObject().put("id","0.2").put("text",target).put("clickable",true).put("bounds",JSONArray(listOf(1,2,3,4)))))
    @Test fun clockChangesAreIgnoredButTargetAndAppChangesAreNot() {
        val before=ScreenConsistency.signature(screen("12:01"))
        assertEquals(before,ScreenConsistency.signature(screen("12:02")))
        assertNotEquals(before,ScreenConsistency.signature(screen("12:02","Delete")))
        assertNotEquals(before,ScreenConsistency.signature(screen("12:02",pkg="agent")))
    }
    @Test fun swipesAllowSettlingRowsButRejectDifferentWindows() {
        val before=screen("12:01").put("windowId",7)
        val after=screen("12:02","New visible row").put("windowId",7)
        assertTrue(ScreenConsistency.canExecute("swipe",before,after))
        assertFalse(ScreenConsistency.canExecute("tap",before,after))
        after.put("windowId",8)
        assertFalse(ScreenConsistency.canExecute("swipe",before,after))
    }
    @Test fun freshObservationsDoNotAdvertiseRedundantCloudSearchTools() {
        val names=ToolCatalog.agentTools(false).map { it.name }
        assertFalse(names.contains("find_element"));assertFalse(names.contains("get_ui_hierarchy"));assertFalse(names.contains("get_screen"))
        assertTrue(names.containsAll(listOf("tap","swipe","finish_task")))
        assertTrue(ToolCatalog.agentTools(true).any { it.name == "get_screen" })
        assertTrue(ToolCatalog.all.any { it.name == "find_element" }) // Local MCP keeps its explicit reads.
    }
    @Test fun actionLedgerSurvivesHistoryCompactionAndExcludesSkippedCalls() {
        val input=JSONArray().put(JSONObject().put("role","user").put("content","two swipes"))
        repeat(7) { i ->
            input.put(JSONObject().put("type","function_call").put("call_id","c$i").put("name",if(i<2) "swipe" else "tap").put("arguments","{}"))
            input.put(JSONObject().put("type","function_call_output").put("call_id","c$i").put("output",JSONObject().put("ok",i<2).toString()))
        }
        val content=GroqProtocol.messages(input,"").getJSONObject(1).getString("content")
        assertTrue(content.endsWith("[\"swipe ×2\"]"));assertFalse(content.contains("\"tap\""))
    }
}
