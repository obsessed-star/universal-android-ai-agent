package com.universal.agent.core

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.os.Build
import android.util.Base64
import android.view.accessibility.AccessibilityWindowInfo
import com.universal.agent.control.AgentAccessibilityService
import com.universal.agent.security.CheckoutGuard
import com.universal.agent.security.CloudPrivacy
import kotlinx.coroutines.CancellationException
import org.json.JSONObject
import java.io.ByteArrayOutputStream

/** Captures the entire approved app window; never falls back to capturing the device display. */
internal object ScopedAppImage {
    fun sameWindow(before: JSONObject, after: JSONObject): Boolean =
        before.optInt("windowId", -1) >= 0 && before.optString("package").isNotBlank() &&
            before.optString("package") == after.optString("package") &&
            before.optInt("windowId", -1) == after.optInt("windowId", -1) &&
            !CloudPrivacy.blockedScreen(after) && !CheckoutGuard.isCheckout(after) &&
            ScreenConsistency.signature(before) == ScreenConsistency.signature(after)

    fun maskNode(node: JSONObject): Boolean {
        val redacted = CloudPrivacy.forProvider(node)
        return node.optBoolean("editable") || node.optBoolean("password") ||
            listOf("text", "description", "stateDescription").any { node.optString(it) != redacted.optString(it) }
    }

    suspend fun capture(service: AgentAccessibilityService, observed: JSONObject): JSONObject? {
        if (Build.VERSION.SDK_INT < 34 || !LocalScreenshot.eligible(observed)) return null
        val id = observed.getInt("windowId")
        fun bounds(): Rect? = service.windows.firstOrNull {
            it.id == id && it.type == AccessibilityWindowInfo.TYPE_APPLICATION && (it.isActive || it.isFocused)
        }?.let { window -> Rect().also(window::getBoundsInScreen) }
        val initial = bounds() ?: return null
        val width = observed.getInt("width")
        val height = observed.getInt("height")
        if (initial.isEmpty || !Rect(0, 0, width, height).contains(initial)) return null
        return try {
            val capture = LocalScreenshot.windowCapture(service, id)
            try {
                val latest = service.snapshot(includeRecentOcr = false)
                if (!sameWindow(observed, latest) || bounds() != initial ||
                    capture.width != initial.width() || capture.height != initial.height()) return null
                val canvasBitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                try {
                    val canvas = Canvas(canvasBitmap)
                    canvas.drawColor(Color.BLACK)
                    canvas.drawBitmap(capture, null, initial, null)
                    val mask = Paint().apply { color = Color.BLACK }
                    val nodes = latest.getJSONArray("nodes")
                    for (i in 0 until nodes.length()) {
                        val node = nodes.getJSONObject(i)
                        if (!maskNode(node)) continue
                        val b = node.getJSONArray("bounds")
                        canvas.drawRect(b.getInt(0).toFloat(), b.getInt(1).toFloat(), b.getInt(2).toFloat(), b.getInt(3).toFloat(), mask)
                    }
                    val scale = minOf(1f, 1280f / maxOf(width, height))
                    val small = Bitmap.createScaledBitmap(canvasBitmap, (width * scale).toInt().coerceAtLeast(1),
                        (height * scale).toInt().coerceAtLeast(1), true)
                    try {
                        val bytes = ByteArrayOutputStream().use {
                            check(small.compress(Bitmap.CompressFormat.JPEG, 78, it)); it.toByteArray()
                        }
                        JSONObject().put("screenWidth", width).put("screenHeight", height)
                            .put("imageWidth", small.width).put("imageHeight", small.height)
                            .put("image", "data:image/jpeg;base64," + Base64.encodeToString(bytes, Base64.NO_WRAP))
                    } finally { if (small !== canvasBitmap) small.recycle() }
                } finally { canvasBitmap.recycle() }
            } finally { capture.recycle() }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }
}
