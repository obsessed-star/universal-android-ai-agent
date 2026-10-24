package com.universal.agent

import com.universal.agent.core.ScreenConsistency
import com.universal.agent.grok.GroqProtocol
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class NativeUiStateTest {
    private fun node()=JSONObject().put("id","0.1").put("text","Alarm")
        .put("bounds",JSONArray(listOf(10,20,100,80))).put("clickable",true)
        .put("enabled",true).put("checkable",true).put("checked",false).put("selected",false)
    private fun screen(row:JSONObject)=JSONObject().put("package","clock").put("windowId",1)
        .put("width",1080).put("height",2400).put("nodes",JSONArray().put(row))

    @Test fun toggleAndTabStateChangesAreProgressAndInvalidateOldTaps() {
        val before=screen(node())
        for((field,value) in listOf("checked" to true,"selected" to true,"enabled" to false,"stateDescription" to "Açık")) {
            val after=screen(node().put(field,value))
            assertNotEquals(field,ScreenConsistency.signature(before),ScreenConsistency.signature(after))
            assertFalse(field,ScreenConsistency.sameProgressContext("tap",JSONObject().put("id","0.1"),before,after))
            assertFalse(field,ScreenConsistency.canExecute("tap",before,after,JSONObject().put("id","0.1")))
        }
    }
    @Test fun plannerReceivesDisabledSelectedAndUncheckedNativeState() {
        val input=screen(node().put("enabled",false).put("selected",true).put("stateDescription","Kapalı"))
        val row=GroqProtocol.compactScreen(input).getJSONArray("rows").getJSONArray(0)
        val flags=row.getString(3)
        assertTrue(flags.contains('d'));assertTrue(flags.contains('a'));assertTrue(flags.contains('t'));assertFalse(flags.contains('k'))
        assertEquals("Kapalı",row.getJSONObject(4).getString("state"))
        input.getJSONArray("nodes").getJSONObject(0).put("checked",true)
        assertTrue(GroqProtocol.compactScreen(input).getJSONArray("rows").getJSONArray(0).getString(3).contains('k'))
    }
    @Test fun missingOcrStateIsUnknownAndPrivateStateTextIsOmitted() {
        val ocr=node().put("source","ocr").also {it.remove("enabled");it.remove("checkable");it.remove("selected")}
        val flags=GroqProtocol.compactScreen(screen(ocr)).getJSONArray("rows").getJSONArray(0).getString(3)
        assertTrue(flags.contains('o'));assertFalse(flags.contains('d'));assertFalse(flags.contains('t'));assertFalse(flags.contains('a'))
        for(field in listOf("editable","password")) {
            val privateRow=node().put(field,true).put("stateDescription","private value")
            assertFalse(GroqProtocol.compactScreen(screen(privateRow)).toString().contains("private value"))
        }
    }
    @Test fun alarmTimeRowsAreNotDiscardedAsStatusBarClockTicks() {
        val before=screen(node().put("text","08:00"))
        val after=screen(node().put("text","08:00").put("checked",true))
        assertFalse(ScreenConsistency.sameProgressContext("tap",JSONObject().put("id","0.1"),before,after))
        assertNotEquals(ScreenConsistency.signature(before),ScreenConsistency.signature(screen(node().put("text","09:00"))))
    }
}
