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
    enum class LoopStatus { NONE, WARN_ESCALATE, BREAK }

    fun actionSignature(
        tool: String,
        args: JSONObject,
        targetViewId: String = "",
        targetText: String = ""
    ): String {
        if (tool == "swipe") {
            val dx = args.optInt("endX") - args.optInt("x")
            val dy = args.optInt("endY") - args.optInt("y")
            val dir = if (abs(dy) >= abs(dx)) {
                if (dy < 0) "up" else "down"
            } else {
                if (dx < 0) "left" else "right"
            }
            return "swipe:$dir"
        }
        if (tool in setOf("tap", "long_press", "hold_control")) {
            val key = targetViewId.trim()
                .ifBlank { targetText.trim().lowercase(java.util.Locale.ROOT).take(32) }
                .ifBlank { "${args.optInt("x") / 40},${args.optInt("y") / 40}" }
            return "$tool|$key"
        }
        if (tool == "type_text") {
            val field = targetViewId.trim().ifBlank { args.optString("id").trim() }
            val text = args.optString("text").trim().lowercase(java.util.Locale.ROOT).take(24)
            return "type_text|$field|$text"
        }
        return "$tool|${args.toString().take(48)}"
    }

    fun detectLoop(history: List<String>): LoopStatus {
        if (history.size < 2) return LoopStatus.NONE
        val last = history.last()
        var runLen = 1
        var i = history.size - 2
        while (i >= 0 && history[i] == last) {
            runLen++
            i--
        }
        if (last.startsWith("swipe:")) {
            if (runLen >= 6) return LoopStatus.BREAK
            if (runLen == 4) return LoopStatus.WARN_ESCALATE
        } else {
            if (runLen >= 3) return LoopStatus.BREAK
            if (runLen == 2) return LoopStatus.WARN_ESCALATE
        }
        for (p in 2..4) {
            if (history.size >= 2 * p + 1) {
                val tail = history.subList(history.size - (2 * p + 1), history.size)
                var periodic = true
                for (j in p until tail.size) {
                    if (tail[j] != tail[j - p]) {
                        periodic = false
                        break
                    }
                }
                if (periodic) return LoopStatus.BREAK
            }
            if (history.size >= 2 * p) {
                val prev = history.subList(history.size - 2 * p, history.size - p)
                val curr = history.subList(history.size - p, history.size)
                if (prev == curr) return LoopStatus.WARN_ESCALATE
            }
        }
        return LoopStatus.NONE
    }

    fun resolveLiveNodeId(
        nodes: org.json.JSONArray?,
        targetViewId: String,
        targetText: String
    ): String? {
        if (nodes == null) return null
        val list = ArrayList<JSONObject>(nodes.length())
        for (i in 0 until nodes.length()) {
            nodes.optJSONObject(i)?.let(list::add)
        }
        val viewId = targetViewId.trim()
        val text = targetText.trim()
        if (viewId.isNotBlank()) {
            list.firstOrNull { it.optString("viewId") == viewId }
                ?.optString("id")
                ?.takeIf { it.isNotBlank() }
                ?.let { return it }
            val resName = viewId.substringAfter(
                ":id/",
                missingDelimiterValue = if (!viewId.contains('/')) viewId else ""
            )
            if (resName.isNotBlank()) {
                val suffix = ":id/$resName"
                list.firstOrNull { it.optString("viewId").endsWith(suffix) }
                    ?.optString("id")
                    ?.takeIf { it.isNotBlank() }
                    ?.let { return it }
            }
        }
        if (text.isNotBlank()) {
            list.firstOrNull {
                it.optString("text").equals(text, true) ||
                    it.optString("description").equals(text, true)
            }?.optString("id")
                ?.takeIf { it.isNotBlank() }
                ?.let { return it }
        }
        return null
    }

    fun checkSequenceDurability(actions: List<RecordedAction>): DurabilityCheck {
        if (actions.size > 12) return DurabilityCheck(false, "sequence_too_long")
        val sigs = actions.map { action ->
            val args = runCatching { JSONObject(action.argsJson) }.getOrElse { JSONObject() }
            actionSignature(action.tool, args, action.targetViewId, action.targetText)
        }
        if (detectLoop(sigs) == LoopStatus.BREAK) {
            return DurabilityCheck(false, "repetitive_loop_sequence")
        }
        return DurabilityCheck(true, "clean_sequence")
    }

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

    private val INSTALL_EN_REGEX = Regex(
        """(?i)\b(?:download\s+and\s+install|install|download)\s+(?:the\s+)?([a-z][a-z0-9._-]{1,30})(?:\s+app|\s+apk)?\b"""
    )
    private val INSTALL_TR_REGEX = Regex(
        """(?i)\b([a-z][a-z0-9._-]{1,30})\s+(?:indir(?:ip)?\s+kur|yukle|y[uü]kle|kur)\b"""
    )
    private val NON_APP_NOUNS = setOf(
        "app", "apk", "file", "image", "photo", "video", "page", "link",
        "it", "this", "that", "the", "an", "and", "from", "to", "for", "new",
        "uygulama", "uygulamasi", "uygulaması", "program", "programi", "programı",
        "bi", "bir", "bitane", "tane", "sey", "şey", "dosya", "dosyasi",
        "alarm", "alarmi", "alarmı", "zamanlayici", "zamanlayıcı", "sayac", "sayaç",
        "kronometre", "hatirlatici", "hatırlatıcı", "saat", "timer", "reminder",
        "clock", "widget", "baglanti", "bağlantı", "wifi", "hotspot", "vpn",
        "sistem", "ayar", "duzen", "düzen", "plan"
    )

    private val namedInstall = Regex(
        """(?i:\b(?:download\s+and\s+install|install|download)\s+(?:the\s+)?)(?:["“]([\p{L}\p{N} ._-]{2,60})["”]|([A-Z][a-zA-Z0-9_-]+(?:\s+(?!(?:APK|App|From|And|Using)\b)[A-Z][a-zA-Z0-9_-]+){1,4})\b)"""
    )

    fun extractRequestedInstallApp(goal: String): String? {
        val firstLine = goal.lineSequence().firstOrNull().orEmpty().trim()
        if (firstLine.isBlank()) return null
        val named = namedInstall.find(firstLine)
        if (named != null && named.range.first <= (INSTALL_EN_REGEX.find(firstLine)?.range?.first ?: Int.MAX_VALUE)) {
            val label = named.groupValues.drop(1).firstOrNull { it.isNotBlank() }?.trim()?.lowercase(java.util.Locale.ROOT)
            if (label != null && label.substringBefore(' ') !in NON_APP_NOUNS) return label
        }
        val en = INSTALL_EN_REGEX.find(firstLine)?.groupValues?.get(1)?.lowercase(java.util.Locale.ROOT)
        if (en != null && en !in NON_APP_NOUNS) return en
        val tr = INSTALL_TR_REGEX.find(firstLine)?.groupValues?.get(1)?.lowercase(java.util.Locale.ROOT)
        if (tr != null && tr !in NON_APP_NOUNS) return tr
        return null
    }
}
