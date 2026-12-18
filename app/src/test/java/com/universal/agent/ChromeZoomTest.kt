package com.universal.agent

import com.universal.agent.core.ChromeZoom
import org.junit.Assert.*
import org.junit.Test

class ChromeZoomTest {
    @Test fun requiresGrowthAcrossMultipleMatchingTextAnchors() {
        val sample = mapOf("one" to 100,"two" to 90, "three" to 120)
        assertTrue(ChromeZoom.larger(sample, mapOf("two" to 115, "one" to 126)))
        assertFalse(ChromeZoom.larger(sample, sample))
        assertFalse(ChromeZoom.larger(sample, mapOf("two" to 190, "four" to 240)))
        assertFalse(ChromeZoom.larger(sample, sample + ("two" to 180)))
    }
}
