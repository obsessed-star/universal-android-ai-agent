package com.universal.agent

import com.universal.agent.core.ScopedAppImage
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScopedAppImageTest {
    private fun node(label: String) = JSONObject().put("id", "0").put("text", label)
    private fun screen(pkg: String = "sample.app", window: Int = 4, node: JSONObject = node("Settings")) =
        JSONObject().put("package", pkg).put("windowId", window).put("nodes", JSONArray().put(node))

    @Test fun onlyUnchangedWindowIsApproved() {
        val before = screen()
        assertTrue(ScopedAppImage.sameWindow(before, screen()))
        assertFalse(ScopedAppImage.sameWindow(before, screen(pkg = "other.app")))
        assertFalse(ScopedAppImage.sameWindow(before, screen(window = 5)))
        assertFalse(ScopedAppImage.sameWindow(before, screen(node = node("Other page"))))
    }

    @Test fun secretBearingScreenIsRejected() {
        val secret = screen(node = node("Verification code"))
        assertFalse(ScopedAppImage.sameWindow(secret, secret))
        val password = screen(node = node("").put("password", true))
        assertFalse(ScopedAppImage.sameWindow(password, password))
    }

    @Test fun masksFieldsAndRedactedText() {
        assertTrue(ScopedAppImage.maskNode(node("Editable").put("editable", true)))
        assertTrue(ScopedAppImage.maskNode(node("person@example.com")))
        assertTrue(ScopedAppImage.maskNode(node("5555 5555 5555 5555")))
        assertFalse(ScopedAppImage.maskNode(node("Display")))
    }
}
