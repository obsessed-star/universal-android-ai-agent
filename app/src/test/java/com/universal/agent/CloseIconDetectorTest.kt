package com.universal.agent

import com.universal.agent.control.CloseIconDetector
import org.junit.Assert.*
import org.junit.Test

class CloseIconDetectorTest {
    private fun image(kind:String,cx:Int=100,cy:Int=30):IntArray {
        val p=IntArray(200*120) {-0x1000000}
        for(y in -10..10) for(x in -10..10) {
            val ink=when(kind) {"x"->kotlin.math.abs(x-y)<=1 || kotlin.math.abs(x+y)<=1
                "plus"->kotlin.math.abs(x)<=1 || kotlin.math.abs(y)<=1
                "box"->true;else->false}
            if(ink) p[(cy+y)*200+cx+x]=-1
        }
        return p
    }
    @Test fun whiteDiagonalXIsLocatedByPixelsWithoutAnyGameCoordinates() {
        for(x in listOf(60,100,140,185)) {
            val icon=CloseIconDetector.find(200,120,image("x",x)).single()
            assertEquals(x,icon.x);assertEquals(30,icon.y);assertTrue(icon.score>=0.82)
        }
    }
    @Test fun plusInviteShapeFilledBlockAndBlankFrameAreNotCloseIcons() {
        for(kind in listOf("plus","box","blank")) assertTrue(CloseIconDetector.find(200,120,image(kind)).isEmpty())
    }
    @Test fun friendRailAndAmbiguousMultipleXsNeverProduceASingleCloseTarget() {
        assertTrue(CloseIconDetector.find(200,120,image("x",100,90)).isEmpty())
        val a=image("x",60);val b=image("x",140)
        val both=IntArray(a.size) {if(a[it]==-1 || b[it]==-1) -1 else -0x1000000}
        assertEquals(2,CloseIconDetector.find(200,120,both).size)
    }
}
