package com.universal.agent

import com.universal.agent.core.FontSizeTask
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class FontSizeTaskTest {
    private val pkg = "com.android.settings"
    private val title = "$pkg:id/base_sink_page_primary_title"
    private val sizes = listOf("Küçük", "Varsayılan", "Büyük", "En büyük")
    private fun node(id: String, label: String, res: String = "") = JSONObject()
        .put("id", id).put("text", label).put("viewId", res).put("enabled", true)
    private fun screen(nodes: JSONArray) = JSONObject().put("package", pkg).put("windowId", 23).put("nodes", nodes)

    private fun font(status: String = "Varsayılan", options: List<String> = sizes): JSONObject {
        val nodes = JSONArray().put(node("0.1", "Yazı tipi", title))
            .put(node("0.2", "Yazı tipi boyutu"))
            .put(node("0.3", status, "$pkg:id/font_status"))
        options.forEachIndexed { i, text ->
            nodes.put(node("0.4.$i", "").put("description", text).put("clickable", true).put("checkable", true))
        }
        return screen(nodes)
    }

    @Test fun displayRequiresAnExactFontLabelAndVerifiedSystemHeading() {
        val row = node("0.2.1", "Yazı tipi", "android:id/title").put("actionId", "0.2")
        val display = screen(JSONArray().put(node("0.1", "Ekran", title))
            .put(node("0.2", "").put("clickable", true)).put(row))
        assertEquals("0.2.1", FontSizeTask.row(display, pkg))
        assertNull(FontSizeTask.heading(display, pkg))
        assertNull(FontSizeTask.row(display, "other"))
        row.put("text", "Yazı tipi ağırlığı")
        assertNull(FontSizeTask.row(display, pkg))
        row.put("text", "Font size").put("source", "ocr")
        assertNull(FontSizeTask.row(display, pkg))
    }

    @Test fun picksOnlyTheNextVerifiedSize() {
        assertEquals(FontSizeTask.Choice("0.4.2", "varsayılan", "büyük", 23), FontSizeTask.choice(font(), pkg))
        assertEquals("en büyük", FontSizeTask.choice(font("Büyük"), pkg)?.to)
        assertNull(FontSizeTask.choice(font("En büyük"), pkg))
        assertNull(FontSizeTask.choice(font("Bilinmiyor"), pkg))
        assertNull(FontSizeTask.choice(font(options = sizes.reversed()), pkg))
        assertNull(FontSizeTask.choice(font(options = sizes.dropLast(1)), pkg))
    }

    @Test fun contradictoryOrUntrustedEvidenceCannotChangeTheFont() {
        val stale = font()
        stale.getJSONArray("nodes").getJSONObject(3).put("checked", true)
        assertNull(FontSizeTask.choice(stale, pkg))
        assertNull(FontSizeTask.choice(font().put("package", "other"), pkg))
        val weight = font()
        weight.getJSONArray("nodes").getJSONObject(1).put("text", "Yazı tipi ağırlığı")
        assertNull(FontSizeTask.choice(weight, pkg))
    }

    @Test fun advancesOnlyADiscreteNonMaximalRange() {
        assertEquals(2f, FontSizeTask.next(1f, 0f, 5f))
        assertNull(FontSizeTask.next(5f, 0f, 5f))
        assertNull(FontSizeTask.next(1.5f, 0f, 5f))
        assertNull(FontSizeTask.next(1f, 0f, 100f))
        assertNull(FontSizeTask.next(Float.NaN, 0f, 7f))
    }
}
