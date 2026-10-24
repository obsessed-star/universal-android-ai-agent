package com.universal.agent

import com.universal.agent.control.UiElements
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class FocusAnchorTest {
    private fun rows(vararg labels:String)=JSONArray(labels.mapIndexed {i,text->
        JSONObject().put("id","ocr.$i").put("source","ocr").put("text",text)
    })
    @Test fun readOnlyCropCanResolveBundledOcrBulkCaptionButTapSelectorsStayStrict() {
        val nodes=rows("Hepsini AI")
        assertEquals("ocr.0",UiElements.focusAnchor(nodes,"Hepsini Al")!!.getString("id"))
        assertNull(UiElements.find(nodes,"Hepsini Al"))
        assertEquals("ocr.0",UiElements.focusAnchor(nodes,"ocr.0")!!.getString("id"))
    }
    @Test fun duplicateSensitiveAndDifferentNumericCaptionsCannotBeGuessed() {
        assertNull(UiElements.focusAnchor(rows("Hepsini AI","HEPSİNİ AI"),"Hepsini Al"))
        val secret=rows("Hepsini AI");secret.getJSONObject(0).put("editable",true)
        assertNull(UiElements.focusAnchor(secret,"Hepsini Al"))
        assertNull(UiElements.focusAnchor(rows("50"),"5O"))
        assertNull(UiElements.focusAnchor(rows("Hepsini AI"),"Hepsini Alınız"))
    }
}
