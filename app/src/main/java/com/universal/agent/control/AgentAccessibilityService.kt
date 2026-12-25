package com.universal.agent.control

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.app.KeyguardManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Path
import android.graphics.Rect
import android.hardware.display.DisplayManager
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import com.universal.agent.core.AgentController
import com.universal.agent.core.AgentState
import com.universal.agent.security.ApprovalGate
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class AgentAccessibilityService : AccessibilityService() {
    companion object {
        @Volatile private var reference = java.lang.ref.WeakReference<AgentAccessibilityService>(null)
        var instance: AgentAccessibilityService?
            get() = reference.get()
            private set(value) { reference = java.lang.ref.WeakReference(value) }

        internal fun isTerminalInputTarget(pkg: String, viewId: String, className: String): Boolean =
            pkg.equals("com.termux", ignoreCase = true) ||
                viewId.contains("terminal", ignoreCase = true) ||
                className.contains("TerminalView", ignoreCase = true)

        private val ENTER_MARKER = Regex("""(?i)(?:\r?\n|\\r\\n|\\n|\s*(?:\[enter\]|<enter>))\s*$""")

        internal fun stripEnterMarker(raw: String): Pair<String, Boolean> {
            if (!ENTER_MARKER.containsMatchIn(raw)) return raw to false
            return ENTER_MARKER.replace(raw, "") to true
        }
    }
    val approval by lazy { ApprovalGate(this) }
    private var stopView: android.widget.Button? = null
    // Local, explicitly enabled replay only. Never put image bytes into a model observation.
    internal var recordGameFrames = false
    internal var gameFrame: ByteArray? = null
    internal var dailyTitles: Set<String>? = null
    private val screenReader=lazy { LocalScreenReader() }
    private var visualFrame:JSONObject?=null
    private var visualAt=0L
    private var focusedTextRegion:FocusedTextRegion?=null
    fun focusText(left:Int,top:Int,width:Int,height:Int,screen:JSONObject) {
        focusedTextRegion=FocusedTextRegion(left,top,width,height,JSONObject(screen.toString()),android.os.SystemClock.elapsedRealtime())
    }
    var targetFrame:VisualTargetFrame?=null
        private set
    fun visualTargetFrame(bitmap:Bitmap,pkg:String,window:Int):VisualTargetFrame {
        val scale=minOf(1f,960f/maxOf(bitmap.width,bitmap.height))
        val small=Bitmap.createScaledBitmap(bitmap,(bitmap.width*scale).toInt(),(bitmap.height*scale).toInt(),true)
        val pixels=IntArray(small.width*small.height)
        small.getPixels(pixels,0,small.width,0,0,small.width,small.height)
        val frame=VisualTargetFrame(pkg,window,bitmap.width,bitmap.height,small.width,small.height,pixels)
        if(small!==bitmap) small.recycle()
        return frame
    }
    fun stopOverlayContains(x:Int,y:Int):Boolean=stopView?.let {view->
        val p=IntArray(2);view.getLocationOnScreen(p)
        x in p[0] until p[0]+view.width && y in p[1] until p[1]+view.height
    } ?: false
    /** A task must never run without the stop control, even if Android revokes the window token. */
    fun showStop(): Boolean {
        if (instance !== this) return false
        if (stopView != null) return true
        val button = android.widget.Button(this).apply { text = "■ Stop"; textSize = 12f; setOnClickListener { AgentController.stop(); hideStop() } }
        try {
            getSystemService(android.view.WindowManager::class.java).addView(button, android.view.WindowManager.LayoutParams(
                android.view.WindowManager.LayoutParams.WRAP_CONTENT, android.view.WindowManager.LayoutParams.WRAP_CONTENT,
                android.view.WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON, android.graphics.PixelFormat.TRANSLUCENT
            ).apply { gravity = android.view.Gravity.TOP or android.view.Gravity.END; y = 40 })
        } catch (_: RuntimeException) {
            return false
        }
        stopView = button
        return true
    }
    internal fun showScopedSharingActive(layoutOnly:Boolean=false) {
        (stopView as? android.widget.Button)?.apply {
            text = if(layoutOnly) "Live layout · Stop" else "Image sharing · Stop"
            contentDescription = "Image sharing active for this task. Stop task and image sharing."
        }
    }
    internal fun clearScopedSharingIndicator() {
        (stopView as? android.widget.Button)?.takeIf { it.text=="Image sharing · Stop" || it.text=="Live layout · Stop" }?.apply {
            text = "Stop"
            contentDescription = "Stop this task"
        }
    }
    fun hideStop() { stopView?.let { runCatching { getSystemService(android.view.WindowManager::class.java).removeView(it) } }; stopView = null }
    override fun onServiceConnected() { super.onServiceConnected(); instance = this; AgentState.connected.value = true }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) { /* No passive logging or screen collection. */ }
    override fun onInterrupt() { if(instance === this) AgentController.stop() }
    private fun detach() {
        // A late callback from an older binding must not clear a newer connection.
        if(instance === this) {
            AgentController.endAccessSession()
            instance = null; AgentState.connected.value = false
        }
        approval.cancel(); hideStop()
    }
    override fun onUnbind(intent: android.content.Intent?): Boolean { detach(); return super.onUnbind(intent) }
    override fun onDestroy() { detach();if(screenReader.isInitialized()) screenReader.value.close(); super.onDestroy() }
    fun unlocked() = !(getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager).isKeyguardLocked

    private fun foregroundWindow():AccessibilityWindowInfo? {
        val vdId = com.universal.agent.vd.VirtualDisplayController.activeDisplayId
        if (vdId > 0 && com.universal.agent.vd.VirtualDisplayController.isActive) {
            val vdApps = runCatching { windowsOnAllDisplays.get(vdId) }.getOrNull()
                ?.filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
            if (!vdApps.isNullOrEmpty()) {
                return vdApps.firstOrNull { it.isFocused } ?: vdApps.firstOrNull { it.isActive } ?: vdApps.lastOrNull()
            }
        }
        val apps=windows.filter {it.type==AccessibilityWindowInfo.TYPE_APPLICATION}
        return apps.firstOrNull {it.isFocused} ?: apps.firstOrNull {it.isActive}
    }
    private fun applicationRoot(): AccessibilityNodeInfo {
        val appWindow = foregroundWindow()
        val root = appWindow?.root ?: rootInActiveWindow ?: throw com.universal.agent.core.ScreenUnavailableException("The screen’s accessibility tree is unavailable.")
        if (!root.refresh()) throw com.universal.agent.core.ScreenUnavailableException("The active window is no longer accessible.")
        check(root.packageName?.toString() != packageName) { "Zerage is in the foreground. Waiting for the task app." }
        return root
    }
    fun foregroundPackage():String? = (foregroundWindow()?.root ?: rootInActiveWindow)?.packageName?.toString()
    fun agentInForeground():Boolean = foregroundPackage()==packageName

    suspend fun clickTextInAnyWindow(label: String): Boolean {
        val target = label.trim()
        if (target.isEmpty()) return false
        for (win in windows.reversed()) {
            val root = runCatching { win.root }.getOrNull() ?: continue
            val winPkg = root.packageName?.toString().orEmpty()
            if (winPkg == packageName) continue
            fun findMatching(node: AccessibilityNodeInfo, depth: Int): AccessibilityNodeInfo? {
                if (depth > 20 || !node.refresh() || !node.isVisibleToUser) return null
                val t = node.text?.toString().orEmpty().trim()
                val d = node.contentDescription?.toString().orEmpty().trim()
                if (t.equals(target, ignoreCase = true) || d.equals(target, ignoreCase = true)) {
                    return node
                }
                for (i in 0 until node.childCount) {
                    val child = node.getChild(i) ?: continue
                    val hit = findMatching(child, depth + 1)
                    if (hit != null) return hit
                }
                return null
            }
            val hit = findMatching(root, 0) ?: continue
            val b = Rect().also { hit.getBoundsInScreen(it) }
            if (hit.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
            if (!b.isEmpty && gesture(b.exactCenterX(), b.exactCenterY())) return true
            var p = hit.parent
            while (p != null && !p.isClickable) p = p.parent
            if (p != null && p.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
        }
        return false
    }

    private fun screenBounds(): Rect {
        val bounds = runCatching { getSystemService(android.view.WindowManager::class.java).currentWindowMetrics.bounds }.getOrNull()
        return if (bounds != null && !bounds.isEmpty) bounds else Rect(0, 0, resources.displayMetrics.widthPixels, resources.displayMetrics.heightPixels)
    }
    fun snapshot(includeRecentOcr: Boolean = true): JSONObject {
        check(unlocked()) { "Your phone is locked. Unlock it to continue." }
        val root = applicationRoot()
        val pkg = root.packageName?.toString().orEmpty()
        check(pkg != packageName) { "Zerage cannot read its own screen. Switch to another app." }
        val items = JSONArray()
        var count = 0
        fun walk(node: AccessibilityNodeInfo, path: String, depth: Int) {
            if(!node.refresh()) return
            if (count >= 180 || depth > 24 || !node.isVisibleToUser) return
            val bounds = Rect().also { node.getBoundsInScreen(it) }
            // Passwords and editable values are never included in cloud observations.
            val hidden = com.universal.agent.security.UiRedaction.hide(node.isPassword,node.isEditable,pkg,node.viewIdResourceName.orEmpty(),node.text?.toString().orEmpty())
            val text = if (hidden) "[gizli alan]" else node.text?.toString().orEmpty().take(220)
            val desc = if (hidden) "" else node.contentDescription?.toString().orEmpty().take(160)
            if (text.isNotEmpty() || desc.isNotEmpty() || node.isClickable || node.isEditable || node.isScrollable) {
                items.put(JSONObject().put("id", path).put("text", text).put("description", desc)
                    .put("viewId", node.viewIdResourceName ?: "").put("clickable", node.isClickable).put("heading", node.isHeading)
                    .put("editable", node.isEditable).put("password", node.isPassword).put("scrollable", node.isScrollable)
                    .put("longClickable",node.isLongClickable || node.actionList.any { it.id==AccessibilityNodeInfo.ACTION_LONG_CLICK })
                    .put("dragSource",android.os.Build.VERSION.SDK_INT>=32 &&
                        node.actionList.any { it.id==AccessibilityNodeInfo.AccessibilityAction.ACTION_DRAG_START.id })
                    .put("scrollForward", node.isScrollable && node.actionList.any { it.id == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD })
                    .put("scrollBackward", node.isScrollable && node.actionList.any { it.id == AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD })
                    .put("checked", node.isChecked).put("checkable", node.isCheckable)
                    .put("enabled", node.isEnabled).put("selected", node.isSelected)
                    .put("stateDescription", if(hidden) "" else node.stateDescription?.toString().orEmpty().take(160))
                    .put("bounds", JSONArray(listOf(bounds.left, bounds.top, bounds.right, bounds.bottom))))
                count++
            }
            for (i in 0 until node.childCount) node.getChild(i)?.let { walk(it, "$path.$i", depth + 1) }
        }
        walk(root, "0", 0)
        for(i in 0 until items.length()) {
            val item=items.getJSONObject(i)
            item.put("actionId",UiActionTargets.resolve(items,item.getString("id"),(64*resources.displayMetrics.density).toInt()))
        }
        val b = screenBounds()
        val screen=JSONObject().put("package", pkg).put("windowId", root.windowId).put("width", b.width()).put("height", b.height()).put("nodes", items)
        visualFrame?.takeIf { includeRecentOcr && it.optString("package")==pkg && it.optInt("windowId")==root.windowId && android.os.SystemClock.elapsedRealtime()-visualAt<2000 }?.let { frame ->
            val ocr=frame.getJSONArray("nodes")
            for(i in 0 until ocr.length()) items.put(ocr.getJSONObject(i))
            screen.put("observationMode","on-device OCR").put("width",frame.getInt("width")).put("height",frame.getInt("height"))
        }
        return screen
    }
    /** Reads a separate crop copy: the recognizer owns and recycles only that copy. */
    suspend fun readLocalCrop(bitmap:Bitmap):JSONArray = screenReader.value.read(bitmap.copy(Bitmap.Config.ARGB_8888,false))

    suspend fun observe(forceVisual:Boolean=false):JSONObject {
        val initial=snapshot()
        val nodes=initial.getJSONArray("nodes")
        val native=(0 until nodes.length()).map { nodes.getJSONObject(it) }.filter { it.optString("source") !in setOf("ocr","local-shape") }
        val sparse=native.size<5 && native.none { it.optBoolean("password") || it.optBoolean("editable") }
        if(!sparse) return initial
        if(!forceVisual && initial.optString("observationMode")=="on-device OCR") return initial
        // screenshot() already serializes captures and applies the platform interval.
        // A second 601ms OCR throttle needlessly delayed each fresh action check.
        val bitmap: Bitmap
        val width: Int
        val height: Int
        val frame: VisualTargetFrame
        val crop: Bitmap?
        var recorded: ByteArray? = null
        var recognized: JSONArray
        val region = focusedTextRegion
        var focusStatus: String
        try {
            bitmap = screenshot()
            // screenshot() excludes our floating control, preserving underlying app icons.
            width = bitmap.width; height = bitmap.height
            frame = visualTargetFrame(bitmap, initial.getString("package"), initial.getInt("windowId"))
            crop = region?.takeIf { it.sameWindow(initial, android.os.SystemClock.elapsedRealtime()) }?.let {
                val part = Bitmap.createBitmap(bitmap, it.left, it.top, it.width, it.height)
                if (part === bitmap) part.copy(Bitmap.Config.ARGB_8888, false) else part
            }
            recognized = screenReader.value.read(bitmap, readRewardCategories = initial.optString("package") == "com.mobile.legends", dailyTitles = dailyTitles) { image ->
                if (recordGameFrames && dailyTitles != null && image.width > image.height) {
                    val data = java.io.ByteArrayOutputStream()
                    if (image.compress(Bitmap.CompressFormat.JPEG, 82, data) && data.size() <= 850_000) recorded = data.toByteArray()
                }
            }
            focusStatus = if (region == null) "none" else if (crop == null) "window" else "context"
            if (crop != null && region != null) {
                val local = screenReader.value.read(crop)
                val fresh = JSONObject(initial.toString()).put("nodes", recognized).put("observationMode", "on-device OCR")
                if (region.valid(fresh, android.os.SystemClock.elapsedRealtime())) { recognized = region.merge(recognized, local); focusStatus = "read:${local.length()}" }
                // A transient OCR miss exposes no targets, but may be retried locally before expiry.
            } else focusedTextRegion = null
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Throwable) {
            return initial
        }
        val current=snapshot()
        if(current.optString("package")!=initial.optString("package") || current.optInt("windowId")!=initial.optInt("windowId"))
            throw com.universal.agent.core.ScreenUnavailableException("The app changed while Zerage was reading the screen. Zerage discarded the previous targets.")
        gameFrame=recorded.takeIf { recordGameFrames }
        targetFrame=frame
        visualFrame=JSONObject().put("package",initial.getString("package")).put("windowId",initial.getInt("windowId"))
            .put("width",width).put("height",height).put("nodes",recognized)
        visualAt=android.os.SystemClock.elapsedRealtime()
        return snapshot().put("focusedTextStatus",focusStatus)
    }
    fun resolve(id: String): AccessibilityNodeInfo {
        val path=if(id.matches(Regex("0(\\.\\d+)*"))) id else
            UiElements.find(snapshot().getJSONArray("nodes"),id)?.getString("id") ?: error("Missing or ambiguous element ID. Use the current row’s id or actionId.")
        var node = applicationRoot()
        val expected=UiElements.find(snapshot().getJSONArray("nodes"),id)
        val resource=expected?.optString("viewId").orEmpty()
        if(resource.isNotBlank()) {
            val candidates=node.findAccessibilityNodeInfosByViewId(resource).filter { it.refresh() && it.isVisibleToUser }
            val b=expected!!.getJSONArray("bounds")
            val matched=candidates.filter { candidate -> val r=Rect().also { candidate.getBoundsInScreen(it) }; r.left==b.getInt(0) && r.top==b.getInt(1) && r.right==b.getInt(2) && r.bottom==b.getInt(3) }
            if(matched.size==1) { return matched.single() }
        }
        path.split('.').drop(1).forEach { node = node.getChild(it.toInt()) ?: error("The element is gone. Read the screen again.") }
        check(node.refresh()) { "This element is no longer accessible." }
        return node
    }
    /** Resolve the exact observed native tree path; never substitute a same-name resource. */
    internal fun resolveReviewedNode(id:String): AccessibilityNodeInfo {
        require(id.matches(Regex("0(\\.\\d+)*"))) { "A native target path is required." }
        var node=applicationRoot()
        id.split('.').drop(1).forEach { part ->
            node=node.getChild(part.toInt()) ?: error("The approved Android control is gone.")
        }
        check(node.refresh()) { "The approved Android control is no longer accessible." }
        return node
    }

    fun setText(id: String, text: String): Boolean {
        val node = resolve(id)
        val (cleanText, explicitEnter) = stripEnterMarker(text)
        if (!node.isEditable) {
            val isTerminal = isTerminalInputTarget(
                node.packageName?.toString().orEmpty(),
                node.viewIdResourceName.orEmpty(),
                node.className?.toString().orEmpty()
            )
            check(isTerminal) { "This element is not a text field." }
            val clip = android.content.ClipData.newPlainText("orbit", cleanText)
            getSystemService(android.content.ClipboardManager::class.java)?.setPrimaryClip(clip)
            runCatching { node.performAction(AccessibilityNodeInfo.ACTION_FOCUS) }
            return node.performAction(AccessibilityNodeInfo.ACTION_PASTE)
        }
        val ok = if (cleanText.isNotEmpty() || !explicitEnter) {
            node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, cleanText) })
        } else {
            true
        }
        if (ok && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
            val vid = node.viewIdResourceName.orEmpty().lowercase(java.util.Locale.ROOT)
            val trimmed = cleanText.trim()
            val looksLikeUrl = Regex("""(?i)^(?:https?://\S+|[a-z0-9-]+(?:\.[a-z]{2,})+(?:/\S*)?)$""").matches(trimmed)
            val submitField = listOf("url", "address", "omnibox", "search", "query", "autocomplete").any { vid.contains(it) }
            if (explicitEnter || submitField || looksLikeUrl) {
                runCatching {
                    node.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
                    node.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
                }
            }
        }
        return ok
    }

    fun dismissKeyboardIfOpen(): Boolean {
        val imeOpen = runCatching {
            windows.any { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD }
        }.getOrDefault(false)
        if (!imeOpen) return false
        return runCatching { performGlobalAction(GLOBAL_ACTION_BACK) }.getOrDefault(false)
    }

    suspend fun pressImeEnter(node: AccessibilityNodeInfo? = null, preferKeyboardKey: Boolean = false): Boolean {
        if (!preferKeyboardKey && node != null && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
            val sent = runCatching {
                node.refresh()
                node.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
                node.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
            }.getOrDefault(false)
            if (sent) return true
        }
        val enterLabelRegex = Regex("""(?i)\b(enter|done|go|search|send|return|submit|tamam|ara|g[öo]nder|git)\b""")
        val enterIdRegex = Regex("""(?i)(enter|done|go|search)""")
        val imeWindows = runCatching {
            windows.filter { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD }
        }.getOrDefault(emptyList())
        for (win in imeWindows) {
            val root = runCatching { win.root }.getOrNull() ?: continue
            fun findEnterKey(n: AccessibilityNodeInfo, depth: Int): AccessibilityNodeInfo? {
                if (depth > 20 || !n.refresh() || !n.isVisibleToUser) return null
                val t = n.text?.toString().orEmpty().trim()
                val d = n.contentDescription?.toString().orEmpty().trim()
                val v = n.viewIdResourceName.orEmpty()
                if (enterLabelRegex.containsMatchIn(t) || enterLabelRegex.containsMatchIn(d) || enterIdRegex.containsMatchIn(v)) {
                    if (n.isClickable || !Rect().also { n.getBoundsInScreen(it) }.isEmpty) return n
                }
                for (i in 0 until n.childCount) {
                    val child = n.getChild(i) ?: continue
                    val hit = findEnterKey(child, depth + 1)
                    if (hit != null) return hit
                }
                return null
            }
            val key = findEnterKey(root, 0)
            if (key != null) {
                val kb = Rect().also { key.getBoundsInScreen(it) }
                if (key.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
                if (!kb.isEmpty && gesture(kb.exactCenterX(), kb.exactCenterY())) return true
            }
        }
        for (win in imeWindows) {
            val kbBounds = Rect().also { win.getBoundsInScreen(it) }
            if (kbBounds.width() > 100 && kbBounds.height() > 100) {
                val tapX = kbBounds.left + kbBounds.width() * 0.93f
                val tapY = kbBounds.top + kbBounds.height() * 0.45f
                runCatching { android.util.Log.i("Orbit", "pressImeEnter tapping IME Enter region ($tapX,$tapY) for kbBounds=$kbBounds") }
                if (gesture(tapX, tapY)) return true
            }
        }
        if (preferKeyboardKey && node != null && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
            return runCatching {
                node.refresh()
                node.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
                node.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
            }.getOrDefault(false)
        }
        return false
    }
    suspend fun gesture(x: Float, y: Float, endX: Float = x, endY: Float = y, duration: Long = 80, beforeDispatch: (() -> Unit)? = null): Boolean {
        // A fresh app screenshot contains no agent control. Relocate our own window
        // before dispatch rather than masking/forbidding the app control underneath.
        stopView?.let {view->
            val p=IntArray(2);view.getLocationOnScreen(p)
            val overlap= maxOf(x,endX)>=p[0] && minOf(x,endX)<=p[0]+view.width &&
                maxOf(y,endY)>=p[1] && minOf(y,endY)<=p[1]+view.height
            if(overlap) {
                val dm=resources.displayMetrics
                val b=screenBounds()
                val maxW=maxOf(b.width(),dm.widthPixels)
                val maxH=maxOf(b.height(),dm.heightPixels)
                val position=StopOverlayPlacement.away(maxW,maxH,view.width,view.height,x.toInt(),y.toInt(),endX.toInt(),endY.toInt())
                    ?: error("No free corner for the Stop button. No action was taken.")
                val params=view.layoutParams as android.view.WindowManager.LayoutParams
                params.gravity=android.view.Gravity.TOP or android.view.Gravity.LEFT
                params.x=position.first;params.y=position.second
                getSystemService(android.view.WindowManager::class.java).updateViewLayout(view,params)
                kotlinx.coroutines.delay(50)
            }
        }
        val strokeDuration = duration.coerceIn(50, 1500)
        return withTimeoutOrNull(strokeDuration + 2500) { suspendCancellableCoroutine { cont ->
            applicationRoot() // Never dispatch a stale gesture onto the agent's own controls.
            val dm = resources.displayMetrics
            val b = screenBounds()
            val maxW = maxOf(b.width(), dm.widthPixels)
            val maxH = maxOf(b.height(), dm.heightPixels)
            require(listOf(x, endX).all { it >= 0 && it < maxW } && listOf(y, endY).all { it >= 0 && it < maxH }) { "Coordinates are outside the screen." }
            require(!stopOverlayContains(x.toInt(),y.toInt()) && !stopOverlayContains(endX.toInt(),endY.toInt())) { "Zerage cannot tap its own Stop button." }
            val path = Path().apply { moveTo(x, y); if (x != endX || y != endY) lineTo(endX, endY) }
            beforeDispatch?.invoke()
            val accepted = dispatchGesture(GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(path, 0, strokeDuration)).build(), object : GestureResultCallback() {
                override fun onCompleted(gestureDescription: GestureDescription?) { if (cont.isActive) cont.resume(true) }
                override fun onCancelled(gestureDescription: GestureDescription?) { if (cont.isActive) cont.resume(false) }
            }, null)
            if (!accepted && cont.isActive) cont.resume(false)
        } } ?: false
    }
    private val captureLock=kotlinx.coroutines.sync.Mutex()
    private var lastCaptureAttempt=0L
    private class CaptureFailure(val code:Int):IllegalStateException("Android denied the screenshot request (code $code).")
    suspend fun screenshot():Bitmap=captureLock.withLock {
        if (com.universal.agent.vd.VirtualDisplayController.isActive) {
            val vdBmp = com.universal.agent.vd.VirtualDisplayController.captureBitmap()
            if (vdBmp != null) return@withLock vdBmp
        }
        val elapsed=android.os.SystemClock.elapsedRealtime()-lastCaptureAttempt
        if(elapsed<350) kotlinx.coroutines.delay(350-elapsed)
        lastCaptureAttempt=android.os.SystemClock.elapsedRealtime()
        val overlay=stopView
        overlay?.visibility=android.view.View.INVISIBLE
        try {
        if(overlay!=null) kotlinx.coroutines.delay(50)
        try {captureOnce()} catch(e:CaptureFailure) {
            if(e.code!=ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT) throw e
            // Only the transient platform throttle can retry; protected screens never retry.
            kotlinx.coroutines.delay(600)
            lastCaptureAttempt=android.os.SystemClock.elapsedRealtime()
            captureOnce()
        }
        } finally {
            if(stopView===overlay) overlay?.visibility=android.view.View.VISIBLE
        }
    }
    private suspend fun captureOnce(): Bitmap = suspendCancellableCoroutine { cont ->
        check(unlocked()) { "Phone locked" }
        takeScreenshot(android.view.Display.DEFAULT_DISPLAY, mainExecutor, object : TakeScreenshotCallback {
            override fun onSuccess(result: ScreenshotResult) {
                val buffer = result.hardwareBuffer
                try {
                    val hw = Bitmap.wrapHardwareBuffer(buffer, result.colorSpace) ?: Bitmap.wrapHardwareBuffer(buffer, null) ?: error("Could not create the image.")
                    val bitmap = hw.copy(Bitmap.Config.ARGB_8888, true)
                    hw.recycle()
                    if (cont.isActive) cont.resume(bitmap) else bitmap.recycle()
                } catch (e: Exception) { if (cont.isActive) cont.resumeWithException(e) } finally { buffer.close() }
            }
            override fun onFailure(errorCode: Int) { if (cont.isActive) cont.resumeWithException(CaptureFailure(errorCode)) }
        })
    }
}
