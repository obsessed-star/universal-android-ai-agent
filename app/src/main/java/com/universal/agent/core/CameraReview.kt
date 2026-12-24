package com.universal.agent.core

import android.content.Intent
import android.content.pm.PackageManager
import android.provider.MediaStore
import android.view.accessibility.AccessibilityNodeInfo
import com.universal.agent.control.AgentAccessibilityService
import com.universal.agent.tools.AndroidToolExecutor
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import org.json.JSONObject

/** Use the system camera's own review control. Never read a bitmap, scan the gallery or share media. */
internal object CameraReview {
    private val supported = setOf("com.android.camera", "com.google.android.GoogleCamera", "com.sec.android.app.camera")
    private val thumbnailIds = listOf("thumbnail","thumbnail_button","review_thumbnail","gallery_thumbnail")
    private val stillViewer = listOf("photo_view", "photo_viewer", "photo_view_pager", "photos_photopager_pager", "photo_pager")
    private val movie = listOf("video_view", "play_button", "video_player", "play_video")
    private fun handoff(message: String): Nothing = throw TaskFailure(TaskResult.HUMAN_INTERVENTION_REQUIRED, message)

    suspend fun open(service: AgentAccessibilityService, executor: AndroidToolExecutor, ensureActive: () -> Unit): String {
        ensureActive()
        val pm = service.packageManager
        val pkg = pm.resolveActivity(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA),
            PackageManager.MATCH_SYSTEM_ONLY)?.activityInfo?.packageName
        if (pkg !in supported || pkg == null) handoff("Couldn't identify the last photo button in the system camera.")
        val gallery = pm.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_GALLERY),
            PackageManager.MATCH_SYSTEM_ONLY)?.activityInfo?.packageName
        if (!service.approval.confirm("Open the latest capture on this phone? Zerage will not read or share the image.")) {
            throw ActionDeclined()
        }
        currentCoroutineContext().ensureActive()
        ensureActive()
        check(service.agentInForeground()) { "The screen changed during approval." }
        check(executor.execute("launch_app",JSONObject().put("package",pkg)).optBoolean("ok")) { "Couldn't open the camera." }
        fun current() = service.rootInActiveWindow?.takeIf { it.packageName == pkg && service.foregroundPackage() == pkg }
        fun control() = current()?.let { root ->
            thumbnailIds.flatMap { root.findAccessibilityNodeInfosByViewId("$pkg:id/$it") }.singleOrNull {
                it.packageName == pkg && it.isEnabled && it.isVisibleToUser && it.isClickable &&
                    !it.isEditable && !it.isPassword && !it.isCheckable
            }
        }
        repeat(26) {
            delay(180)
            ensureActive()
            val item = control() ?: return@repeat
            delay(200)
            ensureActive()
            val live = control()
            if (live == null || live != item || live.windowId != item.windowId ||
                !live.performAction(AccessibilityNodeInfo.ACTION_CLICK)) handoff("The camera preview changed.")
            repeat(18) {
                delay(200)
                ensureActive()
                val viewer = service.foregroundPackage()
                if (viewer != null && (viewer == pkg || viewer == gallery)) {
                    val root = service.rootInActiveWindow
                    if (root != null && root.packageName == viewer) {
                        fun visible(ids: List<String>) = ids.any { id ->
                            root.findAccessibilityNodeInfosByViewId("$viewer:id/$id").any { it.isVisibleToUser }
                        }
                        if (visible(movie)) handoff("The latest capture might be a video. Couldn't confirm a photo.")
                        if (visible(stillViewer) && !visible(thumbnailIds)) return "Opened the latest capture. Nothing was shared."
                    }
                }
            }
            handoff("Requested the camera preview. Couldn't confirm the latest capture was a photo.")
        }
        handoff("Couldn't find the latest capture button. Permissions stayed unchanged.")
    }
}
