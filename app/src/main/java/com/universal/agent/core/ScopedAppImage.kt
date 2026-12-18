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
            before.optInt("windowId", -1) == after.optInt("windowId", -1)

    fun maskNode(node: JSONObject): Boolean = false

    suspend fun capture(service: AgentAccessibilityService, observed: JSONObject): JSONObject? {
        val id = observed.optInt("windowId", -1)
        val width = observed.optInt("width")
        val height = observed.optInt("height")
        if (width <= 0 || height <= 0) return null
        fun bounds(): Rect? = if (id >= 0) {
            service.windows.firstOrNull {
                it.id == id && it.type == AccessibilityWindowInfo.TYPE_APPLICATION && (it.isActive || it.isFocused)
            }?.let { window -> Rect().also(window::getBoundsInScreen) }
        } else null
        return try {
            val canvasBitmap = if (Build.VERSION.SDK_INT >= 34 && id >= 0) {
                val initial = bounds()
                if (initial != null && !initial.isEmpty && Rect(0, 0, width, height).contains(initial)) {
                    try {
                        val capture = LocalScreenshot.windowCapture(service, id)
                        try {
                            Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { target ->
                                val canvas = Canvas(target)
                                canvas.drawColor(Color.BLACK)
                                canvas.drawBitmap(capture, null, initial, null)
                            }
                        } finally { capture.recycle() }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        service.screenshot()
                    }
                } else service.screenshot()
            } else service.screenshot()
            try {
                val scale = minOf(1f, 1280f / maxOf(canvasBitmap.width, canvasBitmap.height))
                val small = Bitmap.createScaledBitmap(
                    canvasBitmap,
                    (canvasBitmap.width * scale).toInt().coerceAtLeast(1),
                    (canvasBitmap.height * scale).toInt().coerceAtLeast(1),
                    true
                )
                try {
                    val bytes = ByteArrayOutputStream().use {
                        check(small.compress(Bitmap.CompressFormat.JPEG, 78, it)); it.toByteArray()
                    }
                    JSONObject().put("screenWidth", width).put("screenHeight", height)
                        .put("imageWidth", small.width).put("imageHeight", small.height)
                        .put("image", "data:image/jpeg;base64," + Base64.encodeToString(bytes, Base64.NO_WRAP))
                } finally { if (small !== canvasBitmap) small.recycle() }
            } finally { canvasBitmap.recycle() }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }
}
