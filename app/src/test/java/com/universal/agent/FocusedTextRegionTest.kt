package com.universal.agent

import com.universal.agent.control.FocusedTextRegion
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class FocusedTextRegionTest {
    private fun node(text:String,x:Int=0,y:Int=0)=JSONObject().put("id","ocr.$text.0").put("text",text)
        .put("source","ocr").put("bounds",JSONArray(listOf(x,y,x+10,y+10)))
    private fun screen()=JSONObject().put("package","game").put("windowId",4).put("width",800).put("height",600)
        .put("observationMode","on-device OCR").put("nodes",JSONArray(listOf(node("Event",110,220),node("400",160,220),node("440",210,220),node("Free",260,220))))
    @Test fun mapsFreshCropTextToOriginalPixelsWithoutDuplicatingExistingRows() {
        val region=FocusedTextRegion(100,200,300,300,screen(),0)
        val rows=region.merge(JSONArray(listOf(node("400",120,230))),JSONArray(listOf(node("3",50,60),node("400",20,30))))
        assertEquals(2,rows.length())
        assertEquals("focus.100.200.ocr.3.0",rows.getJSONObject(1).getString("id"))
        assertEquals("[150,260,160,270]",rows.getJSONObject(1).getJSONArray("bounds").toString())
    }
    @Test fun cropNeverOutlivesItsWindowGeometryOrDeadline() {
        val region=FocusedTextRegion(100,200,300,300,screen(),100)
        assertTrue(region.valid(screen(),101))
        assertFalse(region.valid(screen(),99))
        assertFalse(region.valid(screen(),60101))
        assertFalse(region.valid(screen().put("package","other"),101))
        assertFalse(region.valid(screen().put("windowId",5),101))
        assertFalse(region.valid(screen().put("width",600),101))
    }
    @Test fun freshTextMustStillBelongToTheOriginalScreen() {
        val region=FocusedTextRegion(100,200,300,300,screen(),0)
        assertFalse(region.valid(screen().put("nodes",JSONArray(listOf(node("Shop"),node("Buy"),node("400")))),1))
        assertFalse(region.valid(screen().put("nodes",JSONArray()),1))
    }
    @Test fun rejectsOcrRowsWhoseBoundsFallOutsideTheCrop() {
        val region=FocusedTextRegion(100,200,300,300,screen(),0)
        assertEquals(0,region.merge(JSONArray(),JSONArray(listOf(node("bad",299,299),node("negative",-1,20)))).length())
    }
    @Test fun unrelatedAnimationDoesNotInvalidateStationaryLocalAnchors() {
        val before=screen();before.getJSONArray("nodes").put(node("Changing banner",500,20))
        val after=screen();after.getJSONArray("nodes").put(node("Another banner",500,20))
        assertTrue(FocusedTextRegion(100,200,300,300,before,0).valid(after,1))
    }
    @Test fun movedOrAmbiguousLocalAnchorsDoNotAuthorizeCropTargets() {
        val after=screen()
        val nodes=after.getJSONArray("nodes")
        for(i in 0 until nodes.length()) nodes.getJSONObject(i).put("bounds",JSONArray(listOf(310,400,320,410)))
        assertFalse(FocusedTextRegion(100,200,300,300,screen(),0).valid(after,1))
        val duplicates=screen();val duplicateNodes=duplicates.getJSONArray("nodes")
        for(i in 0 until duplicateNodes.length()) duplicateNodes.put(JSONObject(duplicateNodes.getJSONObject(i).toString()))
        assertFalse(FocusedTextRegion(100,200,300,300,screen(),0).valid(duplicates,1))
    }
}
