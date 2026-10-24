package com.universal.agent

import com.universal.agent.control.StopOverlayPlacement
import org.junit.Assert.*
import org.junit.Test

class StopOverlayPlacementTest {
    @Test fun appCloseAtTopRightStaysUntouchedAndStopMovesElsewhere() {
        val point=StopOverlayPlacement.away(2688,1216,260,120,2580,110,2580,110)!!
        assertFalse(2580 in point.first..point.first+260 && 110 in point.second..point.second+120)
    }
    @Test fun swipeBoundingBoxCannotCrossTheRelocatedControl() {
        val point=StopOverlayPlacement.away(1080,2400,200,100,50,150,50,2100)!!
        assertTrue(point.first>58 || point.second+100<142 || point.second>2108)
        assertNull(StopOverlayPlacement.away(1080,2400,200,100,0,0,1079,2399))
        assertNull(StopOverlayPlacement.away(100,100,200,100,5,5,5,5))
    }
}
