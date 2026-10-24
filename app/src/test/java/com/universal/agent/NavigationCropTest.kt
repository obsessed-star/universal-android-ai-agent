package com.universal.agent

import com.universal.agent.control.NavigationCrop
import com.universal.agent.tools.ToolCatalog
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class NavigationCropTest {
    @Test fun cornerMagnificationUsesActualOrientationAndStaysInsideTheDisplay() {
        for((width,height) in listOf(Pair(2688,1216),Pair(1080,2400))) for(corner in NavigationCrop.corners) {
            val (left,top,right,bottom)=NavigationCrop.bounds(corner,width,height)
            assertTrue(left>=0 && top>=0 && right<=width && bottom<=height && right>left && bottom>top)
            assertEquals(corner.endsWith("right"),right==width)
            assertEquals(corner.startsWith("bottom"),bottom==height)
        }
    }
    @Test fun missingImageCapabilityAndInventedCornerCannotInvokeTheTool() {
        assertFalse(ToolCatalog.agentTools(false).any {it.name=="inspect_navigation"})
        assertTrue(ToolCatalog.agentTools(true).any {it.name=="inspect_navigation"})
        ToolCatalog.validate("inspect_navigation",JSONObject().put("corner","top_right"))
        assertThrows(IllegalArgumentException::class.java) {ToolCatalog.validate("inspect_navigation",JSONObject().put("corner","close_button"))}
    }
}
