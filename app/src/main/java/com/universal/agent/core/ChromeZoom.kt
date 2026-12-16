package com.universal.agent.core

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import com.universal.agent.control.AgentAccessibilityService
import com.universal.agent.tools.AndroidToolExecutor
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/** A single pinch on the current document. No persistent site or browser preference changes. */
internal object ChromeZoom {
    private data class Page(val window: Int, val frame: Rect, val address: String, val heights: Map<String, Int>)

    // Compare multiple unchanged, unclipped text anchors. Scrolling is not an increase in size.
    internal fun larger(before: Map<String, Int>, after: Map<String, Int>): Boolean {
        val ratios = before.mapNotNull { (key, h) ->
            after[key]?.takeIf { h > 0 }?.let { it.toFloat() / h }
        }.sorted()
        return ratios.size >= 2 && ratios.count { it >= 1.08f } >= 2 && ratios[(ratios.size-1)/2] >= 1.08f
    }

    private fun page(service: AgentAccessibilityService): Page? {
        val root = service.rootInActiveWindow?.takeIf { it.packageName == ChromeTask.PACKAGE } ?: return null
        val bar = root.findAccessibilityNodeInfosByViewId("com.android.chrome:id/url_bar")
            .singleOrNull { it.isVisibleToUser && !it.isFocused && !it.isPassword } ?: return null
        val address = bar.text?.toString()?.takeIf { it.isNotBlank() } ?: return null
        var frame: Rect? = null
        val anchors = mutableMapOf<String, Int>()
        val seen = mutableSetOf<String>()
        var budget = 280
        fun walk(node: AccessibilityNodeInfo, depth: Int, web: Boolean) {
            if (budget-- <= 0 || depth > 28 || node.packageName != ChromeTask.PACKAGE ||
                !node.isVisibleToUser || node.isPassword || node.isEditable) return
            val document = !web && node.className?.toString() == "android.webkit.WebView"
            if (document) {
                if (frame != null) return
                frame = Rect().also(node::getBoundsInScreen)
            }
            if (web && node.className?.toString() in setOf("android.widget.TextView","android.widget.Button",
                    "android.view.View") && node.childCount == 0) {
                val text = node.text?.toString().orEmpty()
                val rect = Rect().also(node::getBoundsInScreen)
                if (text.length in 4..300 && rect.height() >= 10 && rect.top > frame!!.top && rect.bottom < frame!!.bottom) {
                    if (seen.add(text)) anchors[text] = rect.height() else anchors.remove(text)
                }
            }
            for (j in 0 until node.childCount) {
                if (budget <= 0) break
                node.getChild(j)?.let { walk(it, depth+1, web || document) }
            }
        }
        walk(root, 0, false)
        val bounds = frame ?: return null
        val display = service.getSystemService(android.view.WindowManager::class.java).currentWindowMetrics.bounds
        if (!bounds.intersect(display) ||
            bounds.width() < 180 || bounds.height() < 200 || anchors.size < 2) return null
        return Page(root.windowId, bounds, address, anchors)
    }

    private suspend fun pinch(service: AccessibilityService, frame: Rect): Boolean =
        suspendCancellableCoroutine { continuation ->
            val cx = frame.exactCenterX()
            val cy = frame.exactCenterY()
            val radius = minOf(frame.width(),frame.height()) * .22f
            val builder = GestureDescription.Builder()
            for (sign in listOf(-1, 1)) {
                val path = Path().apply {
                    moveTo(cx + sign * radius, cy)
                    lineTo(cx + sign * radius * 1.36f, cy)
                }
                builder.addStroke(GestureDescription.StrokeDescription(path,0,420))
            }
            fun finish(ok: Boolean) { if (continuation.isActive) continuation.resume(ok) }
            if (!service.dispatchGesture(builder.build(), object : AccessibilityService.GestureResultCallback() {
                override fun onCompleted(gestureDescription: GestureDescription) = finish(true)
                override fun onCancelled(gestureDescription: GestureDescription) = finish(false)
            },null)) finish(false)
        }

    suspend fun enlarge(service: AgentAccessibilityService, executor: AndroidToolExecutor, ensureActive: () -> Unit): String {
        ensureActive()
        ChromeTask.run(ChromeTask.Action.OPEN, executor, service)
        delay(400)
        var sample = page(service)
        for (attempt in 1..8) {
            if (sample != null) break
            delay(320)
            ensureActive()
            sample = page(service)
        }
        val before = sample ?: error("No comparable text was found on this Chrome page.")
        if (!service.approval.confirm("Temporarily zoom in on this Chrome page?")) throw ActionDeclined()
        delay(250)
        currentCoroutineContext().ensureActive()
        ensureActive()
        // A carousel may change the text during approval. Re-sample the same native
        // Chrome window and address, then measure growth against the fresh sample.
        var current = page(service)
        for (attempt in 1..6) {
            if (current != null) break
            delay(200)
            ensureActive()
            current = page(service)
        }
        val live = current
        check(live != null && before.window==live.window && before.address==live.address &&
            before.frame.width()==live.frame.width() && Rect.intersects(before.frame,live.frame)) {
            "The Chrome page changed. Zoom was not applied."
        }
        check(withTimeoutOrNull(2200) { pinch(service, live.frame) } == true) { "Could not zoom in on the Chrome page." }
        repeat(10) {
            delay(220)
            ensureActive()
            val after = page(service)
            if (after != null && after.window == before.window && after.address == before.address &&
                larger(live.heights, after.heights)) return "Zoomed in on the Chrome page"
        }
        throw TaskFailure(TaskResult.HUMAN_INTERVENTION_REQUIRED,"Could not verify that the text on the page grew larger.")
    }
}
