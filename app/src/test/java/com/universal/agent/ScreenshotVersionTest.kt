package com.universal.agent

import com.universal.agent.core.LocalScreenshot
import org.junit.Assert.*
import org.junit.Test

class ScreenshotVersionTest {
    @Test fun olderAndroidMustNotFallBackToCapturingTheWholeDisplay() {
        for (version in 30..33) assertFalse(LocalScreenshot.canCaptureApprovedWindow(version))
        assertTrue(LocalScreenshot.canCaptureApprovedWindow(34))
        assertTrue(LocalScreenshot.canCaptureApprovedWindow(36))
    }
}