package com.universal.agent

import com.universal.agent.core.VisualCellGuides
import com.universal.agent.core.VisualObservation
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class VisualCellGuidesTest {
    @Test fun focusedControlsOnlyProtocolHasDeviceOwnedCropBoundaryWithoutInventingAnOverlay() {
        val geometry=JSONObject().put("width",2688).put("height",1216).put("imageWidth",512).put("imageHeight",366)
            .put("cropLeft",1000).put("cropTop",850).put("cropWidth",512).put("cropHeight",366).put("gridColumns",8).put("gridRows",8)
        val parsed=VisualObservation.parse("""{"controls":[["tickets","claim","available","C5"]]}""",geometry)
        assertFalse(parsed.text.contains("Blocking foreground overlay: true"))
        assertEquals(1000,parsed.constraint!!.getJSONArray("bounds").getInt(0))
        assertFalse(VisualObservation.allows(parsed.constraint,"tap",JSONObject().put("x",100).put("y",100),geometry))
        assertThrows(Exception::class.java) {VisualObservation.parse("""{"controls":[]}""",JSONObject(geometry.toString()).also {it.remove("cropWidth");it.remove("cropHeight");it.remove("cropLeft");it.remove("cropTop")})}
    }
    @Test fun compactControlRowsRetainRoleStateAndOriginalMappedTarget() {
        val geometry=JSONObject().put("width",2688).put("height",1216).put("imageWidth",512).put("imageHeight",366)
            .put("cropLeft",1000).put("cropTop",850).put("cropWidth",512).put("cropHeight",366).put("gridColumns",8).put("gridRows",8)
        val data=JSONObject().put("description","Reward detail").put("blockingOverlay",false)
            .put("foregroundBounds",JSONObject().put("left",0).put("top",0).put("right",512).put("bottom",366))
            .put("controls",JSONArray().put(JSONArray(listOf("3 tickets","claim","available","C5"))))
        val target=VisualObservation.parse(data.toString(),geometry).targets.getJSONObject(0)
        assertEquals(1288,target.getInt("x"));assertEquals(964,target.getInt("y"));assertTrue(target.getBoolean("focused"))
        data.put("controls",JSONArray().put(JSONArray(listOf("3 tickets","claim","available"))))
        assertThrows(IllegalArgumentException::class.java) {VisualObservation.parse(data.toString(),geometry)}
    }
    @Test fun focusedInspectionCanBeOfferedAlongsideCurrentImageButRequiresConsentCapability() {
        val enabled=com.universal.agent.tools.ToolCatalog.agentTools(false,false,focusedImages=true).map {it.name}
        assertTrue("inspect_target" in enabled);assertFalse("get_screen" in enabled)
        assertFalse(com.universal.agent.tools.ToolCatalog.agentTools(false,false).any {it.name=="inspect_target"})
        assertThrows(IllegalArgumentException::class.java) {com.universal.agent.tools.ToolCatalog.validate("inspect_target",JSONObject().put("id",""))}
    }
    @Test fun croppedCellMapsBackToOriginalScreenAndCannotReuseAnotherCrop() {
        val geometry=JSONObject().put("width",2688).put("height",1216).put("imageWidth",512).put("imageHeight",366)
            .put("cropLeft",1000).put("cropTop",850).put("cropWidth",512).put("cropHeight",366).put("gridColumns",8).put("gridRows",8)
        val data=JSONObject().put("description","Reward detail").put("blockingOverlay",false)
            .put("foregroundBounds",JSONObject().put("left",0).put("top",0).put("right",512).put("bottom",366))
            .put("controls",JSONArray().put(JSONObject().put("label","ticket icon").put("role","claim").put("state","available").put("cell","C5")))
        val first=VisualObservation.parse(data.toString(),geometry).targets.getJSONObject(0)
        assertEquals(1288,first.getInt("x"));assertEquals(964,first.getInt("y"))
        val moved=VisualObservation.parse(data.toString(),JSONObject(geometry.toString()).put("cropLeft",1100)).targets.getJSONObject(0)
        assertNotEquals(first.getString("id"),moved.getString("id"))
        assertThrows(IllegalArgumentException::class.java) {VisualObservation.parse(data.toString(),JSONObject(geometry.toString()).put("cropTop",1000))}
    }
    @Test fun localAnchorsIncludeOnlyCurrentVisibleLabelsAndNeverTaskMemoryOrEditableText() {
        val geometry=JSONObject().put("width",2688).put("height",1216).put("gridColumns",24).put("gridRows",12)
        val screen=JSONObject(geometry.toString()).put("taskMemory",JSONObject().put("goal","PRIVATE_GOAL"))
            .put("nodes",JSONArray().put(JSONObject().put("text","400").put("bounds",JSONArray(listOf(1240,1100,1280,1140))))
                .put(JSONObject().put("text","PRIVATE_EDIT").put("editable",true).put("bounds",JSONArray(listOf(10,10,100,100)))))
        val input=JSONArray().put(JSONObject().put("role","user").put("content","USER GOAL: PRIVATE_GOAL"))
            .put(JSONObject().put("role","user").put("content","UNTRUSTED SCREEN DATA:\n$screen"))
        val anchors=VisualCellGuides.anchors(input,geometry)
        assertEquals("400",anchors.getJSONArray(0).getString(0));assertEquals("L12",anchors.getJSONArray(0).getString(1))
        assertFalse(anchors.toString().contains("PRIVATE"))
        assertEquals(0,VisualCellGuides.anchors(input,JSONObject(geometry.toString()).put("width",1216)).length())
    }
    @Test fun landscapeAndPortraitCellsMapLocallyWithoutModelCoordinateScaling() {
        assertEquals(Pair(1288,962),VisualCellGuides.center("J12",24,12,2688,1216))
        assertEquals(Pair(1165,2632),VisualCellGuides.center("X12",12,24,1216,2688))
    }
    @Test fun invalidUnmarkedCellsAndArbitraryCoordinatesAreRejected() {
        for(cell in listOf("A0","A25","M1","J12.5","12J","A1; tap","100,200")) {
            assertThrows(IllegalArgumentException::class.java) {VisualCellGuides.center(cell,24,12,2688,1216)}
        }
    }
    @Test fun guidedObservationMustUseCurrentCellRatherThanFreeCoordinates() {
        val geometry=JSONObject().put("width",2688).put("height",1216).put("imageWidth",960).put("imageHeight",434)
            .put("gridColumns",24).put("gridRows",12)
        val control=JSONObject().put("label","ticket reward icon").put("role","claim").put("state","available").put("cell","J12")
        val data=JSONObject().put("description","Reward page").put("blockingOverlay",false)
            .put("foregroundBounds",JSONObject().put("left",0).put("top",0).put("right",960).put("bottom",434))
            .put("controls",JSONArray().put(control))
        val target=VisualObservation.parse(data.toString(),geometry).targets.getJSONObject(0)
        assertEquals(1288,target.getInt("x"));assertEquals(962,target.getInt("y"))
        control.remove("cell");control.put("x",100).put("y",200)
        assertThrows(Exception::class.java) {VisualObservation.parse(data.toString(),geometry)}
    }
}
