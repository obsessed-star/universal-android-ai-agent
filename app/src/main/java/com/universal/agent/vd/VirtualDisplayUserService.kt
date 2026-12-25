package com.universal.agent.vd

import android.content.Context
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit
import kotlin.system.exitProcess

/**
 * Runs inside Shizuku's privileged shell process (UID 2000) to host a background
 * VirtualDisplay, launch apps into it, inject display-scoped input, and capture frames.
 */
class VirtualDisplayUserService : IVirtualDisplayService.Stub {
    private val serviceContext: Context?

    constructor() : super() {
        serviceContext = null
    }

    constructor(context: Context) : super() {
        serviceContext = context
    }

    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var handlerThread: HandlerThread? = null
    private var currentDisplayId: Int = -1

    override fun destroy() {
        destroyDisplay()
        exitProcess(0)
    }

    override fun createDisplay(width: Int, height: Int, dpi: Int): Int {
        destroyDisplay()
        val safeW = width.coerceIn(360, 1440)
        val safeH = height.coerceIn(640, 3200)
        val safeDpi = dpi.coerceIn(160, 640)
        val baseCtx = serviceContext
            ?: runCatching {
                Class.forName("android.app.ActivityThread")
                    .getMethod("currentApplication")
                    .invoke(null) as? Context
            }.getOrNull()
            ?: run {
                android.util.Log.w("ZerageVD", "Base Context unavailable")
                return -1
            }

        val shellCtx = runCatching {
            baseCtx.createPackageContext("com.android.shell", Context.CONTEXT_IGNORE_SECURITY)
        }.getOrElse {
            object : android.content.ContextWrapper(baseCtx) {
                override fun getPackageName(): String = "com.android.shell"
                override fun getOpPackageName(): String = "com.android.shell"
            }
        }

        val dm = runCatching {
            DisplayManager::class.java.getDeclaredConstructor(Context::class.java)
                .apply { isAccessible = true }
                .newInstance(shellCtx)
        }.getOrNull()
            ?: shellCtx.getSystemService(DisplayManager::class.java)
            ?: run {
                android.util.Log.w("ZerageVD", "DisplayManager unavailable (pkg=${shellCtx.packageName})")
                return -1
            }

        val thread = HandlerThread("ZerageVDReader").apply { start() }
        handlerThread = thread
        val reader = ImageReader.newInstance(safeW, safeH, PixelFormat.RGBA_8888, 2)
        imageReader = reader
        val baseFlags = DisplayManager.VIRTUAL_DISPLAY_FLAG_PUBLIC or
            DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY
        val trustedFlag = 1 shl 10 // VIRTUAL_DISPLAY_FLAG_TRUSTED (allowed for shell UID)
        val supportsTouch = 1 shl 6 // VIRTUAL_DISPLAY_FLAG_SUPPORTS_TOUCH
        val rotatesWithContent = 1 shl 7 // VIRTUAL_DISPLAY_FLAG_ROTATES_WITH_CONTENT
        val destroyOnRemoval = 1 shl 8 // VIRTUAL_DISPLAY_FLAG_DESTROY_CONTENT_ON_REMOVAL (prevents app jumping to display 0)
        val flagSets = listOf(
            "trusted+touch+rotate+destroy" to (baseFlags or trustedFlag or supportsTouch or rotatesWithContent or destroyOnRemoval),
            "trusted+destroy" to (baseFlags or trustedFlag or destroyOnRemoval),
            "trusted" to (baseFlags or trustedFlag),
            "base" to baseFlags
        )
        var vd: VirtualDisplay? = null
        for ((label, flags) in flagSets) {
            val attempt = runCatching {
                dm.createVirtualDisplay("ZerageVD", safeW, safeH, safeDpi, reader.surface, flags)
            }
            attempt.onFailure {
                android.util.Log.w("ZerageVD", "[$label] failed: ${it.javaClass.simpleName}: ${it.message}")
            }
            if (attempt.isSuccess) {
                vd = attempt.getOrNull()
                if (vd != null) {
                    android.util.Log.i("ZerageVD", "Created using [$label]")
                    break
                }
            }
        }
        if (vd == null) {
            destroyDisplay()
            return -1
        }
        virtualDisplay = vd
        currentDisplayId = vd.display?.displayId ?: -1
        android.util.Log.i("ZerageVD", "Created virtual display id=$currentDisplayId (${safeW}x${safeH}@${safeDpi})")
        return currentDisplayId
    }

    override fun destroyDisplay() {
        runCatching { virtualDisplay?.release() }
        virtualDisplay = null
        runCatching { imageReader?.close() }
        imageReader = null
        runCatching { handlerThread?.quitSafely() }
        handlerThread = null
        currentDisplayId = -1
    }

    override fun getDisplayId(): Int = currentDisplayId

    override fun launchApp(packageName: String): Boolean {
        val id = currentDisplayId
        if (id <= 0 || !VirtualDisplayController.isValidPackageName(packageName)) return false
        val script = "cmp=$(cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.LAUNCHER '$packageName' | tail -n 1); " +
            "[ -n \"\$cmp\" ] && am start --display $id -n \"\$cmp\""
        return execOk("sh", "-c", script)
    }

    override fun tap(x: Int, y: Int): Boolean {
        val id = currentDisplayId
        if (id <= 0) return false
        return execOk("input", "-d", id.toString(), "tap", x.coerceAtLeast(0).toString(), y.coerceAtLeast(0).toString())
    }

    override fun swipe(x1: Int, y1: Int, x2: Int, y2: Int, durationMs: Int): Boolean {
        val id = currentDisplayId
        if (id <= 0) return false
        val d = durationMs.coerceIn(80, 2000)
        return execOk(
            "input", "-d", id.toString(), "swipe",
            x1.coerceAtLeast(0).toString(), y1.coerceAtLeast(0).toString(),
            x2.coerceAtLeast(0).toString(), y2.coerceAtLeast(0).toString(),
            d.toString()
        )
    }

    override fun inputText(text: String): Boolean {
        val id = currentDisplayId
        if (id <= 0) return false
        val encoded = VirtualDisplayController.escapeForInputText(text)
        if (encoded.isEmpty()) return true
        return execOk("sh", "-c", "input -d $id text $encoded")
    }

    override fun keyEvent(keyCode: Int): Boolean {
        val id = currentDisplayId
        if (id <= 0) return false
        return execOk("input", "-d", id.toString(), "keyevent", keyCode.toString())
    }

    override fun capturePng(): ByteArray? {
        val reader = imageReader
        if (reader != null) {
            val fromReader = runCatching {
                val image = reader.acquireLatestImage() ?: return@runCatching null
                try {
                    val plane = image.planes[0]
                    val buffer = plane.buffer
                    val pixelStride = plane.pixelStride
                    val rowStride = plane.rowStride
                    val rowPadding = rowStride - pixelStride * image.width
                    val raw = Bitmap.createBitmap(
                        image.width + rowPadding / pixelStride,
                        image.height,
                        Bitmap.Config.ARGB_8888
                    )
                    raw.copyPixelsFromBuffer(buffer)
                    val cropped = if (rowPadding > 0) Bitmap.createBitmap(raw, 0, 0, image.width, image.height) else raw
                    val out = ByteArrayOutputStream()
                    cropped.compress(Bitmap.CompressFormat.PNG, 90, out)
                    if (cropped !== raw) raw.recycle()
                    cropped.recycle()
                    out.toByteArray()
                } finally {
                    image.close()
                }
            }.getOrNull()
            if (fromReader != null && fromReader.isNotEmpty()) return fromReader
        }
        val id = currentDisplayId
        if (id <= 0) return null
        return runCatching {
            val proc = ProcessBuilder("screencap", "-d", id.toString(), "-p").start()
            val bytes = proc.inputStream.readBytes()
            proc.waitFor(4, TimeUnit.SECONDS)
            bytes.takeIf { it.isNotEmpty() && proc.exitValue() == 0 }
        }.getOrNull()
    }

    private fun execOk(vararg cmd: String): Boolean = runCatching {
        val proc = ProcessBuilder(*cmd).redirectErrorStream(true).start()
        val done = proc.waitFor(5, TimeUnit.SECONDS)
        if (!done) {
            proc.destroyForcibly()
            false
        } else {
            proc.exitValue() == 0
        }
    }.getOrDefault(false)
}
