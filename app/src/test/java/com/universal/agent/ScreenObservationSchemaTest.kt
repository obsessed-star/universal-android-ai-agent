package com.universal.agent

import com.universal.agent.grok.ScreenObservationSchema
import org.junit.Assert.*
import org.junit.Test

class ScreenObservationSchemaTest {
    @Test fun focusedPerceptionHasOnlyControlsAndCannotInventGlobalOverlayState() {
        val format=ScreenObservationSchema.format(true,false)
        assertEquals("json_schema",format.getString("type"))
        val spec=format.getJSONObject("json_schema");assertTrue(spec.getBoolean("strict"))
        val schema=spec.getJSONObject("schema")
        assertEquals(setOf("controls"),schema.getJSONObject("properties").keys().asSequence().toSet())
        val control=schema.getJSONObject("properties").getJSONObject("controls").getJSONObject("items")
        assertEquals(setOf("label","role","state","x","y"),control.getJSONObject("properties").keys().asSequence().toSet())
        assertFalse(control.getBoolean("additionalProperties"))
    }
    @Test fun fullGuidedImageRequiresAllOverlayFieldsButUsesCellsInsteadOfCoordinates() {
        val schema=ScreenObservationSchema.format(false,true).getJSONObject("json_schema").getJSONObject("schema")
        assertEquals(setOf("controls","description","blockingOverlay","foregroundBounds"),schema.getJSONObject("properties").keys().asSequence().toSet())
        val properties=schema.getJSONObject("properties").getJSONObject("controls").getJSONObject("items").getJSONObject("properties")
        assertTrue(properties.has("cell"));assertFalse(properties.has("x"));assertFalse(properties.has("y"))
    }
}
