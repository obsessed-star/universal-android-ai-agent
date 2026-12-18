package com.universal.agent

import com.universal.agent.core.ScreenConsistency
import com.universal.agent.grok.GroqProtocol
import com.universal.agent.security.NavigationSearch
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class GeneralNavigationTest {
    @Test fun homeSurvivesArtworkJitterButStillRequiresTheSameAppAndWindow() {
        val before=screen("Animation A").put("observationMode","on-device OCR")
        val after=screen("Animation B").put("observationMode","on-device OCR")
        assertTrue(ScreenConsistency.canExecute("press_home",before,after))
        assertFalse(ScreenConsistency.canExecute("press_home",before,JSONObject(after.toString()).put("package","other")))
        assertFalse(ScreenConsistency.canExecute("press_home",before,JSONObject(after.toString()).put("windowId",8)))
        assertFalse(ScreenConsistency.canExecute("tap",before,after,JSONObject().put("x",40).put("y",40)))
    }
    private fun screen(other: String, target: String="Wallpaper") = JSONObject().put("package","settings").put("windowId",7)
        .put("nodes",JSONArray().put(JSONObject().put("id","0.1").put("text",other))
            .put(JSONObject().put("id","0.2").put("text",target).put("bounds",JSONArray(listOf(1,2,3,4)))))
    @Test fun irrelevantUiRefreshDoesNotCancelSameTargetTap() {
        val args=JSONObject().put("id","0.2")
        assertTrue(ScreenConsistency.canExecute("tap",screen("Network 1"),screen("Network 2"),args))
        assertFalse(ScreenConsistency.canExecute("tap",screen("Network 1"),screen("Network 2","Delete"),args))
        assertFalse(ScreenConsistency.canExecute("tap",screen("Network 1"),screen("Network 2").put("windowId",8),args))
    }
    @Test fun onlyKnownLocalSettingsQueriesSkipTextApproval() {
        assertTrue(NavigationSearch.allowed("com.android.settings","com.android.settings:id/search_src_text","duvar kağıdı"))
        assertFalse(NavigationSearch.allowed("messenger","messenger:id/search_src_text","send"))
        assertFalse(NavigationSearch.allowed("com.android.settings","com.android.settings:id/password","password"))
        assertFalse(NavigationSearch.allowed("com.android.settings","com.android.settings:id/search_src_text","line\nbreak"))
    }
    @Test fun compactedLedgerRetainsNavigationContext() {
        val input=JSONArray().put(JSONObject().put("role","user").put("content","goal"))
            .put(JSONObject().put("type","function_call").put("call_id","1").put("name","tap").put("arguments","{}"))
            .put(JSONObject().put("type","function_call_output").put("call_id","1").put("output",JSONObject().put("ok",true).put("sourcePackage","settings").put("targetLabel","Wallpaper").toString()))
        assertTrue(GroqProtocol.messages(input,"").getJSONObject(1).getString("content").contains("tap[settings / Wallpaper]"))
    }
}
