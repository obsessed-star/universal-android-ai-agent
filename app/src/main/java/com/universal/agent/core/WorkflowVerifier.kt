package com.universal.agent.core

import android.graphics.Bitmap
import com.universal.agent.storage.RecordedAction
import org.json.JSONObject
import kotlin.math.abs

/**
 * 4-layer local verification gate for self-learning workflows (0 extra API calls):
 * 1. Before/after UI + pixel luma diff
 * 2. Anti-dynamic-content durability filter
 * 3. Candidate vs verified promotion (handled by LearnedWorkflowStore)
 * 4. 2-strike auto-delete on failed replay (handled by LearnedWorkflowStore)
 */
object WorkflowVerifier {
    private const val SAMPLE_W = 24
    private const val SAMPLE_H = 48
    private const val LUMA_DELTA = 18

    private val GENERIC_VIEW_IDS = setOf(
        "android:id/text1",
        "android:id/text2",
        "android:id/title",
        "android:id/summary",
        "android:id/icon"
    )

    private val DYNAMIC_PATTERNS = Regex(
        """(?i)(play short|views\b|\bago\b|\bdakika\b|saat önce|saat once|gün önce|gun once|hafta önce|hafta once|beğeni|begeni|\byorum\b)"""
    )
    private val DYNAMIC_COUNT = Regex("""\b\d{2,}\b""")

    private val REPEATABLE_PRIMITIVES = setOf(
        "swipe", "press_back", "press_home", "launch_app", "open_settings", "local_screenshot"
    )

    private val VISUAL_FIRST_PACKAGES = setOf(
        "com.zhiliaoapp.musically",
        "com.ss.android.ugc.trill",
        "com.mobile.legends",
        "com.instagram.android",
        "com.snapchat.android"
    )

    private val SPACES = Regex("\\s+")

    fun hasRichUiTree(screen: JSONObject?): Boolean {
        if (screen == null) return false
        if (screen.optString("package") in VISUAL_FIRST_PACKAGES) return false
        val nodes = screen.optJSONArray("nodes") ?: return false
        var count = 0
        for (i in 0 until nodes.length()) {
            val n = nodes.optJSONObject(i) ?: continue
            val text = n.optString("text").trim()
            val desc = n.optString("description").trim()
            val viewId = n.optString("viewId").trim()
            val clickable = n.optBoolean("clickable")
            val editable = n.optBoolean("editable")
            val scrollable = n.optBoolean("scrollable")
            if ((text.isNotBlank() || desc.isNotBlank() || viewId.isNotBlank()) &&
                (clickable || editable || scrollable || viewId.isNotBlank())
            ) {
                count++
                if (count >= 4) return true
            }
        }
        return false
    }

    data class DurabilityCheck(val durable: Boolean, val reason: String)

    fun sampleLuma(bitmap: Bitmap): ByteArray? {
        if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) return null
        return runCatching {
            val scaled = Bitmap.createScaledBitmap(bitmap, SAMPLE_W, SAMPLE_H, false)
            try {
                val pixels = IntArray(SAMPLE_W * SAMPLE_H)
                scaled.getPixels(pixels, 0, SAMPLE_W, 0, 0, SAMPLE_W, SAMPLE_H)
                ByteArray(pixels.size) { i ->
                    val c = pixels[i]
                    val r = (c shr 16) and 0xFF
                    val g = (c shr 8) and 0xFF
                    val b = c and 0xFF
                    ((r * 77 + g * 150 + b * 29) shr 8).toByte()
                }
            } finally {
                if (scaled !== bitmap && !scaled.isRecycled) scaled.recycle()
            }
        }.getOrNull()
    }

    fun pixelDiffRatio(before: ByteArray?, after: ByteArray?): Double {
        if (before == null || after == null || before.isEmpty() || before.size != after.size) return 0.0
        var changed = 0
        for (i in before.indices) {
            val a = before[i].toInt() and 0xFF
            val b = after[i].toInt() and 0xFF
            if (abs(a - b) >= LUMA_DELTA) changed++
        }
        return changed.toDouble() / before.size.toDouble()
    }

    private fun uiSignatures(screen: JSONObject): List<String> {
        val nodes = screen.optJSONArray("nodes") ?: return emptyList()
        val out = ArrayList<String>(minOf(nodes.length(), 60))
        for (i in 0 until nodes.length()) {
            val n = nodes.optJSONObject(i) ?: continue
            val text = n.optString("text").trim()
            val desc = n.optString("description").trim()
            val viewId = n.optString("viewId").trim()
            if (text.isEmpty() && desc.isEmpty() && viewId.isEmpty()) continue
            val bounds = n.optJSONArray("bounds")?.toString().orEmpty()
            out.add("$viewId|$text|$desc|$bounds")
            if (out.size >= 60) break
        }
        return out
    }

    fun uiTreeChanged(before: JSONObject?, after: JSONObject?): Boolean {
        if (before == null || after == null) return false
        if (before.optString("package") != after.optString("package")) return true
        if (before.optInt("windowId", -1) != after.optInt("windowId", -1)) return true
        val a = uiSignatures(before).groupingBy { it }.eachCount()
        val b = uiSignatures(after).groupingBy { it }.eachCount()
        val keys = a.keys + b.keys
        var diff = 0
        for (k in keys) {
            diff += abs((a[k] ?: 0) - (b[k] ?: 0))
            if (diff >= 2) return true
        }
        return false
    }

    fun screenChanged(
        beforeUi: JSONObject?,
        afterUi: JSONObject?,
        beforeLuma: ByteArray?,
        afterLuma: ByteArray?,
        pixelThreshold: Double = 0.03
    ): Boolean {
        if (beforeUi == null && afterUi == null && beforeLuma == null && afterLuma == null) return false
        if (uiTreeChanged(beforeUi, afterUi)) return true
        return pixelDiffRatio(beforeLuma, afterLuma) >= pixelThreshold
    }

    fun checkDurability(action: RecordedAction, stepGoal: String): DurabilityCheck {
        if (action.tool in REPEATABLE_PRIMITIVES) {
            return DurabilityCheck(true, "repeatable_primitive")
        }
        if (action.tool in setOf("tap", "long_press", "hold_control")) {
            val text = action.targetText.trim()
            val viewId = action.targetViewId.trim()
            val hasStableViewId = viewId.isNotBlank() && viewId !in GENERIC_VIEW_IDS
            val isDynamicText = text.length > 28 ||
                text.split(SPACES).count { it.isNotBlank() } > 4 ||
                DYNAMIC_PATTERNS.containsMatchIn(text)
            if (text.isNotBlank() && isDynamicText && !hasStableViewId) {
                return DurabilityCheck(false, "dynamic_content_target")
            }
            if (text.isNotBlank() && DYNAMIC_COUNT.containsMatchIn(text) && !hasStableViewId) {
                return DurabilityCheck(false, "dynamic_count_target")
            }
            if (text.isBlank() && !hasStableViewId) {
                return DurabilityCheck(false, "unlabeled_coordinate_tap")
            }
            return DurabilityCheck(true, "stable_control")
        }
        return DurabilityCheck(true, "recorded_action")
    }
}
