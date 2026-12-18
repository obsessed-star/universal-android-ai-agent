package com.universal.agent

import com.universal.agent.core.ScopedPageTitle
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ScopedPageTitleTest {
    private val colors = "Open the display color mode and temperature page without changing anything"
    private fun screen(title: String, id: String, clickable: Boolean, action: String = "row", top: Int = 50, source: String = "") =
        JSONObject().put("package", "com.android.settings").put("height", 1000).put("nodes",
            JSONArray().put(JSONObject().put("text", title).put("viewId", id).put("id", "row")
                .put("actionId", action).put("clickable", clickable).put("source", source)
                .put("bounds", JSONArray(listOf(20,top,300,top+35)))))

    @Test fun seeingTheSettingCardIsNotOpeningItsPage() {
        val wanted = ScopedPageTitle.requested(colors, settings = true)
        assertTrue(wanted.contains("color mode and temperature"))
        assertNull(ScopedPageTitle.heading(screen("Display", "com.android.settings:id/toolbar_title", false), wanted))
        assertNull(ScopedPageTitle.heading(screen("Color mode & temperature", "", false, action = "container", top = 280), wanted))
        assertNull(ScopedPageTitle.heading(screen("Color mode & temperature", "", true), wanted))
        assertNull(ScopedPageTitle.heading(screen("Color mode & temperature", "", false, source = "ocr"), wanted))
        assertEquals("Color mode & temperature", ScopedPageTitle.heading(
            screen("Color mode & temperature", "com.android.settings:id/toolbar_title", false), wanted))
    }

    @Test fun explicitPageIsDifferentFromFindRowAndWorksOutsideSettings() {
        assertTrue(ScopedPageTitle.requested("Find the color temperature control", true).isEmpty())
        assertEquals(setOf("playback"), ScopedPageTitle.requested("Open the Playback page in YouTube", false))
        assertEquals(setOf("app languages"), ScopedPageTitle.requested("In Settings, under apps open the 'App languages' page", true))
    }
}
