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
            check(allowScopedSettingsNavigation && targetPackage==ScopedSettingsSurface.SETTINGS_PACKAGE) {
                "This page requires an approved Android Settings scope."
            }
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
        if (authorization() != granted) throw TaskFailure(TaskResult.PERMISSION_REVOKED, "Access mode changed. No action taken.")
        if (reviewedProvider?.invoke() == false)
            throw TaskFailure(TaskResult.PERMISSION_REVOKED, "The approved provider or model changed. No action taken.")
        if (targetPackage != null) {
            when (name) {
                "launch_app" -> check(args.getString("package") == targetPackage) { "App outside the task scope" }
                "open_settings" -> if (!allowScopedSettingsNavigation || targetPackage != "com.android.settings" ||
                    service.foregroundPackage() != targetPackage || settingsPackage(args.getString("section")) != targetPackage) {
                    throw TaskFailure(TaskResult.PERMISSION_REVOKED, "The settings destination is outside the approved app.")
                }
                "press_home", "open_file", "save_file", "create_document", "rename_file", "list_files", "list_installed_apps" ->
                    throw TaskFailure(TaskResult.PERMISSION_REVOKED, "Cannot leave the task scope")
                else -> if (service.foregroundPackage() != targetPackage) {
                    throw TaskFailure(TaskResult.PERMISSION_REVOKED, "The target app is no longer visible")
                }
            }
        }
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
    private fun checkedScreen(name: String, args: JSONObject): JSONObject {
        val current = service.snapshot()
        CheckoutGuard.actionRejection(name, args, current)?.let { error(it) }
        rewardGoal?.let { goal ->
            com.universal.agent.core.FreeRewardGuard.rejection(goal, name, args, current)?.let { error(it) }
        }
        if (name == "tap" && targetPackage != null)
            rewardGoal?.let(com.universal.agent.core.ScopedReversibleChange::parse)?.let { change ->
                com.universal.agent.core.ScopedReversibleChange.rejection(args.optString("id"),current,current,targetPackage,change)
                    ?.let { error(it) }
            }
        if (name == "tap" && targetPackage == com.universal.agent.core.ScopedAppChange.MESSAGES) {
            rewardGoal?.let(com.universal.agent.core.ScopedAppChange::parse)?.let { change ->
                com.universal.agent.core.ScopedAppChange.tapRejection(args.optString("id"),current,current,change)
                    ?.let { error(it) }
            }
        }
        return current
    }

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
            var reviewFrame: JSONObject? = null
            var approvedNode: ReviewedLiveTarget? = null
            var automaticStep = false
            val navigationSearch = reviewedProvider == null && name == "type_text" && service.resolve(args.getString("id")).let {
                val pkg = it.packageName?.toString().orEmpty()
                val viewId = it.viewIdResourceName.orEmpty()
                val text = args.getString("text")
                (approvedSearchText != null && text == approvedSearchText && pkg == targetPackage &&
                    it.isVisibleToUser && it.isEnabled && it.isEditable && !it.isPassword &&
                    com.universal.agent.core.ScopedSearchCommand.allowedField(pkg, viewId)) ||
                    com.universal.agent.security.NavigationSearch.allowed(pkg, viewId, text)
            }
            if (reviewedProvider != null && com.universal.agent.core.ReviewedAppControl.requiresReview(name)) {
                val pkg=checkNotNull(targetPackage)
                val expected=checkNotNull(observed)
                val before=service.snapshot(includeRecentOcr=false)
                com.universal.agent.core.ReviewedAppControl.rejection(name,args,expected,before,pkg)?.let { error(it) }
                approvedNode=resolveReviewedTarget(name,args,before)
                val summary=com.universal.agent.core.ReviewedAppControl.reviewText(name,args,before,pkg,checkNotNull(rewardGoal))
                checkBoundary(granted,name,args)
                automaticStep = automaticAppSteps &&
                    com.universal.agent.core.ReviewedAppControl.automaticStep(name,args,before,pkg,checkNotNull(rewardGoal))
                if (!automaticStep) {
                    if (!service.approval.confirm(summary)) throw ActionDeclined()
                    delay(250)
                }
                checkBoundary(granted,name,args)
                reviewFrame=before
                screened=recheckReviewedAction(granted,name,args,before,approvedNode)
            } else if (AgentActionPolicy.requiresApproval(granted?.mode, name, navigationSearch)) {
                val summary = when (name) {
                    "tap" -> if(args.optString("id").isNotBlank()) {
                        val target = com.universal.agent.control.UiElements.find(checkNotNull(screened).getJSONArray("nodes"), args.getString("id"))
                            ?: error("Target no longer available")
                        "Tap this item: " + target.optString("text").ifBlank { target.optString("description").ifBlank { args.getString("id") } }.take(140) +
                            "\nUygulama: " + service.foregroundPackage()
                    } else "Tap the screen at x=${args.getInt("x")}, y=${args.getInt("y")}. Check the target on the screen."
                    "long_press" -> "Long press at x=${args.getInt("x")}, y=${args.getInt("y")}."
                    "swipe" -> "Swipe from (${args.getInt("x")}, ${args.getInt("y")}) to (${args.getInt("endX")}, ${args.getInt("endY")})."
                    "press_back" -> "Go back one screen."
                    "press_home" -> "Return to the Android home screen."
                    "tap_sequence" -> "Tap these items in order in the same window:\n${args.getJSONArray("ids").joinLabels()}"
                    "launch_app" -> "Open app: ${args.getString("package")}"
                    "open_settings" -> "Open Android settings: ${args.getString("section")}"
                    "type_text" -> "Enter ${args.getString("text").length} characters.\nApp: ${service.resolve(args.getString("id")).packageName}\nFull text:\n${args.getString("text")}"
                    "save_file", "create_document" -> "Create ${args.getString("name")} (${args.getString("text").length} characters).\nFull document:\n${args.getString("text")}"
                    "rename_file" -> "Rename ${args.getString("name")} to ${args.getString("newName")}."
                    "open_file" -> "Open ${args.getString("name")} in a compatible app."
                    else -> error("No approval details available")
                }
                approve(granted, name, args, summary)
                if (name in setOf("tap", "tap_sequence", "long_press", "swipe", "type_text")) {
                    screened = checkedScreen(name, args)
                }
            }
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
                    check(settings.imageConsent) { "Image sharing is off in Settings." }
                    var screen = if(requestedFocus.isNotBlank()) service.observe(true) else checkNotNull(screened)
                    CheckoutGuard.rejection(name, screen)?.let { error(it) }
                    check(!CloudPrivacy.blockedScreen(screen)) { "Sensitive screens cannot be captured." }
                    var nodes = screen.getJSONArray("nodes")
                    check((0 until nodes.length()).none { nodes.getJSONObject(it).optBoolean("password") }) { "Screens containing password fields cannot be captured." }
                    val initialPackage=screen.getString("package");val initialWindow=screen.getInt("windowId")
                    val needsImageApproval = !taskImagesApproved || granted?.mode == AgentAccessMode.HUMAN
                    if (needsImageApproval) {
                        if (!service.approval.confirm("Capture this screen? Editable fields are masked. Check for other personal information. AI tasks send the image to ${settings.providerLabel}. MCP sessions send it to the connected client.")) throw ActionDeclined()
                        delay(300)
                    }
                    checkBoundary(granted, name, args)
                    screen=if(requestedFocus.isNotBlank() && needsImageApproval) service.observe(true) else service.snapshot();nodes=screen.getJSONArray("nodes")
                    CheckoutGuard.rejection(name, screen)?.let { error(it) }
                    check(!CloudPrivacy.blockedScreen(screen)) { "Sensitive screens cannot be captured." }
                    check(screen.getString("package")==initialPackage && screen.getInt("windowId")==initialWindow) {"App or window changed during approval"}
                    check((0 until nodes.length()).none {nodes.getJSONObject(it).optBoolean("password")}) {"Screens containing password fields cannot be captured."}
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
                    val afterNodes=after.getJSONArray("nodes")
                    val sensitiveLayout=(0 until nodes.length()).any {nodes.getJSONObject(it).optBoolean("editable")} ||
                        (0 until afterNodes.length()).any {afterNodes.getJSONObject(it).optBoolean("editable") || afterNodes.getJSONObject(it).optBoolean("password")}
                    if(CloudPrivacy.blockedScreen(after) || after.getString("package")!=initialPackage || after.getInt("windowId")!=initialWindow ||
                        (0 until afterNodes.length()).any {afterNodes.getJSONObject(it).optBoolean("password")} ||
                        (sensitiveLayout && com.universal.agent.core.ScreenConsistency.signature(screen)!=com.universal.agent.core.ScreenConsistency.signature(after))) {
                        bitmap.recycle();error("The screen or a sensitive field changed. No image sent.")
                    }
                    lastImageFrame=service.visualTargetFrame(bitmap,initialPackage,initialWindow)
                    val canvas = Canvas(bitmap); val paint = Paint().apply { color = Color.BLACK }
                    for (i in 0 until nodes.length()) {
                        val node = nodes.getJSONObject(i)
                        if (node.optBoolean("editable")) { val b = node.getJSONArray("bounds"); canvas.drawRect(b.getInt(0).toFloat(), b.getInt(1).toFloat(), b.getInt(2).toFloat(), b.getInt(3).toFloat(), paint) }
                    }
                    var crop=bitmap
                    val navigation=if(name=="inspect_navigation") com.universal.agent.control.NavigationCrop.bounds(args.getString("corner"),bitmap.width,bitmap.height) else null
                    if(navigation!=null) result.put("navigationCorner",args.getString("corner"))
                    if(requestedFocus.isNotBlank() || navigation!=null) {
                        val rectangle=if(navigation!=null) navigation else {
                        val anchor=(if(inspection!=null) inspection.resolve(screen) else com.universal.agent.control.UiElements.focusAnchor(nodes,requestedFocus))
                            ?: error("A unique current label and position are required for inspection.")
                        check(!anchor.optBoolean("editable") && !anchor.optBoolean("password"))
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
                    if (hash == lastImageHash && !taskImagesApproved) result.put("unchanged", true) else { lastImageHash = hash; result.put("image", "data:image/jpeg;base64," + Base64.encodeToString(bytes, Base64.NO_WRAP)) }
                }
                "tap" -> {
                    val id = args.optString("id")
                    val accepted = if (reviewedProvider != null) {
                        val approved=checkNotNull(approvedNode)
                        val node=approved.native
                        recheckReviewedAction(granted,name,args,checkNotNull(reviewFrame),approvedNode)
                        check(!CheckoutGuard.paidControl(node.viewIdResourceName.orEmpty(),
                            node.text?.toString().orEmpty(), node.contentDescription?.toString().orEmpty(),
                            node.stateDescription?.toString().orEmpty())) {"No spending control was tapped."}
                        result.put("actionId",approved.row.getString("id"))
                        node.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK)
                    } else if (id.isNotBlank()) {
                        val checked = checkNotNull(screened)
                        val nodes = checked.getJSONArray("nodes")
                        val target=com.universal.agent.control.UiElements.find(nodes,id) ?: error("Missing or ambiguous target. Use a current row ID or action ID.")
                        check(target.optBoolean("enabled",true)) {"Target disabled. No tap sent."}
                        val canonicalId=target.getString("id")
                        if(target.optString("source") in setOf("ocr","local-shape")) {
                            val b=target.getJSONArray("bounds")
                            service.gesture((b.getInt(0)+b.getInt(2))/2f,(b.getInt(1)+b.getInt(3))/2f)
                        } else {
                            val actualId=com.universal.agent.control.UiActionTargets.resolve(nodes,canonicalId,(64*service.resources.displayMetrics.density).toInt())
                            result.put("actionId",actualId)
                            var n = service.resolve(actualId)
                            val bounds=android.graphics.Rect().also { n.getBoundsInScreen(it) }
                            while (!n.isClickable && n.parent != null) n = n.parent
                            check(n.isEnabled && n.windowId == checked.optInt("windowId") &&
                                n.packageName?.toString() == checked.optString("package")) { "Target changed or disabled." }
                            check(!CheckoutGuard.paidControl(n.viewIdResourceName.orEmpty(), n.text?.toString().orEmpty(),
                                n.contentDescription?.toString().orEmpty(), n.stateDescription?.toString().orEmpty())) {
                                "No spending control was tapped."
                            }
                            n.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK) ||
                                (!bounds.isEmpty && CheckoutGuard.actionRejection("tap",
                                    JSONObject().put("x", bounds.centerX()).put("y", bounds.centerY()), checked) == null &&
                                    service.gesture(bounds.exactCenterX(),bounds.exactCenterY()))
                        }
                    } else service.gesture(args.getInt("x").toFloat(), args.getInt("y").toFloat())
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
                    val live=checkNotNull(approvedNode)
                    recheckReviewedAction(granted,name,args,checkNotNull(reviewFrame),live)
                    check(live.native.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_LONG_CLICK)) {
                        "Android rejected the long press."
                    }
                    result.put("verified",false)
                }
                "drag_control" -> {
                    executeReviewedDrag(granted,args,checkNotNull(reviewFrame),checkNotNull(approvedNode))
                    result.put("verified",false)
                }
                "long_press" -> { check(service.gesture(args.getInt("x").toFloat(), args.getInt("y").toFloat(), duration = 800)) { "Long press canceled." }; result.put("verified", false) }
                "swipe" -> {
                    val guard = reviewFrame?.let { before -> { recheckReviewedAction(granted,name,args,before,approvedNode); Unit } }
                    val accepted=if (automaticStep) {
                        recheckReviewedAction(granted,name,args,checkNotNull(reviewFrame),approvedNode)
                        val action=if(args.getInt("endY")<args.getInt("y"))
                            android.view.accessibility.AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
                        else android.view.accessibility.AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
                        checkNotNull(approvedNode).native.performAction(action)
                    } else service.gesture(args.getInt("x").toFloat(),args.getInt("y").toFloat(),
                        args.getInt("endX").toFloat(),args.getInt("endY").toFloat(),args.optLong("milliseconds",450),guard)
                    check(accepted) {"Android rejected the scroll."}
                    result.put("verified",false)
                }
                "type_text" -> {
                    val id = args.getString("id")
                    val text = args.getString("text")
                    val field = if (reviewedProvider != null) checkNotNull(approvedNode).native else service.resolve(id)
                    val pkg = field.packageName?.toString().orEmpty()
                    val viewId = field.viewIdResourceName.orEmpty()
                    val window = field.windowId
                    val scoped = approvedSearchText != null && approvedSearchText == text && pkg == targetPackage &&
                        com.universal.agent.core.ScopedSearchCommand.allowedField(pkg, viewId)
                    if (reviewedProvider != null) {
                        recheckReviewedAction(granted,name,args,checkNotNull(reviewFrame),approvedNode)
                        val input=android.os.Bundle().apply {
                            putCharSequence(android.view.accessibility.AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,text)
                        }
                        check(field.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_SET_TEXT,input)) {
                            "Couldn't enter text in the approved control."
                        }
                        checkBoundary(granted,name,args)
                        result.put("reviewedTextVerified",field.refresh() && field.windowId==window &&
                            field.packageName?.toString()==pkg && field.isVisibleToUser && field.isEditable &&
                            !field.isPassword && field.text?.toString()==text)
                    } else check(service.setText(id, text)) { "Couldn't enter text" }
                    result.put("verified", false)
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
                    reviewFrame?.let { recheckReviewedAction(granted,name,args,it,null) }
                    check(service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)) { "Back action failed" }
                }
                "press_home" -> check(service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)) { "Home action failed" }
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
                    val pkg = args.getString("package"); check(pkg != service.packageName) { "Orbit cannot control its own permissions or key settings." }
                    launch(service.packageManager.getLaunchIntentForPackage(pkg) ?: error("No launchable app found")); result.put("verified", false)
                }
                "get_device_info" -> result.put("manufacturer", Build.MANUFACTURER).put("model", Build.MODEL).put("android", Build.VERSION.RELEASE).put("api", Build.VERSION.SDK_INT).put("appStorageFreeBytes", StatFs(service.filesDir.path).availableBytes)
                "create_document", "save_file" -> {
                    val folder = tree(); val fileName = filename(args.getString("name")); check(folder.findFile(fileName) == null) { "File already exists. Orbit won't overwrite it." }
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
