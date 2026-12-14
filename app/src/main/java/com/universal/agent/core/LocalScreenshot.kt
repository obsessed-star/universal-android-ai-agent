package com.universal.agent.core

import android.accessibilityservice.AccessibilityService
import android.content.ContentValues
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.provider.MediaStore
import android.provider.MediaStore.Images.Media
import androidx.annotation.RequiresApi
import com.universal.agent.control.AgentAccessibilityService
import com.universal.agent.security.CheckoutGuard
import com.universal.agent.security.CloudPrivacy
import kotlinx.coroutines.*
import org.json.JSONObject
import java.util.UUID
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** One locally approved capture. No model input, automatic sharing or overwrite. */
internal object LocalScreenshot {
    private const val folder = "Pictures/Orbit"
    private val privateLabel = Regex("""(?iu)\b(?:mhrs|e-?nab[ıi]z|tahlil|e-devlet|şifre|parola|password|ödeme|payment|checkout|one-time code|doğrulama kodu)\p{L}*\b""")

    internal fun eligible(screen: JSONObject, browserAddress: String = ""): Boolean {
        val pkg = screen.optString("package")
        if (pkg.isBlank() || screen.optInt("windowId", -1) < 0 || pkg.startsWith("tr.gov.saglik.") ||
            pkg == "com.android.systemui" || CloudPrivacy.blockedScreen(screen) || CheckoutGuard.isCheckout(screen)) return false
        if (privateLabel.containsMatchIn(browserAddress) || browserAddress.contains("turkiye.gov.tr", true)) return false
        val nodes = screen.optJSONArray("nodes") ?: return false
        return nodes.length() > 0 && (0 until nodes.length()).none { i ->
            val node = nodes.getJSONObject(i)
            privateLabel.containsMatchIn(node.optString("text") + " " + node.optString("description"))
        }
    }

    internal fun canCaptureApprovedWindow(api: Int): Boolean = api >= 34

    internal fun requireWindowCapture() {
        if (!canCaptureApprovedWindow(Build.VERSION.SDK_INT)) {
            throw TaskFailure(TaskResult.HUMAN_INTERVENTION_REQUIRED,
                "Orbit bu Android sürümünde yalnızca onaylanan pencereyi kaydedemiyor. Telefonun ekran görüntüsü kısayolunu kullanabilirsin.")
        }
    }

    suspend fun capture(service: AgentAccessibilityService, ensureActive: () -> Unit): String {
        requireWindowCapture()
        fun target(): JSONObject {
            ensureActive()
            val screen = service.snapshot()
            // The normal hierarchy redacts editable fields, including Chrome's address bar.
            val address = if (screen.optString("package") == ChromeTask.PACKAGE) {
                service.resolve("0").findAccessibilityNodeInfosByViewId("com.android.chrome:id/url_bar")
                    .firstOrNull { it.isVisibleToUser && !it.isPassword }?.text?.toString().orEmpty()
            } else ""
            if (!eligible(screen, address)) throw TaskFailure(TaskResult.UNSAFE_STATE,
                "Bu ekran gizli bilgi içerebilir. Ekran görüntüsü kaydedilmedi.")
            return screen
        }
        withTimeoutOrNull(3500) {
            while (service.foregroundPackage().isNullOrBlank() || service.agentInForeground()) delay(100)
            true
        } ?: error("Önceki uygulamaya dönülemedi.")
        delay(450)
        // Wait for the task-switch animation and the destination's initial layout.
        val first = target()
        val id = first.getInt("windowId")
        val before = withTimeoutOrNull(3000) {
            var prior = ScreenConsistency.signature(first)
            var same = 0
            var now: JSONObject
            do {
                delay(230)
                now = target()
                check(now.getInt("windowId")==id) { "Önceki uygulama değişti. Görüntü kaydedilmedi." }
                val current = ScreenConsistency.signature(now)
                same = if (prior==current) same+1 else 0
                prior = current
            } while(same < 2)
            now
        } ?: error("Görüntü için ekranın sabitlenmesi gerekiyor.")
        val signature = ScreenConsistency.signature(before)
        fun verifyTarget() {
            val current = target()
            check(current.getInt("windowId") == id && ScreenConsistency.signature(current) == signature) {
                "Ekran değişti. Görüntü kaydedilmedi."
            }
        }
        if (!service.approval.confirm("Bu pencerenin ekran görüntüsü kaydedilsin mi?\n" +
            "Uygulama: " + before.getString("package") + "\nAlbüm: $folder. Galeri yedeklemesi açıksa görüntü eşitlenebilir.")) {
            throw ActionDeclined()
        }
        delay(250)
        verifyTarget()
        // Never replace approved-window capture with whole-display capture.
        @Suppress("NewApi")
        val bitmap = windowCapture(service, id)
        try {
            verifyTarget()
            val name = "Orbit-" + UUID.randomUUID() + ".png"
            save(service, bitmap, name, ensureActive)
            return "Ekran görüntüsü kaydedildi • $folder/$name"
        } finally {
            bitmap.recycle()
        }
    }

    // Capture the approved app window only, excluding notification and accessibility overlays.
    @RequiresApi(34)
    private suspend fun windowCapture(service: AgentAccessibilityService, id: Int): Bitmap =
        suspendCancellableCoroutine { pending ->
            service.takeScreenshotOfWindow(id, service.mainExecutor, object : AccessibilityService.TakeScreenshotCallback {
                override fun onSuccess(result: AccessibilityService.ScreenshotResult) {
                    val buffer = result.hardwareBuffer
                    try {
                        if (!pending.isActive) return
                        val hw = checkNotNull(Bitmap.wrapHardwareBuffer(buffer, result.colorSpace))
                        val bitmap = try { checkNotNull(hw.copy(Bitmap.Config.ARGB_8888, false)) } finally { hw.recycle() }
                        if (pending.isActive) pending.resume(bitmap) else bitmap.recycle()
                    } catch (e: Exception) {
                        pending.resumeWithException(e)
                    } finally {
                        buffer.close()
                    }
                }
                override fun onFailure(errorCode: Int) {
                    pending.resumeWithException(IllegalStateException("Android görüntü alınmasına izin vermedi ($errorCode)."))
                }
            })
        }

    private suspend fun save(service: AgentAccessibilityService, bitmap: Bitmap, name: String,
                             checkSession: () -> Unit) = withContext(Dispatchers.IO) {
        val resolver = service.contentResolver
        val values = ContentValues().apply {
            put(Media.DISPLAY_NAME, name)
            put(Media.RELATIVE_PATH, folder)
            put(Media.MIME_TYPE, "image/png")
            put(Media.IS_PENDING, 1)
        }
        val uri = resolver.insert(Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values)
            ?: error("Galeriye kayıt başlatılamadı.")
        var published = false
        try {
            check(resolver.openOutputStream(uri)?.use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) } == true)
            val info = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, info) }
            check(info.outMimeType == "image/png" && info.outWidth == bitmap.width && info.outHeight == bitmap.height) {
                "Görüntü dosyası doğrulanamadı."
            }
            withContext(Dispatchers.Main.immediate) { checkSession() }
            ensureActive()
            check(resolver.update(uri, ContentValues().apply { put(Media.IS_PENDING, 0) }, null, null) == 1)
            published = true
        } finally {
            if (!published) runCatching { resolver.delete(uri, null, null) }
        }
    }
}
