package com.universal.agent

import com.universal.agent.core.BrightnessTask
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class BrightnessTaskTest {
    private val pkg = "com.android.settings"
    private fun screen(label: String = "Parlaklık düzeyi", control: String = "zte_seekbar"): JSONObject {
        val title = JSONObject().put("text", "Ekran").put("viewId", "$pkg:id/base_sink_page_primary_title")
        val slider = JSONObject().put("description", label).put("viewId", "$pkg:id/$control")
            .put("id", "0.3.1").put("enabled", true)
        return JSONObject().put("package", pkg).put("nodes", JSONArray().put(title).put(slider))
    }

    @Test fun recognizesOnlyNamedBrightnessControlOnDisplayPage() {
        assertEquals("0.3.1", BrightnessTask.sliderId(screen(), pkg))
        assertEquals("0.3.1", BrightnessTask.sliderId(screen("Brightness level", "brightness_slider"), pkg))
        assertNull(BrightnessTask.sliderId(screen("Otomatik parlaklık"), pkg))
        assertNull(BrightnessTask.sliderId(screen(control = "font_seek_bar"), pkg))
        assertNull(BrightnessTask.sliderId(screen().put("package", "other"), pkg))
        for (heading in listOf("Ekran ve parlaklık", "Display & brightness")) {
            val oemPage = screen()
            oemPage.getJSONArray("nodes").getJSONObject(0).put("text", heading)
            assertEquals("0.3.1", BrightnessTask.sliderId(oemPage, pkg))
            oemPage.getJSONArray("nodes").getJSONObject(0).put("clickable", true)
            assertNull(BrightnessTask.sliderId(oemPage, pkg))
        }
        val otherPage = screen()
        otherPage.getJSONArray("nodes").getJSONObject(0).put("text", "Ses")
        assertNull(BrightnessTask.sliderId(otherPage, pkg))
    }

    @Test fun rejectsAmbiguousAndNonInteractiveControls() {
        for ((property, value) in listOf("source" to "ocr", "enabled" to false, "checkable" to true)) {
            val s = screen()
            s.getJSONArray("nodes").getJSONObject(1).put(property, value)
            assertNull(BrightnessTask.sliderId(s, pkg))
        }
        val s = screen()
        s.getJSONArray("nodes").put(screen().getJSONArray("nodes").getJSONObject(1).put("id", "0.4"))
        assertNull(BrightnessTask.sliderId(s, pkg))
    }

    @Test fun locatesOneThumbAndRejectsAmbiguousOrFlatTracks() {
        val line = IntArray(480) { when { it in 162..184 -> 0xffffff; it<191 -> 0x2b72ce; else -> 0x303030 } }
        assertEquals(173, BrightnessTask.thumb(List(3) { line },32))
        assertNull(BrightnessTask.thumb(List(3) { IntArray(480) },32))
        line[307]=0xffffff
        assertNull(BrightnessTask.thumb(List(3) { line },32))
    }

    @Test fun raisesASmallFractionOfTheRealSliderRange() {
        assertEquals(84f, BrightnessTask.next(0f, 100f, 82f, true))
        assertEquals(100f, BrightnessTask.next(0f, 100f, 99f, true))
        assertEquals(11f, BrightnessTask.next(5f, 25f, 10f, true))
        assertEquals(.52f, BrightnessTask.next(0f, 1f, .5f, false)!!, .0001f)
        assertNull(BrightnessTask.next(0f, 100f, 100f, true))
        assertNull(BrightnessTask.next(0f, 5f, 1f, true))
        assertNull(BrightnessTask.next(0f, 100f, Float.NaN, false))
        assertNull(BrightnessTask.next(0f, Float.POSITIVE_INFINITY, 20f, false))
        assertNull(BrightnessTask.next(10f, 2f, 7f, true))
    }
}
