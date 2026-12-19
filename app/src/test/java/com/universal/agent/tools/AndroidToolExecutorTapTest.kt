package com.universal.agent.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AndroidToolExecutorTapTest {
    @Test
    fun shouldPreferGestureTap_prefersGestureInWebView() {
        assertTrue(
            AndroidToolExecutor.shouldPreferGestureTap(
                inWebView = true,
                jumpedToAncestor = false,
                origWidth = 140,
                origHeight = 40,
                ancestorWidth = 140,
                ancestorHeight = 40
            )
        )
    }

    @Test
    fun shouldPreferGestureTap_prefersGestureForOversizedAncestor() {
        assertTrue(
            AndroidToolExecutor.shouldPreferGestureTap(
                inWebView = false,
                jumpedToAncestor = true,
                origWidth = 140,
                origHeight = 40,
                ancestorWidth = 900,
                ancestorHeight = 40
            )
        )
        assertTrue(
            AndroidToolExecutor.shouldPreferGestureTap(
                inWebView = false,
                jumpedToAncestor = true,
                origWidth = 140,
                origHeight = 40,
                ancestorWidth = 140,
                ancestorHeight = 300
            )
        )
    }

    @Test
    fun shouldPreferGestureTap_usesActionClickForNormalNativeControls() {
        assertFalse(
            AndroidToolExecutor.shouldPreferGestureTap(
                inWebView = false,
                jumpedToAncestor = false,
                origWidth = 140,
                origHeight = 48,
                ancestorWidth = 140,
                ancestorHeight = 48
            )
        )
        assertFalse(
            AndroidToolExecutor.shouldPreferGestureTap(
                inWebView = false,
                jumpedToAncestor = true,
                origWidth = 140,
                origHeight = 48,
                ancestorWidth = 220,
                ancestorHeight = 64
            )
        )
    }

    @Test
    fun shouldPreferGestureTap_rejectsEmptyOriginalBounds() {
        assertFalse(
            AndroidToolExecutor.shouldPreferGestureTap(
                inWebView = true,
                jumpedToAncestor = true,
                origWidth = 0,
                origHeight = 40,
                ancestorWidth = 900,
                ancestorHeight = 400
            )
        )
    }

    @Test
    fun isLaunchSystemOverlay_matchesPermissionAndInstallerPackages() {
        assertTrue(com.universal.agent.core.ScreenAgent.isLaunchSystemOverlay("com.android.permissioncontroller"))
        assertTrue(com.universal.agent.core.ScreenAgent.isLaunchSystemOverlay("com.google.android.permissioncontroller"))
        assertTrue(com.universal.agent.core.ScreenAgent.isLaunchSystemOverlay("com.android.packageinstaller"))
        assertFalse(com.universal.agent.core.ScreenAgent.isLaunchSystemOverlay("com.termux"))
        assertFalse(com.universal.agent.core.ScreenAgent.isLaunchSystemOverlay("com.android.settings"))
    }

    @Test
    fun isTerminalInputTarget_matchesTermuxAndTerminalViews() {
        assertTrue(com.universal.agent.control.AgentAccessibilityService.isTerminalInputTarget("com.termux", "", ""))
        assertTrue(com.universal.agent.control.AgentAccessibilityService.isTerminalInputTarget("org.app", "org.app:id/terminal_view", ""))
        assertTrue(com.universal.agent.control.AgentAccessibilityService.isTerminalInputTarget("org.app", "", "com.termux.view.TerminalView"))
        assertFalse(com.universal.agent.control.AgentAccessibilityService.isTerminalInputTarget("org.lineageos.jelly", "org.lineageos.jelly:id/url", "android.widget.EditText"))
    }

    @Test
    fun stripEnterMarker_detectsAndStripsTrailingEnter() {
        assertEquals(
            "echo ORBIT_TERMUX_OK" to true,
            com.universal.agent.control.AgentAccessibilityService.stripEnterMarker("echo ORBIT_TERMUX_OK\n")
        )
        assertEquals(
            "hello" to true,
            com.universal.agent.control.AgentAccessibilityService.stripEnterMarker("hello [ENTER]")
        )
        assertEquals(
            "search query" to true,
            com.universal.agent.control.AgentAccessibilityService.stripEnterMarker("search query <enter>")
        )
        assertEquals(
            "" to true,
            com.universal.agent.control.AgentAccessibilityService.stripEnterMarker("[enter]")
        )
        assertEquals(
            "plain text" to false,
            com.universal.agent.control.AgentAccessibilityService.stripEnterMarker("plain text")
        )
    }
}
