package com.universal.agent

import com.universal.agent.control.InspectionAnchor
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class InspectionAnchorTest {
    @Test fun readOnlyOcrCropToleratesCaptionNoiseButNeverChangedNumbersOrAmbiguousLocations() {
        val before=row("old").put("text","Progress milestone 1250").put("source","ocr")
        val anchor=InspectionAnchor.bind(screen(before),"old")!!
        val after=row("fresh").put("text","Progress miIestone 1250").put("source","ocr")
        assertNotNull(anchor.resolve(screen(after)))
        assertNull(anchor.resolve(screen(JSONObject(after.toString()).put("text","Progress milestone 1750"))))
        assertNull(anchor.resolve(screen(after,JSONObject(after.toString()).put("id","duplicate"))))
        assertNull(anchor.resolve(screen(JSONObject(after.toString()).put("source","native"))))
        assertNull(anchor.resolve(screen(JSONObject(after.toString()).put("password",true))))
    }
    private fun row(id:String,x:Int=200)=JSONObject().put("id",id).put("text","33")
        .put("bounds",JSONArray(listOf(x,600,x+40,630)))
    private fun screen(vararg rows:JSONObject)=JSONObject().put("package","game").put("windowId",1)
        .put("width",1000).put("height",800).put("nodes",JSONArray(rows.toList()))
    @Test fun readOnlyCropSurvivesChangedOcrIdAndKeepsTheSamePositionAmongDuplicateNumbers() {
        val anchor=InspectionAnchor.bind(screen(row("old"),row("another",500)),"old")!!
        val current=screen(row("new",203),row("another",500))
        assertEquals("new",anchor.resolve(current)!!.getString("id"))
    }
    @Test fun changedAppWindowDimensionsCaptionPositionAndAmbiguityRejectTheReference() {
        val anchor=InspectionAnchor.bind(screen(row("old")),"old")!!
        for(page in listOf(screen(row("new")).put("package","other"),screen(row("new")).put("windowId",2),
            screen(row("new")).put("width",800),screen(row("new").put("text","34")),screen(row("new",300)),
            screen(row("new"),row("ambiguous")),screen(row("new").put("password",true)),screen(row("new").put("editable",true))))
            assertNull(anchor.resolve(page))
    }
    @Test fun inspectionCannotBindMissingPrivateOrEmptyTargets() {
        assertNull(InspectionAnchor.bind(screen(row("old")),"missing"))
        assertNull(InspectionAnchor.bind(screen(row("old").put("editable",true)),"old"))
        assertNull(InspectionAnchor.bind(screen(row("old").put("text","")),"old"))
    }
}
