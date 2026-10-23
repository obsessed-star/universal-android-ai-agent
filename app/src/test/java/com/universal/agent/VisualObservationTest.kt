package com.universal.agent

import com.universal.agent.core.VisualObservation
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class VisualObservationTest {
    private val geometry=JSONObject().put("width",2000).put("height",1000)
    private fun observation(blocking:Boolean=true)=JSONObject().put("description","A promotional panel blocks the dimmed shop. Close X is in the foreground.")
        .put("blockingOverlay",blocking).put("foregroundBounds",JSONObject().put("left",200).put("top",100).put("right",900).put("bottom",900))
    private fun screen()=JSONObject(geometry.toString()).put("nodes",JSONArray().put(JSONObject().put("id","shop").put("text","Mağaza")
        .put("bounds",JSONArray(listOf(100,300,200,400)))).put(JSONObject().put("id","close").put("bounds",JSONArray(listOf(1700,100,1800,200)))))

    @Test fun foregroundOverlayRejectsBackgroundOcrTargetAndCoordinateButAllowsItsClose() {
        val (text,bounds)=VisualObservation.parse(observation().toString(),geometry)
        assertTrue(text.contains("Blocking foreground overlay: true"))
        assertFalse(VisualObservation.allows(bounds,"tap",JSONObject().put("id","shop"),screen()))
        assertFalse(VisualObservation.allows(bounds,"tap",JSONObject().put("x",150).put("y",350),screen()))
        assertTrue(VisualObservation.allows(bounds,"tap",JSONObject().put("id","close"),screen()))
        assertTrue(VisualObservation.allows(bounds,"press_back",JSONObject(),screen()))
        assertTrue(VisualObservation.allows(bounds,"get_screen",JSONObject(),screen()))
    }
    @Test fun noOverlayDoesNotRestrictOrdinaryNavigation() {
        val (_,bounds)=VisualObservation.parse(observation(false).toString(),geometry)
        assertNull(bounds)
        assertTrue(VisualObservation.allows(bounds,"tap",JSONObject().put("id","shop"),screen()))
    }
    @Test fun orientationChangeAndCrossBoundarySwipeCannotReuseOldOverlayGeometry() {
        val (_,bounds)=VisualObservation.parse(observation().toString(),geometry)
        assertFalse(VisualObservation.allows(bounds,"tap",JSONObject().put("id","close"),screen().put("width",1000).put("height",2000)))
        assertFalse(VisualObservation.allows(bounds,"swipe",JSONObject().put("x",500).put("y",500).put("endX",100).put("endY",500),screen()))
        assertFalse(VisualObservation.allows(bounds,"tap_sequence",JSONObject(),screen()))
    }
    @Test fun malformedOrOutsideFrameGeometryCannotAuthorizeAnAction() {
        val bad=observation();bad.getJSONObject("foregroundBounds").put("right",1001)
        assertThrows(IllegalArgumentException::class.java) {VisualObservation.parse(bad.toString(),geometry)}
        bad.getJSONObject("foregroundBounds").put("right",100)
        assertThrows(IllegalArgumentException::class.java) {VisualObservation.parse(bad.toString(),geometry)}
        bad.getJSONObject("foregroundBounds").put("right",900.5)
        assertThrows(IllegalArgumentException::class.java) {VisualObservation.parse(bad.toString(),geometry)}
    }
}
