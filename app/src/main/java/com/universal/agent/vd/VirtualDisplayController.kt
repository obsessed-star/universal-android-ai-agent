package com.universal.agent.vd

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.content.pm.ApplicationInfo
import android.os.IBinder
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import rikka.shizuku.Shizuku

/** Manages optional background VirtualDisplay sessions over Shizuku's UserService API. */
object VirtualDisplayController {
    private val PACKAGE_RE = Regex("^[a-zA-Z0-9._]+$")

    @Volatile
    private var binder: IVirtualDisplayService? = null

    @Volatile
    private var connection: ServiceConnection? = null

    @Volatile
    var activeDisplayId: Int = -1
        private set

    val isActive: Boolean
        get() = activeDisplayId > 0 && binder != null

    fun isValidPackageName(pkg: String): Boolean =
        pkg.length in 3..180 && PACKAGE_RE.matches(pkg) && !pkg.contains("..")

    /** Safe POSIX single-quoted token for `input -d <id> text <token>`. */
    fun escapeForInputText(raw: String): String {
        val cleaned = raw.replace("\r", "").replace("\n", "")
            .replace(" ", "%s")
        if (cleaned.isEmpty()) return ""
        return "'" + cleaned.replace("'", "'\"'\"'") + "'"
    }

    suspend fun startSession(
        context: Context,
        width: Int = 0,
        height: Int = 0,
        dpi: Int = 0
    ): Int {
        if (ShizukuBridge.state(context) != ShizukuBridge.State.READY) return -1
        val dm = context.resources.displayMetrics
        val targetW = if (width > 0) width else dm.widthPixels.coerceIn(720, 1440)
        val targetH = if (height > 0) height else dm.heightPixels.coerceIn(1280, 3200)
        val targetDpi = if (dpi > 0) dpi else dm.densityDpi.coerceIn(240, 640)
        val existing = binder
        val svc = if (existing != null && runCatching { existing.asBinder().isBinderAlive }.getOrDefault(false)) {
            existing
        } else {
            val deferred = CompletableDeferred<IVirtualDisplayService?>()
            val conn = object : ServiceConnection {
                override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
                    val iface = service?.let { IVirtualDisplayService.Stub.asInterface(it) }
                    binder = iface
                    deferred.complete(iface)
                }

                override fun onServiceDisconnected(name: ComponentName?) {
                    binder = null
                    activeDisplayId = -1
                    if (!deferred.isCompleted) deferred.complete(null)
                }
            }
            connection = conn
            val isDebug = (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
            val versionCode = runCatching {
                context.packageManager.getPackageInfo(context.packageName, 0).longVersionCode.toInt()
            }.getOrDefault(1)
            val args = Shizuku.UserServiceArgs(
                ComponentName(context.packageName, VirtualDisplayUserService::class.java.name)
            )
                .daemon(false)
                .processNameSuffix("zerage_vd")
                .debuggable(isDebug)
                .version(versionCode)
            val bound = runCatching { Shizuku.bindUserService(args, conn) }.isSuccess
            if (!bound) return -1
            withTimeoutOrNull(8_000L) { deferred.await() } ?: return -1
        }
        val id = runCatching { svc.createDisplay(targetW, targetH, targetDpi) }.getOrDefault(-1)
        activeDisplayId = if (id > 0) id else -1
        return activeDisplayId
    }

    fun stopSession() {
        runCatching { binder?.destroyDisplay() }
        activeDisplayId = -1
    }

    fun launchApp(packageName: String): Boolean =
        isActive && isValidPackageName(packageName) &&
            runCatching { binder?.launchApp(packageName) == true }.getOrDefault(false)

    fun tap(x: Int, y: Int): Boolean =
        isActive && runCatching { binder?.tap(x, y) == true }.getOrDefault(false)

    fun swipe(x1: Int, y1: Int, x2: Int, y2: Int, durationMs: Int = 300): Boolean =
        isActive && runCatching { binder?.swipe(x1, y1, x2, y2, durationMs) == true }.getOrDefault(false)

    fun inputText(text: String): Boolean =
        isActive && runCatching { binder?.inputText(text) == true }.getOrDefault(false)

    fun keyEvent(keyCode: Int): Boolean =
        isActive && runCatching { binder?.keyEvent(keyCode) == true }.getOrDefault(false)

    fun captureBitmap(): Bitmap? {
        if (!isActive) return null
        val png = runCatching { binder?.capturePng() }.getOrNull() ?: return null
        return runCatching { BitmapFactory.decodeByteArray(png, 0, png.size) }.getOrNull()
    }
}
