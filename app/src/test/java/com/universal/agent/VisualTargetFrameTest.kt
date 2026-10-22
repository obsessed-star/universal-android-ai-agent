package com.universal.agent
import com.universal.agent.control.VisualTargetFrame
import org.junit.Assert.*
import org.junit.Test
class VisualTargetFrameTest {
    private fun frame(pixels:IntArray=IntArray(300*200){0xff556677.toInt()})=VisualTargetFrame("game",4,300,200,300,200,pixels)
    @Test fun animationOutsideTargetDoesNotMoveFixedIconButChangedTargetIsRejected() {
        val original=frame();val pixels=original.pixels.copyOf()
        for(y in 0 until 200) for(x in 200 until 300) pixels[y*300+x]=0xff000000.toInt()
        assertTrue(original.matchesTarget(frame(pixels),60,100))
        for(y in 60 until 140) for(x in 20 until 100) pixels[y*300+x]=0xffffffff.toInt()
        assertFalse(original.matchesTarget(frame(pixels),60,100))
    }
    @Test fun changedWindowOrientationAndOutOfBoundsNeverMatch() {
        val original=frame()
        assertFalse(original.matchesTarget(original.copy(window=5),60,100))
        assertFalse(original.matchesTarget(original.copy(pkg="other"),60,100))
        assertFalse(original.matchesTarget(original.copy(width=200,height=300),60,100))
        assertFalse(original.matchesTarget(original,-1,100))
    }
}
