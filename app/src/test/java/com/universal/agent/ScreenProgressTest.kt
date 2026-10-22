package com.universal.agent

import com.universal.agent.core.ScreenConsistency
import com.universal.agent.tools.ToolCatalog
import com.universal.agent.grok.GroqProtocol
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ScreenProgressTest {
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
        assertTrue(content.endsWith("[\"swipe\",\"swipe\"]"));assertFalse(content.contains("\"tap\""))
    }
}
