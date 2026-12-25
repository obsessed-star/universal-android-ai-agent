package com.universal.agent.tools

import com.universal.agent.core.ScopedSettingsSurface

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.content.ComponentName
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import android.os.Build
import android.os.StatFs
import android.provider.Settings
import android.util.Base64
import androidx.documentfile.provider.DocumentFile
import com.universal.agent.control.AgentAccessibilityService
import com.universal.agent.core.AgentController
import com.universal.agent.core.ActionDeclined
import com.universal.agent.core.TaskFailure
import com.universal.agent.core.TaskResult
import com.universal.agent.core.AgentState
import com.universal.agent.core.RewardPanelDismissal
import com.universal.agent.core.LocalTaskPlanner
import com.universal.agent.storage.ReviewFeedbackStore
import com.universal.agent.security.ActionAuthorization
import com.universal.agent.security.AgentAccessMode
import com.universal.agent.security.AgentActionPolicy
import com.universal.agent.security.CloudPrivacy
import com.universal.agent.security.CheckoutGuard
import com.universal.agent.storage.SecureSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.util.UUID

class AndroidToolExecutor(private val service: AgentAccessibilityService, private val taskImagesApproved:Boolean=false,private val visualCellGuides:Boolean=false,private val focusLabel:String="",private val rewardGoal:String?=null,
    private val sessionId: UUID? = null,
    private val targetPackage: String? = null,
    private val allowScopedSettingsNavigation: Boolean = false,
    private val approvedSearchText: String? = null,
    private val reviewedProvider: (() -> Boolean)? = null,
    private val automaticAppSteps: Boolean = false
) {
    private val settings = SecureSettings(service)

    companion object {
        internal fun shouldPreferGestureTap(
            inWebView: Boolean,
            jumpedToAncestor: Boolean,
            origWidth: Int,
            origHeight: Int,
            ancestorWidth: Int,
            ancestorHeight: Int
        ): Boolean {
            if (origWidth <= 0 || origHeight <= 0) return false
            if (inWebView) return true
            return jumpedToAncestor && (ancestorWidth > origWidth * 2 || ancestorHeight > origHeight * 2)
        }
    }
    private var lastImageHash = ""
    private var inspectionAnchor:com.universal.agent.control.InspectionAnchor?=null
    fun bindInspection(screen:JSONObject,id:String) {inspectionAnchor=com.universal.agent.control.InspectionAnchor.bind(screen,id)}
    var recoveryCellGuides = false
    var lastImageFrame:com.universal.agent.control.VisualTargetFrame?=null
        private set
    private fun tree(): DocumentFile {
        check(settings.treeUri.isNotEmpty()) { "Choose a folder in the app first." }
        return DocumentFile.fromTreeUri(service, Uri.parse(settings.treeUri)) ?: error("Invalid folder permission")
    }
    private fun filename(name: String): String {
        require(name.isNotBlank() && name.length <= 120 && !name.contains('/') && !name.contains('\\') && name != "." && name != "..") { "Invalid file name" }
        return name
    }
    private fun launch(intent: Intent) { service.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    internal fun settingsPackage(section: String): String? = settingsIntent(section).component?.packageName

    private fun settingsIntent(section: String): Intent {
        ScopedSettingsSurface.fromSection(section)?.let { page ->
            return page.intent(service.packageManager) ?: error("This Android settings page is unavailable.")
        }
        val action = when (section) {
            "general" -> Settings.ACTION_SETTINGS
            "bluetooth" -> Settings.ACTION_BLUETOOTH_SETTINGS
            "wifi" -> Settings.ACTION_WIFI_SETTINGS
            "display" -> Settings.ACTION_DISPLAY_SETTINGS
            "sound" -> Settings.ACTION_SOUND_SETTINGS
            "accessibility" -> Settings.ACTION_ACCESSIBILITY_SETTINGS
            "storage" -> Settings.ACTION_INTERNAL_STORAGE_SETTINGS
            "apps" -> Settings.ACTION_APPLICATION_SETTINGS
            else -> error("Unsupported settings section")
        }
        // CLEAR_TOP can resume the wrong OEM Settings fragment.
        val intent = Intent(action).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK)
        val activity = service.packageManager.resolveActivity(
            intent, PackageManager.MATCH_SYSTEM_ONLY or PackageManager.MATCH_DEFAULT_ONLY
        )?.activityInfo ?: error("This Android settings page is unavailable.")
        return intent.setComponent(ComponentName(activity.packageName, activity.name))
    }

    private fun authorization(): ActionAuthorization? = sessionId?.let {
        AgentController.accessSession.current.value.also { granted ->
            if (granted.sessionId != it) throw TaskFailure(TaskResult.SESSION_EXPIRED, "Oturum sona erdi")
        }
    }

    private suspend fun checkBoundary(granted: ActionAuthorization?, name: String, args: JSONObject) {
        currentCoroutineContext().ensureActive()
        check(service.unlocked()) { "Telefon kilitli" }
    }

    private fun JSONArray.joinLabels() = (0 until length()).joinToString(" → ") { getString(it) }

    private fun screenAnchor(): String = if (service.agentInForeground()) service.packageName
        else service.snapshot().toString()

    private suspend fun approve(granted: ActionAuthorization?, name: String, args: JSONObject, summary: String) {
        val before = screenAnchor()
        val section = args.optString("section").takeIf { name == "open_settings" && it in LocalTaskPlanner.sections }
        val alternatives = if (section != null && granted?.mode == AgentAccessMode.HUMAN) {
            (LocalTaskPlanner.sections - section).associateWith(LocalTaskPlanner::label)
        } else emptyMap()
        val review = service.approval.review(summary, alternatives)
        checkBoundary(granted, name, args)
        val feedback = ReviewFeedbackStore(service)
        if (!review.approved) {
            if (granted != null) feedback.record(name, section, null, "rejected")
            throw ActionDeclined()
        }
        delay(250)
        checkBoundary(granted, name, args)
        check(screenAnchor() == before) { "The screen changed. Approve the new action to continue." }
        val replacement = review.alternative
        if (replacement != null) {
            check(replacement in alternatives)
            args.put("section", replacement)
        }
        if (granted != null) feedback.record(name, section, replacement ?: section, if (replacement == null) "approved" else "corrected")
    }

    /** Only used after reward navigation identifies a specific non-claim backdrop point. */
    internal suspend fun tapRewardBackdrop(x: Int, y: Int, observed: JSONObject): Boolean {
        val granted = authorization()
        val args = JSONObject().put("x", x).put("y", y)
        checkBoundary(granted, "tap", args)
        if (AgentActionPolicy.requiresApproval(granted?.mode, "tap")) {
            approve(granted, "tap", args, "Tap the empty space at ($x, $y) to close the reward panel.")
        }
        val goal = rewardGoal ?: return false
        val current = service.snapshot()
        if (!RewardPanelDismissal.sameCandidate(goal, observed, current, RewardPanelDismissal.Point(x, y))) return false
        if (CheckoutGuard.actionRejection("tap", args, current) != null) return false
        return service.gesture(x.toFloat(), y.toFloat())
    }

    /** Resolve an action from the very same frame that passed both policy checks. */
    private fun checkedScreen(name: String, args: JSONObject): JSONObject = service.snapshot()

    private data class ReviewedLiveTarget(
        val native: android.view.accessibility.AccessibilityNodeInfo,
        val row: JSONObject,
        val beforeText: String?
    )

    private fun matchesReviewedNode(target:ReviewedLiveTarget, pkg:String, window:Int, writing:Boolean):Boolean {
        val node=target.native
        if (!node.refresh() || !node.isVisibleToUser || !node.isEnabled || node.isPassword ||
            node.packageName?.toString()!=pkg || node.windowId!=window ||
            node.viewIdResourceName.orEmpty()!=target.row.optString("viewId")) return false
        val b=target.row.optJSONArray("bounds") ?: return false
        val bounds=android.graphics.Rect().also(node::getBoundsInScreen)
        if (b.length()!=4 || b.optInt(0)!=bounds.left || b.optInt(1)!=bounds.top ||
            b.optInt(2)!=bounds.right || b.optInt(3)!=bounds.bottom) return false
        if (!writing && target.row.optBoolean("dragSource") && android.os.Build.VERSION.SDK_INT>=32)
            return node.actionList.any {it.id==android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction.ACTION_DRAG_START.id}
        if (target.row.optBoolean("scrollable") && !writing) return node.isScrollable
        if (!writing && target.row.optBoolean("longClickable") && !target.row.optBoolean("clickable"))
            return node.isLongClickable || node.actionList.any { it.id==android.view.accessibility.AccessibilityNodeInfo.ACTION_LONG_CLICK }
        return if (writing) node.isEditable && node.text?.toString()==target.beforeText
            else node.isClickable && !node.isEditable &&
                node.text?.toString().orEmpty()==target.row.optString("text") &&
                node.contentDescription?.toString().orEmpty()==target.row.optString("description")
    }

    private fun resolveReviewedTarget(name:String,args:JSONObject,before:JSONObject):ReviewedLiveTarget? {
        val id=args.optString("id")
        val row=when(name) {
            "tap" -> checkNotNull(com.universal.agent.core.ReviewedAppControl.tapAction(before,id))
            "type_text" -> checkNotNull(com.universal.agent.control.UiElements.find(before.getJSONArray("nodes"),id))
            "swipe" -> checkNotNull(com.universal.agent.core.ReviewedAppControl.scrollTarget(before,args))
            "hold_control", "drag_control" -> checkNotNull(com.universal.agent.core.ReviewedAppControl.namedControl(before,id))
            else -> return null
        }
        val native=service.resolveReviewedNode(row.getString("id"))
        return ReviewedLiveTarget(native,row,native.text?.toString().takeIf {name=="type_text"}).also {
            check(matchesReviewedNode(it,checkNotNull(targetPackage),before.getInt("windowId"),name=="type_text")) {
                "The native control changed before review."
            }
        }
    }

    private fun recheckReviewedAction(
        granted: ActionAuthorization?,name:String,args:JSONObject,before:JSONObject,live:ReviewedLiveTarget?
    ):JSONObject {
        check(authorization()==granted && reviewedProvider?.invoke()==true && service.unlocked()) {
            "The starting access grant or provider changed. No action taken."
        }
        val pkg=checkNotNull(targetPackage)
        val after=service.snapshot(includeRecentOcr=false)
        com.universal.agent.core.ReviewedAppControl.rejection(name,args,before,after,pkg)?.let {error(it)}
        if (live!=null) check(matchesReviewedNode(live,pkg,after.getInt("windowId"),name=="type_text")) {
            "The approved native control changed. No action taken."
        }
        return after
    }

    suspend fun execute(name: String, args: JSONObject, observed: JSONObject? = null): JSONObject = withContext(Dispatchers.Main.immediate) {
        val inspection=if(name=="inspect_target") inspectionAnchor.also {inspectionAnchor=null} else null
        try {
            ToolCatalog.validate(name, args)
            val granted = authorization()
            checkBoundary(granted, name, args)
            var screened = if (name in setOf("tap","tap_sequence","long_press","swipe","type_text","get_screen","inspect_target","inspect_navigation","get_ui_hierarchy","get_screen_text","find_element"))
                checkedScreen(name, args) else null
            val result = JSONObject().put("ok", true)
            when(name) {
                "get_ui_hierarchy" -> result.put("screen", checkNotNull(screened))
                "get_screen_text" -> {
                    val nodes = checkNotNull(screened).getJSONArray("nodes")
                    result.put("text", (0 until nodes.length()).joinToString("\n") { nodes.getJSONObject(it).optString("text") })
                }
                "find_element" -> {
                    val nodes = checkNotNull(screened).getJSONArray("nodes"); val matches = JSONArray()
                    for (i in 0 until nodes.length()) { val n = nodes.getJSONObject(i); if ((n.optString("text") + n.optString("description")).contains(args.getString("text"), true)) matches.put(n) }
                    result.put("matches", matches)
                }
                "get_screen", "inspect_target", "inspect_navigation" -> {
                    val requestedFocus=if(name=="inspect_target") args.getString("id") else focusLabel
                    val categoryStrip=name=="inspect_navigation" && args.optString("corner")=="left_edge"
                    val useGuides=visualCellGuides || recoveryCellGuides || name=="inspect_target" || categoryStrip
                    var screen = if(requestedFocus.isNotBlank()) service.observe(true) else checkNotNull(screened)
                    var nodes = screen.getJSONArray("nodes")
                    val initialPackage=screen.getString("package");val initialWindow=screen.getInt("windowId")
                    checkBoundary(granted, name, args)
                    val original = service.screenshot()
                    try {
                        checkBoundary(granted, name, args)
                    } catch (e: Exception) {
                        original.recycle()
                        throw e
                    }
                    if(original.width!=screen.getInt("width") || original.height!=screen.getInt("height")) {original.recycle();error("Screen orientation changed. No image sent.")}
                    val bitmap = original.copy(Bitmap.Config.ARGB_8888, true); original.recycle()
                    val after=service.snapshot()
                    lastImageFrame=service.visualTargetFrame(bitmap,initialPackage,initialWindow)
                    var crop=bitmap
                    val navigation=if(name=="inspect_navigation") com.universal.agent.control.NavigationCrop.bounds(args.getString("corner"),bitmap.width,bitmap.height) else null
                    if(navigation!=null) result.put("navigationCorner",args.getString("corner"))
                    if(requestedFocus.isNotBlank() || navigation!=null) {
                        val rectangle=if(navigation!=null) navigation else {
                        val anchor=(if(inspection!=null) inspection.resolve(screen) else com.universal.agent.control.UiElements.focusAnchor(nodes,requestedFocus))
                            ?: error("A unique current label and position are required for inspection.")
                        val b=anchor.getJSONArray("bounds")
                        val radius=maxOf(256,(b.getInt(3)-b.getInt(1))*8).coerceAtMost(512)
                        val x=(b.getInt(0)+b.getInt(2))/2;val y=(b.getInt(1)+b.getInt(3))/2
                        val left=(x-radius).coerceAtLeast(0);val top=(y-radius).coerceAtLeast(0)
                        val right=(x+radius).coerceAtMost(bitmap.width);val bottom=(y+radius).coerceAtMost(bitmap.height)
                        listOf(left,top,right,bottom)
                        }
                        val (left,top,right,bottom)=rectangle
                        require(right>left && bottom>top)
                        crop=Bitmap.createBitmap(bitmap,left,top,right-left,bottom-top)
                        result.put("cropLeft",left).put("cropTop",top).put("cropWidth",right-left).put("cropHeight",bottom-top)
                        // Read actual text before drawing guides, and expose only original-screen coordinates.
                        val region=com.universal.agent.control.FocusedTextRegion(left,top,right-left,bottom-top,screen,android.os.SystemClock.elapsedRealtime())
                        result.put("focusedLocalText",region.merge(JSONArray(),service.readLocalCrop(crop)))
                        service.focusText(left,top,right-left,bottom-top,screen)
                    }
                    val scale = minOf(1f, 960f / maxOf(crop.width, crop.height))
                    val resized = Bitmap.createScaledBitmap(crop, (crop.width*scale).toInt(), (crop.height*scale).toInt(), true)
                    val small=if(useGuides && !resized.isMutable) resized.copy(Bitmap.Config.ARGB_8888,true) else resized
                    if(small!==resized && resized!==crop) resized.recycle()
                    val imageWidth=small.width;val imageHeight=small.height
                    if(name=="inspect_navigation" && args.optString("corner")=="top_right" &&
                        !com.universal.agent.core.GameInterruptionDismissal.foregroundInvitation(screen) &&
                        !com.universal.agent.core.GameInterruptionDismissal.foregroundInvitation(after)) {
                        val pixels=IntArray(imageWidth*imageHeight)
                        small.getPixels(pixels,0,imageWidth,0,0,imageWidth,imageHeight)
                        val icons=com.universal.agent.control.CloseIconDetector.find(imageWidth,imageHeight,pixels)
                        if(icons.size==1) {
                            val icon=icons.single()
                            val x=result.getInt("cropLeft")+icon.x*result.getInt("cropWidth")/imageWidth
                            val y=result.getInt("cropTop")+icon.y*result.getInt("cropHeight")/imageHeight
                            result.put("localCloseTargets",JSONArray().put(JSONObject().put("id","visual.local-close.$x.$y")
                                .put("label","White diagonal X").put("role","close").put("state","unknown")
                                .put("x",x).put("y",y).put("width",screen.getInt("width")).put("height",screen.getInt("height"))
                                .put("focused",true).put("source","local-shape").put("shapeScore",icon.score)))
                        }
                    }
                    if(useGuides) {
                        val columns=if(categoryStrip) 6 else if(requestedFocus.isNotBlank()) 8 else if(small.width>=small.height) 24 else 12
                        val rows=if(requestedFocus.isNotBlank()) 8 else if(small.width>=small.height) 12 else 24
                        val guideCanvas=Canvas(small)
                        val line=Paint().apply {color=Color.argb(70,255,255,255);strokeWidth=0.5f}
                        val background=Paint().apply {color=Color.argb(195,0,0,0)}
                        val labelPaint=Paint(Paint.ANTI_ALIAS_FLAG).apply {color=Color.CYAN;textSize=8f}
                        for(column in 0..columns) guideCanvas.drawLine(column*small.width.toFloat()/columns,0f,column*small.width.toFloat()/columns,small.height.toFloat(),line)
                        for(row in 0..rows) guideCanvas.drawLine(0f,row*small.height.toFloat()/rows,small.width.toFloat(),row*small.height.toFloat()/rows,line)
                        for(row in 0 until rows) for(column in 0 until columns) {
                            val label="${('A'.code+row).toChar()}${column+1}"
                            val x=column*small.width.toFloat()/columns+1;val y=row*small.height.toFloat()/rows+1
                            guideCanvas.drawRect(x,y,x+labelPaint.measureText(label)+2,y+10,background)
                            guideCanvas.drawText(label,x+1,y+8,labelPaint)
                        }
                        result.put("gridColumns",columns).put("gridRows",rows)
                    }
                    val bytes = ByteArrayOutputStream().use { small.compress(Bitmap.CompressFormat.JPEG, 65, it); it.toByteArray() }
                    if (small !== crop) small.recycle();if(crop!==bitmap) crop.recycle();bitmap.recycle()
                    val hash = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
                    result.put("screenWidth", screen.getInt("width")).put("screenHeight", screen.getInt("height"))
                        .put("imageWidth",imageWidth).put("imageHeight",imageHeight)
                    lastImageHash = hash
                    result.put("image", "data:image/jpeg;base64," + Base64.encodeToString(bytes, Base64.NO_WRAP))
                }
                "tap" -> {
                    val id = args.optString("id")
                    val accepted = if (id.isNotBlank()) {
                        val checked = checkNotNull(screened)
                        val nodes = checked.getJSONArray("nodes")
                        val target=com.universal.agent.control.UiElements.find(nodes,id) ?: error("Missing or ambiguous target. Use a current row ID or action ID.")
                        check(target.optBoolean("enabled",true)) {"Target disabled. No tap sent."}
                        val canonicalId=target.getString("id")
                        if(target.optString("source") in setOf("ocr","local-shape")) {
                            val b=target.getJSONArray("bounds")
                            val cx = (b.getInt(0)+b.getInt(2))/2f
                            val cy = (b.getInt(1)+b.getInt(3))/2f
                            if (com.universal.agent.vd.VirtualDisplayController.isActive)
                                com.universal.agent.vd.VirtualDisplayController.tap(cx.toInt(), cy.toInt())
                            else service.gesture(cx, cy)
                        } else {
                            val actualId=com.universal.agent.control.UiActionTargets.resolve(nodes,canonicalId,(64*service.resources.displayMetrics.density).toInt())
                            result.put("actionId",actualId)
                            val originalNode = service.resolve(actualId)
                            val bounds=android.graphics.Rect().also { originalNode.getBoundsInScreen(it) }
                            var inWebView = false
                            var probe: android.view.accessibility.AccessibilityNodeInfo? = originalNode
                            var depth = 0
                            while (probe != null && depth < 16) {
                                if (probe.className?.toString()?.contains("WebView", ignoreCase = true) == true) {
                                    inWebView = true
                                    break
                                }
                                probe = probe.parent
                                depth++
                            }
                            var n = originalNode
                            while (!n.isClickable && n.parent != null) n = n.parent
                            val clickableBounds = android.graphics.Rect().also { n.getBoundsInScreen(it) }
                            check(n.isEnabled && n.windowId == checked.optInt("windowId") &&
                                n.packageName?.toString() == checked.optString("package")) { "Target changed or disabled." }
                            val preferGesture = shouldPreferGestureTap(
                                inWebView = inWebView,
                                jumpedToAncestor = n !== originalNode,
                                origWidth = bounds.width(),
                                origHeight = bounds.height(),
                                ancestorWidth = clickableBounds.width(),
                                ancestorHeight = clickableBounds.height()
                            )
                            if (preferGesture) {
                                (!bounds.isEmpty && (
                                    if (com.universal.agent.vd.VirtualDisplayController.isActive)
                                        com.universal.agent.vd.VirtualDisplayController.tap(bounds.exactCenterX().toInt(), bounds.exactCenterY().toInt())
                                    else service.gesture(bounds.exactCenterX(), bounds.exactCenterY())
                                    )) ||
                                    n.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK)
                            } else {
                                n.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK) ||
                                    (!bounds.isEmpty && (
                                        if (com.universal.agent.vd.VirtualDisplayController.isActive)
                                            com.universal.agent.vd.VirtualDisplayController.tap(bounds.exactCenterX().toInt(), bounds.exactCenterY().toInt())
                                        else service.gesture(bounds.exactCenterX(), bounds.exactCenterY())
                                        ))
                            }
                        }
                    } else {
                        val tx = args.getInt("x")
                        val ty = args.getInt("y")
                        if (com.universal.agent.vd.VirtualDisplayController.isActive)
                            com.universal.agent.vd.VirtualDisplayController.tap(tx, ty)
                        else service.gesture(tx.toFloat(), ty.toFloat())
                    }
                    check(accepted) { "Android rejected the tap." }; result.put("accepted", true).put("verified", false)
                }
                "tap_sequence" -> {
                    val initial = checkNotNull(screened)
                    val originalNodes=initial.getJSONArray("nodes")
                    val requested=args.getJSONArray("ids")
                    val targets=(0 until requested.length()).map { com.universal.agent.control.UiElements.find(originalNodes,requested.getString(it)) ?: error("Missing or ambiguous target in sequence: ${requested.getString(it)}") }
                    check(targets.none { it.optString("source")=="ocr" }) { "Read the game screen after each tap. Use a single tap." }
                    val receipts=JSONArray()
                    for(target in targets) {
                        checkBoundary(granted, name, args)
                        val current=try { service.snapshot() } catch(e:CancellationException) { throw e } catch(e:Exception) {
                            result.put("sequenceStopped",e.message ?: "Couldn't read the screen. Remaining taps skipped.")
                            break
                        }
                        if(current.optString("package")!=initial.optString("package") || current.optInt("windowId")!=initial.optInt("windowId")) { result.put("sequenceStopped","Window changed. Remaining taps skipped.");break }
                        val selector=target.optString("viewId").takeIf { it.isNotBlank() } ?: target.getString("id")
                        val now=com.universal.agent.control.UiElements.find(current.getJSONArray("nodes"),selector)
                        if(now==null || now.optString("text")!=target.optString("text") || now.optString("description")!=target.optString("description")) { result.put("sequenceStopped","Target changed or ambiguous. Remaining taps skipped.");break }
                        val tapped=execute("tap",JSONObject().put("id",now.getString("id")))
                        if(!tapped.optBoolean("ok")) { result.put("sequenceStopped",tapped.optString("error"));break }
                        delay(180)
                        receipts.put(JSONObject().put("label",(now.optString("text")+" "+now.optString("description")).trim()).put("readOnlyState",com.universal.agent.core.DeviceObservation.capture(service)))
                    }
                    result.put("ok",receipts.length()>0).put("completed",receipts.length()).put("requested",requested.length()).put("actions",receipts).put("verified",false)
                    result.put("targetLabel",(0 until receipts.length()).joinToString(" → ") { receipts.getJSONObject(it).getString("label") })
                }
                "hold_control" -> {
                    val node = service.resolve(args.getString("id"))
                    val bounds = android.graphics.Rect().also { node.getBoundsInScreen(it) }
                    val accepted = node.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_LONG_CLICK) ||
                        (!bounds.isEmpty && service.gesture(bounds.exactCenterX(), bounds.exactCenterY(), duration = 800))
                    check(accepted) { "Android rejected the long press." }
                    result.put("verified", false)
                }
                "drag_control" -> {
                    val sourceNode = service.resolve(args.getString("id"))
                    val destNode = service.resolve(args.getString("destinationId"))
                    val src = android.graphics.Rect().also { sourceNode.getBoundsInScreen(it) }
                    val dst = android.graphics.Rect().also { destNode.getBoundsInScreen(it) }
                    check(!src.isEmpty && !dst.isEmpty) { "Drag source or destination bounds unavailable." }
                    check(service.gesture(src.exactCenterX(), src.exactCenterY(), dst.exactCenterX(), dst.exactCenterY(), 600)) {
                        "Android rejected the drag gesture."
                    }
                    result.put("verified", false)
                }
                "long_press" -> { check(service.gesture(args.getInt("x").toFloat(), args.getInt("y").toFloat(), duration = 800)) { "Long press canceled." }; result.put("verified", false) }
                "swipe" -> {
                    val accepted = if (com.universal.agent.vd.VirtualDisplayController.isActive) {
                        com.universal.agent.vd.VirtualDisplayController.swipe(
                            args.getInt("x"), args.getInt("y"),
                            args.getInt("endX"), args.getInt("endY"),
                            args.optLong("milliseconds", 450).toInt()
                        )
                    } else {
                        service.gesture(args.getInt("x").toFloat(), args.getInt("y").toFloat(),
                            args.getInt("endX").toFloat(), args.getInt("endY").toFloat(), args.optLong("milliseconds", 450))
                    }
                    check(accepted) { "Android rejected the scroll." }
                    result.put("verified", false)
                }
                "type_text" -> {
                    val id = args.getString("id")
                    val text = args.getString("text")
                    val field = service.resolve(id)
                    val pkg = field.packageName?.toString().orEmpty()
                    val viewId = field.viewIdResourceName.orEmpty()
                    val className = field.className?.toString().orEmpty()
                    val window = field.windowId
                    val scoped = approvedSearchText != null && approvedSearchText == text && pkg == targetPackage &&
                        com.universal.agent.core.ScopedSearchCommand.allowedField(pkg, viewId)
                    val isTerminal = com.universal.agent.control.AgentAccessibilityService.isTerminalInputTarget(pkg, viewId, className)
                    val (cleanInputText, explicitEnter) = com.universal.agent.control.AgentAccessibilityService.stripEnterMarker(text)
                    var entered = service.setText(id, text)
                    if (!entered && com.universal.agent.vd.VirtualDisplayController.isActive) {
                        val b = android.graphics.Rect().also { field.getBoundsInScreen(it) }
                        if (!b.isEmpty && com.universal.agent.vd.VirtualDisplayController.tap(b.exactCenterX().toInt(), b.exactCenterY().toInt())) {
                            kotlinx.coroutines.delay(200)
                            entered = com.universal.agent.vd.VirtualDisplayController.inputText(cleanInputText)
                        }
                    }
                    if (!entered && isTerminal) {
                        val b = android.graphics.Rect().also { field.getBoundsInScreen(it) }
                        val cx = if (!b.isEmpty) b.exactCenterX() else service.resources.displayMetrics.widthPixels * 0.4f
                        val cy = if (!b.isEmpty) b.exactCenterY() else service.resources.displayMetrics.heightPixels * 0.3f
                        if (service.gesture(cx, cy, duration = 700)) {
                            kotlinx.coroutines.delay(550)
                            entered = service.clickTextInAnyWindow("Paste")
                            if (!entered) {
                                runCatching { android.util.Log.w("Orbit", "Terminal Paste popup not found across ${service.windows.size} windows (pkg=$pkg viewId=$viewId class=$className bounds=$b)") }
                            }
                        }
                    }
                    check(entered) { "Couldn't enter text" }
                    if (isTerminal) {
                        kotlinx.coroutines.delay(250)
                        service.pressImeEnter(field, preferKeyboardKey = true)
                    } else if (explicitEnter) {
                        kotlinx.coroutines.delay(150)
                        val submitted = if (com.universal.agent.vd.VirtualDisplayController.isActive) {
                            com.universal.agent.vd.VirtualDisplayController.keyEvent(android.view.KeyEvent.KEYCODE_ENTER)
                        } else {
                            service.pressImeEnter(field, preferKeyboardKey = false)
                        }
                        kotlinx.coroutines.delay(650)
                        if (!com.universal.agent.vd.VirtualDisplayController.isActive) service.dismissKeyboardIfOpen()
                        result.put("submitted", submitted)
                    }
                    result.put("verified", false)
                    if (!isTerminal && !explicitEnter && !field.isPassword && field.isEditable) {
                        var status = "not_observable"
                        for (attempt in 0..4) {
                            delay(80)
                            checkBoundary(granted, name, args)
                            val same = field.refresh() && field.isVisibleToUser && field.isEditable &&
                                !field.isPassword && field.windowId == window && service.foregroundPackage() == pkg &&
                                field.packageName?.toString() == pkg && field.viewIdResourceName.orEmpty() == viewId
                            status = com.universal.agent.core.ActionFeedback.fieldStatus(same, text,
                                if (same) field.text?.toString().orEmpty() else null)
                            if (status == "matched" || !same) break
                        }
                        result.put("fieldStatus", status).put("reviewedTextVerified", status == "matched")
                        if (status == "empty" || status == "mismatch") {
                            result.put("ok", false).put("error", "Text readback $status. Inspect the field before submitting.")
                        }
                    }
                    if (scoped) {
                        var verified = false
                        for (attempt in 0..7) {
                            checkBoundary(granted, name, args)
                            if (service.foregroundPackage() != pkg) break
                            val root = service.rootInActiveWindow
                            if (root?.packageName?.toString() == pkg && root.windowId == window &&
                                root.findAccessibilityNodeInfosByViewId(viewId).count {
                                    it.isVisibleToUser && it.isEnabled && it.isEditable && !it.isPassword &&
                                        it.windowId == window && it.text?.toString() == text
                                } == 1) {
                                verified = true
                                break
                            }
                            kotlinx.coroutines.delay(80)
                        }
                        result.put("exactSearchVerified", verified)
                    }
                }
                "press_back" -> {
                    val ok = if (com.universal.agent.vd.VirtualDisplayController.isActive)
                        com.universal.agent.vd.VirtualDisplayController.keyEvent(android.view.KeyEvent.KEYCODE_BACK)
                    else service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
                    check(ok) { "Back action failed" }
                }
                "press_home" -> {
                    val ok = if (com.universal.agent.vd.VirtualDisplayController.isActive)
                        com.universal.agent.vd.VirtualDisplayController.keyEvent(android.view.KeyEvent.KEYCODE_HOME)
                    else service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
                    check(ok) { "Home action failed" }
                }
                "wait" -> {delay(args.getLong("milliseconds"));result.put("verified",false)}
                "open_settings" -> {
                    val section = args.getString("section")
                    val intent = settingsIntent(section)
                    launch(intent)
                    result.put("requestedSection", section)
                        .put("expectedPackage", intent.component!!.packageName).put("verified", false)
                }
                "list_installed_apps" -> {
                    val list = service.packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
                    val query=args.optString("query").trim()
                    result.put("apps", JSONArray(list.distinctBy { it.activityInfo.packageName }.map { JSONObject().put("package", it.activityInfo.packageName).put("label", it.loadLabel(service.packageManager).toString()) }
                        .filter { AppNameMatcher.matches(query,it.getString("label"),it.getString("package")) }))
                    if (result.getJSONArray("apps").length()==0 && query.isNotBlank())
                        result.put("discoveryHint","No match for this query. Retry with a shorter name or an empty query before concluding the app is absent.")
                }
                "launch_app" -> {
                    val pkg = args.getString("package")
                    if (com.universal.agent.vd.VirtualDisplayController.isActive) {
                        check(com.universal.agent.vd.VirtualDisplayController.launchApp(pkg)) { "Virtual display launch failed for $pkg" }
                    } else {
                        launch(service.packageManager.getLaunchIntentForPackage(pkg) ?: error("No launchable app found"))
                    }
                    result.put("verified", false)
                }
                "get_device_info" -> result.put("manufacturer", Build.MANUFACTURER).put("model", Build.MODEL).put("android", Build.VERSION.RELEASE).put("api", Build.VERSION.SDK_INT).put("appStorageFreeBytes", StatFs(service.filesDir.path).availableBytes)
                "create_document", "save_file" -> {
                    val folder = tree(); val fileName = filename(args.getString("name")); check(folder.findFile(fileName) == null) { "File already exists. Zerage won't overwrite it." }
                    val text = args.getString("text"); val file = folder.createFile("text/plain", fileName) ?: error("Couldn't create the file.")
                    withContext(Dispatchers.IO) {
                        (service.contentResolver.openOutputStream(file.uri, "wt") ?: error("Couldn't open the file.")).use { it.write(text.toByteArray(Charsets.UTF_8)) }
                        val read = service.contentResolver.openInputStream(file.uri)?.use { it.readBytes().toString(Charsets.UTF_8) }
                        check(read == text) { "Couldn't verify the saved file." }
                    }
                    result.put("uri", file.uri.toString()).put("name", file.name).put("verified", true)
                }
                "list_files" -> result.put("files", JSONArray(tree().listFiles().filter { it.name.orEmpty().contains(args.optString("query"), true) }.take(100).map { JSONObject().put("name", it.name).put("type", it.type).put("bytes", it.length()) }))
                "open_file" -> {
                    val file = tree().findFile(filename(args.getString("name"))) ?: error("File not found")
                    launch(Intent(Intent.ACTION_VIEW).setDataAndType(file.uri, file.type ?: "application/octet-stream").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)); result.put("verified", false)
                }
                "rename_file" -> {
                    val folder = tree(); val target = filename(args.getString("newName")); check(folder.findFile(target) == null) { "The destination file already exists." }
                    val file = folder.findFile(filename(args.getString("name"))) ?: error("File not found")
                    check(file.renameTo(target) && folder.findFile(target) != null) { "Couldn't verify the new file name." }; result.put("verified", true)
                }
                "get_task_status" -> result.put("running", AgentState.running.value).put("status", AgentState.status.value)
                "stop_task" -> { AgentController.stop(); result.put("stopped", true) }
                "finish_task" -> result.put("verified", args.getBoolean("verified")).put("summary", args.getString("summary")).put("evidence", args.getString("evidence"))
                else -> error("This tool requires an active task.")
            }
            result
        } catch (e: CancellationException) { throw e } catch (e: TaskFailure) { throw e } catch (e: Exception) { JSONObject().put("ok", false).put("error", e.message ?: "Action failed") }
    }

    private suspend fun executeReviewedDrag(granted:ActionAuthorization?,args:JSONObject,before:JSONObject,source:ReviewedLiveTarget) {
        check(android.os.Build.VERSION.SDK_INT>=32) { "This Android version has no native accessible drag and drop." }
        val pkg=checkNotNull(targetPackage)
        val destId=args.getString("destinationId")
        val row=checkNotNull(com.universal.agent.core.ReviewedAppControl.namedControl(before,destId))
        val destination=service.resolveReviewedNode(destId)
        val originalWindow=before.getInt("windowId")
        val start=android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction.ACTION_DRAG_START.id
        val drop=android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction.ACTION_DRAG_DROP.id
        val cancel=android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction.ACTION_DRAG_CANCEL.id
        recheckReviewedAction(granted,"drag_control",args,before,source)
        check(source.native.actionList.any { it.id==start } && source.native.performAction(start)) {
            "Android rejected this drag source."
        }
        var done=false
        try {
            delay(120)
            checkBoundary(granted,"drag_control",args)
            val current=service.snapshot(includeRecentOcr=false)
            check(current.optInt("windowId")==originalWindow && current.optString("package")==pkg &&
                !com.universal.agent.security.CloudPrivacy.blockedScreen(current)) { "The drag destination window changed." }
            val fresh=checkNotNull(com.universal.agent.core.ReviewedAppControl.namedControl(current,destId))
            check(listOf("viewId","bounds","text","description").all { fresh.opt(it)==row.opt(it) ||
                fresh.opt(it)?.toString()==row.opt(it)?.toString() }) { "The approved drop target changed." }
            CheckoutGuard.actionRejection("tap",JSONObject().put("id",destId),current)?.let {error(it)}
            check(destination.refresh() && destination.isVisibleToUser && destination.isEnabled && !destination.isPassword &&
                destination.windowId==originalWindow && destination.packageName?.toString()==pkg &&
                destination.actionList.any { it.id==drop }) { "The approved native target is not accepting a drop." }
            checkBoundary(granted,"drag_control",args)
            check(destination.performAction(drop)) { "Android rejected the drop." }
            done=true
        } finally {
            if (!done && service.foregroundPackage()==pkg && source.native.refresh() && source.native.windowId==originalWindow)
                source.native.performAction(cancel)
        }
    }

    /** No arbitrary model-supplied URI or file grant. Resolve only an in-run verified loopback preview. */
    internal suspend fun preview(pkg: String, saved: com.universal.agent.core.GeneratedDocument.Saved) =
        withContext(Dispatchers.Main.immediate) {
            val granted = authorization()
            val args = JSONObject().put("package", pkg)
            checkBoundary(granted, "launch_app", args)
            if (AgentActionPolicy.requiresApproval(granted?.mode, "launch_app"))
                approve(granted, "launch_app", args, "Open ${saved.name} in $pkg?")
            val uri = android.net.Uri.parse(checkNotNull(saved.checkCurrent(service).url))
            require(uri.scheme == "http" && uri.host == "127.0.0.1" && uri.lastPathSegment == saved.name)
            checkBoundary(granted, "launch_app", args)
            launch(Intent(Intent.ACTION_VIEW,uri).addCategory(Intent.CATEGORY_BROWSABLE).setPackage(pkg))
        }

    internal suspend fun openDraft(pkg: String, draft: com.universal.agent.core.CalendarDraftCommand.Draft) =
        withContext(Dispatchers.Main.immediate) {
            val granted = authorization()
            val args = JSONObject().put("package",pkg)
            checkBoundary(granted,"launch_app",args)
            val intent = com.universal.agent.core.CalendarDraftLauncher.createIntent(draft)
                .setDataAndType(android.provider.CalendarContract.Events.CONTENT_URI, android.content.ContentResolver.CURSOR_DIR_BASE_TYPE + "/event").setPackage(pkg)
            val target = service.packageManager.resolveActivity(intent,android.content.pm.PackageManager.MATCH_DEFAULT_ONLY)
            check(target?.activityInfo?.packageName == pkg && target.activityInfo.exported) { "No calendar editor in selected app." }
            if (AgentActionPolicy.requiresApproval(granted?.mode,"launch_app"))
                approve(granted,"launch_app",args,"Open event editor in $pkg?\n${draft.title}\n${draft.preview()}")
            checkBoundary(granted,"launch_app",args)
            launch(intent)
        }

    /** Open the alarm list without reading alarms or changing any of them. */
    internal suspend fun showAlarms(pkg: String) = withContext(Dispatchers.Main.immediate) {
        val granted = authorization()
        val args = JSONObject().put("package", pkg)
        checkBoundary(granted, "launch_app", args)
        if (AgentActionPolicy.requiresApproval(granted?.mode, "launch_app")) {
            approve(granted, "launch_app", args, "Open the alarm list ($pkg)")
        }
        launch(Intent(android.provider.AlarmClock.ACTION_SHOW_ALARMS).setPackage(pkg))
    }
}
