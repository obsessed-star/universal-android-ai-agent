package com.universal.agent

import com.universal.agent.core.KeyboardSizeTask
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class KeyboardSizeTaskTest {
    private fun title(id: String, text: String) = JSONObject().put("text", text).put("viewId", "android:id/title")
        .put("id", id).put("enabled", true)
    private fun button(id: String, description: String) = JSONObject().put("description", description)
        .put("id", id).put("enabled", true).put("clickable", true)
    private fun page(rows: JSONArray) = JSONObject().put("package", "com.google.android.inputmethod.latin")
        .put("windowId", 13).put("nodes", rows)
    private fun rows(summary: String = "Cihazla aynı") = JSONArray()
        .put(title("0.1", "Yazı tipi boyutu"))
        .put(JSONObject().put("id", "0.2").put("text", summary))
        .put(button("0.3.1", "Yazı tipi boyutunu küçült"))
        .put(button("0.3.2", "Yazı tipi boyutunu büyüt"))
        .put(button("0.4", "Cihazın yazı boyutunu kullan").put("enabled", false))
        .put(title("0.5", "Emoji boyutu"))
        .put(button("0.6.1", "Emoji boyutunu büyüt"))

    @Test fun preferencesMustBeAUniqueGboardRow() {
        val menu = JSONArray().put(title("0.8", "Tercihler"))
        assertEquals("0.8", KeyboardSizeTask.preferenceRow(page(menu)))
        assertNull(KeyboardSizeTask.preferenceRow(page(menu).put("package", "com.android.settings")))
        assertNull(KeyboardSizeTask.preferenceRow(page(menu.put(title("0.9", "Tercihler")))))
    }

    @Test fun bindsOnlyTheIncreaseButtonAndItsOwnSummary() {
        val expected = KeyboardSizeTask.Font(13, "Cihazla aynı", "0.3.2", true)
        assertEquals(expected, KeyboardSizeTask.font(page(rows())))
        assertEquals(expected.copy(summary = "Büyük"), KeyboardSizeTask.font(page(rows("Büyük"))))
        val capped = rows()
        capped.getJSONObject(3).put("enabled", false)
        assertEquals(expected.copy(enabled = false), KeyboardSizeTask.font(page(capped)))
    }

    @Test fun missingOrAmbiguousEvidenceCannotSelectEmojiOrDeviceFont() {
        val outside = rows()
        outside.getJSONObject(3).put("description", "Emoji boyutunu büyüt")
        outside.getJSONObject(6).put("description", "Yazı tipi boyutunu büyüt")
        assertNull(KeyboardSizeTask.font(page(outside)))
        val duplicate = rows()
        duplicate.getJSONObject(2).put("description", "Yazı tipi boyutunu büyüt")
        assertNull(KeyboardSizeTask.font(page(duplicate)))
        assertNull(KeyboardSizeTask.font(page(rows(""))))
        assertNull(KeyboardSizeTask.font(page(rows()).put("package", "com.android.settings")))
        val ocr = rows()
        ocr.getJSONObject(3).put("source", "ocr")
        assertNull(KeyboardSizeTask.font(page(ocr)))
    }
}
