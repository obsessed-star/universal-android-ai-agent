package com.universal.agent

import com.universal.agent.core.VisualObservation
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class LocalCloseGroundingTest {
    private fun geometry()=JSONObject().put("width",2688).put("height",1216).put("cropLeft",1613).put("cropTop",0)
        .put("cropWidth",1075).put("cropHeight",364).put("navigationCorner","top_right")
    private fun local()=JSONObject().put("id","visual.local-close.2278.147").put("source","local-shape")
        .put("label","White diagonal X").put("role","close").put("state","unknown")
        .put("focused",true).put("shapeScore",0.89).put("width",2688).put("height",1216).put("x",2278).put("y",147)
    private fun observation()=VisualObservation.Observation("Crop\nCURRENT INFERRED VISUAL TARGETS: old",null,JSONArray()
        .put(JSONObject().put("id","visual.wrong-close").put("label","Close").put("role","close").put("state","available"))
        .put(JSONObject().put("id","visual.other").put("label","Other").put("role","navigate").put("state","unknown")))
    @Test fun modelCloseCoordinatesAreReplacedByDevicePixelsAndAmbiguityRemovesTheGuess() {
        val merged=VisualObservation.localClose(observation(),JSONArray().put(local()),geometry())
        assertEquals(1,merged.targets.length())
        assertEquals(2278,merged.targets.getJSONObject(0).getInt("x"))
        assertFalse(merged.text.contains("wrong-close"))
        assertEquals(0,VisualObservation.localClose(observation(),null,geometry()).targets.length())
        assertEquals(0,VisualObservation.localClose(observation(),JSONArray().put(local()).put(local()),geometry()).targets.length())
        assertEquals(2,VisualObservation.localClose(observation(),null,geometry().also {it.remove("navigationCorner")}).targets.length())
    }
    @Test fun wrongWindowGeometryAndOutOfCropLocalTargetsCannotAuthorizeATap() {
        assertThrows(IllegalArgumentException::class.java) {VisualObservation.localClose(observation(),JSONArray().put(local().put("x",100)),geometry())}
        assertThrows(IllegalArgumentException::class.java) {VisualObservation.localClose(observation(),JSONArray().put(local().put("width",1080)),geometry())}
    }
}
