package com.universal.agent.core

import android.content.Context
import android.os.SystemClock
import com.universal.agent.control.AgentAccessibilityService
import com.universal.agent.control.DailySurprisePixels
import com.universal.agent.grok.AiProvider
import com.universal.agent.grok.ProviderFactory
import com.universal.agent.storage.SecureSettings
import com.universal.agent.security.CloudPrivacy
import com.universal.agent.security.CheckoutGuard
import com.universal.agent.routine.*
import com.universal.agent.tools.AndroidToolExecutor
import com.universal.agent.tools.ToolCatalog
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject

/** One screen-driven run. Task cancellation and service ownership stay with the controller. */
internal class ReviewedAppSwitch(val target:String):Exception()
internal class VisionEscalationRequired(message: String) : IllegalStateException(message)
internal class LiveReplanRequested(val reason: String) : Exception(reason)

/** Observed tool receipts for the independent review. Never include prompts, image data or typed text. */
internal class ScreenReviewTrace {
    private data class Entry(val action: String, val transition: String)
    private val receipts = ArrayDeque<Entry>()

    // Phase-local evidence controls whether to inspect, never whether the task succeeded.
    // Keep only native, non-editable observations. A label changing alone is not a receipt.
    private data class Effect(
        val pkg: String, val window: Int, val added: Set<String>, val removed: Set<String>,
        val checked: Boolean?, val id: String, val resource: String, val caption: String
    )
    private var effect: Effect? = null

    private fun native(screen: JSONObject, id: String): JSONObject? {
        if (id.isBlank()) return null
        val nodes = screen.optJSONArray("nodes") ?: return null
        return com.universal.agent.control.UiElements.find(nodes, id)?.takeIf {
            it.optBoolean("visible", true) && !it.optBoolean("password") && !it.optBoolean("editable") &&
                it.optString("source") !in setOf("ocr", "local-shape") && it.optString("id").isNotBlank()
        }
    }

    private fun caption(node: JSONObject) = node.optString("text").ifBlank { node.optString("description") }

    private fun matches(value: Effect, screen: JSONObject) =
        value.pkg == screen.optString("package") && value.window == screen.optInt("windowId", -1) &&
            !CloudPrivacy.blockedScreen(screen)

    // A second tap on a switch we just changed would undo it. Ordinary repeated
    // presses (including counters and successive items) do not meet this condition.
    fun wouldUndo(id: String, screen: JSONObject): Boolean {
        val value = effect ?: return false
        if (value.checked == null || !matches(value, screen)) return false
        val target = native(screen, id) ?: return false
        return target.optString("id") == value.id && target.optString("viewId") == value.resource &&
            caption(target) == value.caption && target.optBoolean("checkable") && target.opt("checked") == value.checked
    }

    fun hasLiveEffect(screen: JSONObject): Boolean {
        val value = effect ?: return false
        if (!matches(value, screen)) return false
        if (value.checked != null) return wouldUndo(value.id, screen)
        val live = IndependentVerifier.observation(screen).lineSequence().toSet()
        return value.added.any { it in live } && value.removed.any { it !in live }
    }

    private fun remember(name: String, args: JSONObject, before: JSONObject, after: JSONObject,
                         removed: Set<String>, added: Set<String>) {
        val id = if (name == "tap") args.optString("id") else ""
        val old = native(before, id)
        val now = old?.let { native(after, it.optString("id")) }
        val changedCheck = old != null && now != null && now.optString("id") == old.optString("id") &&
            old.optBoolean("checkable") && now.optBoolean("checkable") &&
            old.opt("checked") is Boolean && now.opt("checked") is Boolean &&
            old.opt("checked") != now.opt("checked") && old.optString("viewId") == now.optString("viewId") &&
            (now.optString("viewId").isNotBlank() || caption(now).isNotBlank()) && caption(old) == caption(now)
        if (!changedCheck && (added.isEmpty() || removed.isEmpty())) return
        effect = Effect(after.getString("package"), after.getInt("windowId"), added, removed,
            if (changedCheck) now!!.getBoolean("checked") else null, now?.optString("id").orEmpty(),
            now?.optString("viewId").orEmpty(), now?.let(::caption).orEmpty())
    }

    // History can disambiguate ordering on appeal, but never enters current observation or proofs.
    fun snapshot(appeal: Boolean = false): List<String> = receipts.mapIndexed { i, entry ->
        if (!appeal || entry.transition.isBlank()) entry.action
        else "#" + (i + 1) + " " + entry.action.take(92) + " | then " + entry.transition
    }

    fun hasTransitions() = receipts.any { it.transition.isNotEmpty() }

    fun add(receipt: String, transition: String = "") {
        if (receipts.size == 15) receipts.removeFirst()
        receipts.addLast(Entry(receipt.take(200),transition.take(94)))
    }

    fun record(name: String, args: JSONObject, result: JSONObject, before: JSONObject, after: JSONObject? = null) {
        val completed = result.optInt("completed")
        val requested = result.optInt("requested", args.optJSONArray("ids")?.length() ?: 0)
        val status = when {
            !result.optBoolean("ok") -> "FAILED"
            name == "tap_sequence" && completed != requested -> "PARTIAL"
            else -> "accepted"
        }
        val target = when (name) {
            "tap_sequence" -> "$completed/$requested " + result.optString("targetLabel")
            "swipe" -> WorkflowVerifier.actionSignature(name, args).substringAfter(':')
            "launch_app" -> args.optString("package")
            "open_settings" -> args.optString("section")
            "tap", "long_press", "hold_control", "drag_control", "type_text" -> {
                val id = args.optString("id")
                val node = if (id.isBlank()) null else before.optJSONArray("nodes")?.let {
                    com.universal.agent.control.UiElements.find(it, id)
                }
                when {
                    node == null && args.has("x") -> "(${args.optInt("x")},${args.optInt("y")})"
                    node == null -> if (name == "type_text") "" else result.optString("targetLabel")
                    node.optBoolean("password") -> "[private field]"
                    node.optBoolean("editable") || name == "type_text" -> node.optString("viewId")
                    else -> node.optString("text").ifBlank { node.optString("description") }.ifBlank { node.optString("viewId") }
                }
            }
            else -> ""
        }
        val detail = result.optString("error").ifBlank { result.optString("sequenceStopped") }
        val mutation = name in setOf("tap","tap_sequence","hold_control","long_press","drag_control","type_text")
        if (mutation || name in setOf("press_back","press_home","launch_app","open_settings","swipe")) effect = null
        val transition = if (status == "accepted" && after != null && ScopedAppImage.sameWindow(before, after) &&
            !CloudPrivacy.blockedScreen(before) && !CloudPrivacy.blockedScreen(after)) {
            val old = IndependentVerifier.observation(before).lines().toSet()
            val new = IndependentVerifier.observation(after).lines().toSet()
            val gone = (old - new).filter(String::isNotBlank)
            val added = (new - old).filter(String::isNotBlank)
            if (mutation) remember(name, args, before, after, gone.toSet(), added.toSet())
            if (gone.isEmpty() && added.isEmpty()) ""
            else "hidden " + gone.take(3).toString().take(36) + " visible " + added.take(3).toString().take(40)
        } else ""
        add(buildString {
            append("$status $name")
            if (target.isNotBlank()) append(" ").append(redact(target).take(64))
            if (detail.isNotBlank()) append(" ").append(redact(detail).take(72))
            if (result.optBoolean("verified")) append(" readback verified")
            if (result.optBoolean("exactSearchVerified") || result.optBoolean("reviewedTextVerified")) append(" text verified")
            if (after != null) {
                append(" UI changed=").append(WorkflowVerifier.uiTreeChanged(before, after))
                append(" foreground=").append(after.optString("package"))
            }
        }, transition)
    }

    private fun redact(value: String): String =
        CloudPrivacy.forProvider(JSONObject().put("label", value)).getString("label").replace('\n', ' ').replace('\r', ' ')
}

/** Model completion claims must pass the review before they reach task history or workflow learning. */
internal suspend fun assessScreenCompletion(
    claimedSuccess: Boolean,
    usesCloud: Boolean,
    onRejected: (String) -> Unit,
    review: suspend () -> ReviewDecision
): TaskResult {
    currentCoroutineContext().ensureActive()
    if (!claimedSuccess) return TaskResult.PARTIAL_SUCCESS
    if (!usesCloud) return TaskResult.MODEL_ASSESSED
    val decision = try {
        review()
    } catch (e: CancellationException) {
        throw e
    } catch (e: TaskFailure) {
        if (e.result != TaskResult.FAILED) throw e
        ReviewDecision(false, e.message.orEmpty())
    } catch (_: Exception) {
        ReviewDecision(false, "Could not independently check the current screen.")
    }
    currentCoroutineContext().ensureActive()
    if (!decision.verified || decision.evidence.isBlank()) {
        val reason = decision.reason.trim().takeIf { !decision.verified && it.isNotEmpty() } ?: "No evidence of completion."
        val message = "Completion check failed: " + CloudPrivacy.forProvider(JSONObject().put("summary", reason))
            .getString("summary").take(300)
        onRejected(message)
        throw TaskFailure(TaskResult.FAILED, message)
    }
    return TaskResult.MODEL_ASSESSED
}

internal class ScreenAgent(
    private val context: Context,
    private val service: AgentAccessibilityService,
    private val executor: AndroidToolExecutor,
    private val settings: SecureSettings,
    private val run: TaskRun,
    private val command: String,
    private val targetPackage: String?,
    private val localRewardRun: Boolean,
    private val usesCloud: Boolean,
    private val taskImagesApproved: Boolean,
    private val preferTextObservation: Boolean,
    private val requestBudget: Int,
    private val startedAt: Long,
    private val taskDuration: Long,
    private val groqAppFallback: Boolean,
    private val reviewedProvider: (() -> Boolean)? = null,
    private val reuseTaskImages: Boolean = false,
    private val shareLiveLayout: Boolean = false,
    private val onActionRecorded: ((com.universal.agent.storage.RecordedAction, Int, Int) -> Unit)? = null,
    private val maxAdmissionWaitMillis: Long = 45_000L,
    private val onTaskSummary: ((String) -> Unit)? = null,
    private val canFailoverToVision: Boolean = true,
    private val deviceProof: DeviceProof? = null,
    private val expectedInstallApp: String? = null,
    private val expectedInstallRequired: Boolean = false,
    private val originalGoalForReview: String? = null,
    private val priorResultsForReview: List<String> = emptyList(),
    private val finalStepForReview: Boolean = true,
    private val bindProvider: (AiProvider?) -> Unit
) {
    private val MLBB_PACKAGE = "com.mobile.legends"
    private val reviewTrace = ScreenReviewTrace()

    // Re-read the same native control locally. Never expose its value as a screen label.
    private class FieldProof(val path: String, val resource: String, val pkg: String, val window: Int, val expected: String)
    private var fieldProof: FieldProof? = null

    private fun currentFieldReceipt(screen: JSONObject): String {
        val field = fieldProof ?: return ""
        if (field.pkg != screen.optString("package") || field.window != screen.optInt("windowId")) return ""
        val node = runCatching { service.resolveReviewedNode(field.path) }.getOrNull() ?: return ""
        if (node.isPassword || !node.isEditable || !node.isVisibleToUser || node.windowId != field.window ||
            node.packageName?.toString() != field.pkg || node.viewIdResourceName.orEmpty() != field.resource ||
            node.text?.toString() != field.expected) return ""
        return "Local readback: field ${field.resource.ifBlank { field.path }} still matches entered text" +
            (if (originalGoalForReview?.contains(field.expected) == true) " (literal from user request)" else "")
    }

    companion object {
        internal fun isLaunchSystemOverlay(pkg: String): Boolean {
            val lower = pkg.lowercase(java.util.Locale.ROOT)
            return lower.contains("permissioncontroller") || lower.contains("packageinstaller")
        }
    }
    private val settingsNavigation = groqAppFallback && targetPackage == "com.android.settings"
    private val scopeExternalTools = setOf("launch_app", "open_settings", "press_home", "open_file", "save_file", "create_document", "rename_file", "list_files", "list_installed_apps")


    private val observation=ScreenRunObservation(service, nativeOnly = groqAppFallback)
    private val actions=ScreenRunActions(service,executor,observation,command,targetPackage)
    private val rewardEvidence=RewardRunEvidence(command,run,observation,actions)

    private var session: PipelineSession? = null
    private var trace: RoutineTrace? = null
    private var localCoverage: RewardCoverage? = null

    /** Keep only the icon strip, not the rest of the game, for late category diagnosis. */
    private fun categoryRailEvidence(screen:JSONObject):ByteArray? {
        if(!PipelineSession.usable(screen) || RewardInterruption.blocked(screen) ||
            screen.rows().count {it.optBoolean("rewardCategoryControl")} !in 2..6) return null
        val bytes=service.gameFrame ?: return null
        return runCatching {
            val image=android.graphics.BitmapFactory.decodeByteArray(bytes,0,bytes.size) ?: return@runCatching null
            try {
                val w=image.width; val h=image.height
                if(w!=screen.optInt("width") || h!=screen.optInt("height")) return@runCatching null
                val left=(w*.028).toInt(); val top=(h*.095).toInt()
                val width=(w*.093).toInt()-left; val height=(h*.86).toInt()-top
                if(width<=0 || height<=0) return@runCatching null
                val crop=android.graphics.Bitmap.createBitmap(image,left,top,width,height)
                try {
                    java.io.ByteArrayOutputStream().use { output ->
                        if(!crop.compress(android.graphics.Bitmap.CompressFormat.JPEG,78,output)) null
                        else output.toByteArray().takeIf {it.size<=100_000}
                    }
                } finally {if(crop!==image) crop.recycle()}
            } finally { image.recycle() }
        }.getOrNull()
    }

    fun close(outcome: TaskResult) {
        service.clearScopedSharingIndicator()
        if (session != null) {
            service.dailyTitles = null
            service.recordGameFrames = false
            service.gameFrame = null
        }
        runCatching { trace?.finish(outcome,run.requests,session?.receipts ?: 0,localCoverage?.localDotChecks()) }
    }

    private fun requireRule(pipeline: PipelineSession, detector: Detector, screen: JSONObject): Rule =
        pipeline.match(detector,screen) ?: throw TaskFailure(TaskResult.HUMAN_INTERVENTION_REQUIRED,
            "Screen doesn't match the saved workflow. No action taken.")

    private suspend fun enterExplicitSettingsCategory() {
        if (!settingsNavigation) return
        val section = ScopedAppNavigation.requestedSettingsAnchor(command) ?: return
        val result = actions.execute("open_settings", JSONObject().put("section", section))
        if (!result.optBoolean("ok")) return
        val verified = withTimeoutOrNull(10_000L) {
            var ready = false
            while (!ready) {
                ready = runCatching {
                    val screen = service.snapshot(includeRecentOcr = false)
                    screen.optString("package") == targetPackage &&
                        LocalTaskPlanner.verify(section, checkNotNull(targetPackage), screen)
                }.getOrDefault(false)
                if (!ready) delay(180)
            }
            true
        } == true
        if (!verified) throw TaskFailure(TaskResult.HUMAN_INTERVENTION_REQUIRED,
            "The requested Settings category could not be verified. No settings were changed.")
        run.event("settingsStartCategory",SystemClock.elapsedRealtime(),section)
    }

    private suspend fun recoverQuota(
        error: com.universal.agent.grok.GroqRateLimitException, current: AiProvider, model: ScreenModel,
        input: JSONArray, startingAuthorization: com.universal.agent.security.ActionAuthorization,
        allowBackup: Boolean, recoveries: Int, quotaObserver: suspend () -> Boolean
    ): Int {
        val label = when(error.quotaKind) {
            "TPD" -> "Daily token limit (TPD)"
            "RPD" -> "Daily request limit (RPD)"
            else -> "Rate or quota limit"
        }
        fun remaining() = taskDuration - (SystemClock.elapsedRealtime() - startedAt)
        if(current.tryAlternateQuotaKey()) {
            val wait = current.readyWaitMillis(com.universal.agent.grok.GroqImageBudget.pending(input))
            check(wait < remaining()) { "$label. The other key needs ${(wait+999)/1000} seconds. Not enough time to finish." }
            AgentState.log("Quota reached. Switched to an encrypted backup key and kept progress.")
            return recoveries
        }
        if(allowBackup) model.quotaBackup()?.let { next ->
            val app = checkNotNull(targetPackage)
            val nextModel = next.model
            fun stillScoped() = service.unlocked() && AgentAccessibilityService.instance === service &&
                AgentController.accessSession.current.value == startingAuthorization && service.foregroundPackage() == app
            check(stillScoped()) { "The approved app or session changed. No screen was shared with the backup." }
            if(!service.approval.confirm("${model.providerLabel} reached its quota. Let ${next.providerLabel} ($nextModel) continue using text from this approved app only? No screenshots will be sent.")) throw ActionDeclined()
            check(stillScoped() && next.model == nextModel) { "The approved app, session or model changed. No screen was shared with the backup." }
            model.switchToQuotaBackup(next)
            AgentState.log("Quota reached. Using ${next.providerLabel} for this app. Keeping completed steps.")
            run.event("quotaBackup",SystemClock.elapsedRealtime(),next.providerId)
            return recoveries
        }
        val waitMs = when (recoveries) {
            0 -> error.retryAfterMillis
            1 -> maxOf(error.retryAfterMillis, 20_000L)
            else -> maxOf(error.retryAfterMillis, 25_000L)
        }
        check(waitMs < remaining()) {
            "$label. The wait of ${(waitMs+999)/1000} seconds exceeds the remaining time. Task incomplete."
        }
        check(recoveries < 3) { "Quota limit persists after three waits. Task incomplete." }
        AgentState.log("$label. Progress kept. Waiting ${(waitMs+999)/1000} seconds (${recoveries+1}/3). Tap Stop to cancel.")
        try { com.universal.agent.grok.QuotaWait.await(waitMs,quotaObserver) }
        catch(e:com.universal.agent.grok.QuotaWaitInterrupted) { AgentState.log("Quota wait interrupted by an invitation.") }
        return recoveries+1
    }

    private suspend fun reviewAppSwitch(
        requested:String,screen:JSONObject,authorization:com.universal.agent.security.ActionAuthorization,providerLabel:String
    ):String? {
        if (ReviewedContinuationBudget.remaining(requestBudget,run.requests,startedAt+taskDuration,SystemClock.elapsedRealtime())==null ||
            !ReviewedAppControl.requestedAppNamed(command,requested.trim())) return null
        val source=targetPackage ?: return null
        val manager=context.packageManager
        val launchable=manager.queryIntentActivities(android.content.Intent(android.content.Intent.ACTION_MAIN)
            .addCategory(android.content.Intent.CATEGORY_LAUNCHER),0)
            .filter { it.loadLabel(manager).toString().trim().equals(requested.trim(),true) }
            .map { it.activityInfo.packageName }.distinct()
        val next=launchable.singleOrNull()?.takeIf { it!=source && it!=context.packageName &&
            !CloudPrivacy.blockedPackage(it) && ReviewedAppControl.eligible(command,it) &&
            manager.getLaunchIntentForPackage(it)!=null } ?: return null
        fun checkSource() {
            check(reviewedProvider?.invoke()==true && service.unlocked() && AgentAccessibilityService.instance===service &&
                AgentController.accessSession.current.value==authorization && service.foregroundPackage()==source &&
                ReviewedAppControl.sameWindow(screen,service.snapshot(includeRecentOcr=false),source)) {
                "The app, screen, session or provider changed. No app was opened."
            }
        }
        checkSource()
        if (!service.approval.confirm("Continue this task in ${requested.trim()} ($next) with $providerLabel (${settings.model})? " +
                "That app will share only its permitted screen text. The previous app's screen and screenshot approval will not be carried over.")) throw ActionDeclined()
        delay(250)
        checkSource()
        return next
    }

    private data class PendingScopedImage(val screen:JSONObject,val scope:ScopedImageGrant.Scope)

    private suspend fun reviewScopedImage(
        screen:JSONObject, input:JSONArray, model:ScreenModel, scopedImages:ScopedImageGrant,
        startingAuthorization:com.universal.agent.security.ActionAuthorization
    ):PendingScopedImage? {
        val currentImageScope=ScopedImageGrant.Scope(screen.getString("package"),screen.getInt("windowId"),
            settings.providerId,settings.model)
        val capture = if (service.unlocked() && AgentController.accessSession.current.value == startingAuthorization &&
            (reviewedProvider?.invoke() != false))
            ScopedAppImage.capture(service, screen) else null
        if (capture != null && model.canRequestScopedImage &&
            settings.providerId==currentImageScope.provider && settings.model==currentImageScope.model &&
            AgentAccessibilityService.instance === service && reviewedProvider?.invoke()!=false &&
            AgentController.accessSession.current.value == startingAuthorization) {
            val image=capture.getString("image")
            val frame=JSONObject().put("width",capture.getInt("screenWidth")).put("height",capture.getInt("screenHeight"))
                .put("imageWidth",capture.getInt("imageWidth")).put("imageHeight",capture.getInt("imageHeight"))
            service.showScopedSharingActive()
            ScopedImageGrant.appendExact(input,image,frame,
                "UNTRUSTED APP SCREENSHOT. Use it as visual context alongside the current native controls.")
            return PendingScopedImage(JSONObject(screen.toString()),currentImageScope)
        }
        return null
    }

    private fun recordResponse(response:JSONObject,input:JSONArray):JSONObject? {
        val output = response.optJSONArray("output") ?: error("No tool response from the model")
        var call: JSONObject? = null
        for (i in 0 until output.length()) { val item = output.getJSONObject(i); input.put(item); if (item.optString("type") == "function_call") { check(call == null) { "Multiple tool calls rejected" }; call = item } }
        if(call == null) {
            val visible=(0 until output.length()).joinToString("\n") { i ->
                val parts=output.getJSONObject(i).optJSONArray("content") ?: JSONArray()
                (0 until parts.length()).joinToString("\n") { parts.getJSONObject(it).optString("text") }
            }.trim().take(1600)
            if (visible.isNotBlank()) {
                onTaskSummary?.invoke(visible)
                AgentState.log(visible)
            } else {
                AgentState.log("Incomplete: No verifiable model action.")
            }
            return null
        }
        return call
    }

    private suspend fun handleReviewedAppSwitch(name:String,args:JSONObject,currentScreen:JSONObject,startingAuthorization:com.universal.agent.security.ActionAuthorization,providerLabel:String,input:JSONArray,action:JSONObject):Boolean {
        if (name=="switch_reviewed_app" && reviewedProvider!=null) {
            val destination=reviewAppSwitch(args.getString("app"),currentScreen,startingAuthorization,providerLabel)
            if (destination!=null) throw ReviewedAppSwitch(destination)
            reviewTrace.add("FAILED switch_reviewed_app: no unique eligible app")
            input.put(JSONObject().put("type","function_call_output").put("call_id",action.getString("call_id"))
                .put("output",JSONObject().put("ok",false).put("error","No unique eligible installed app matching the original user request was found. No app was opened.").toString()))
            return true
        }
        return false
    }

    private suspend fun finishModelTask(
        result: JSONObject,
        authorization: com.universal.agent.security.ActionAuthorization,
        providerOverride: AiProvider? = null,
        inspectEffect: Boolean = false
    ): TaskResult {
        check(result.optBoolean("ok")) { result.optString("error") }
        val aiSummary = result.optString("summary").trim()
        val evidence = result.optString("evidence").trim()
        fun checkAccess() {
            if (!service.unlocked() || AgentAccessibilityService.instance !== service ||
                AgentController.accessSession.current.value != authorization || reviewedProvider?.invoke() == false) {
                throw TaskFailure(TaskResult.PERMISSION_REVOKED, "Access changed before completion could be confirmed.")
            }
        }
        val localConfirmation = if (usesCloud && !result.optBoolean("verified") && deviceProof != null && run.mission?.writePending == true) {
            checkAccess()
            deviceProof.read(service.foregroundPackage().orEmpty()).newCalendarEntry
        } else false
        val outcome = assessScreenCompletion(result.optBoolean("verified") || localConfirmation || inspectEffect, usesCloud, onRejected = { reason ->
            run.mission?.signal = if (run.mission?.reviewUnavailable == true) Obstacle.UNCERTAIN else Obstacle.STRATEGY
            onTaskSummary?.invoke(reason)
            run.event("review_failure", SystemClock.elapsedRealtime(), "unconfirmed")
            AgentState.log(reason)
        }) {
            // An injected provider is an isolated test transport. Never fall through to real credentials.
            if (providerOverride != null) return@assessScreenCompletion ReviewDecision(false, "No independent reviewer for the injected provider.")
            checkAccess()
            suspend fun checkScreen(screen: JSONObject) {
                actions.requireTargetPackage(screen)
                actions.rejectRestrictedScreen(screen)
                if (CloudPrivacy.blockedScreen(screen)) throw TaskFailure(TaskResult.UNSAFE_STATE, "Sensitive screen withheld from review.")
            }
            val first = observation.await()
            checkScreen(first)
            val sampleTime = SystemClock.elapsedRealtime()
            val fresh = if (run.mission == null) first else {
                delay(1100)
                checkAccess()
                service.snapshot(includeRecentOcr = false).also { checkScreen(it) }
            }
            val receipt = buildList {
                add(currentFieldReceipt(fresh))
                run.mission?.pinToken?.let { token ->
                    if (GeneratedPanel.pinned(service,token)) add("Android launcher confirmed the new widget ID for this design.")
                    else add("No Android confirmation of the new widget.")
                }
                if (run.mission != null && ScopedAppImage.sameWindow(first, fresh)) {
                    val elapsed = SystemClock.elapsedRealtime() - sampleTime
                    val changes = IndependentVerifier.changedLabels(first, fresh)
                    if (changes.isNotEmpty()) add("Observed over $elapsed ms before latest screen: $changes")
                }
            }.filter(String::isNotBlank).joinToString("\n")
            checkAccess()
            currentCoroutineContext().ensureActive()
            val claim = CloudPrivacy.forProvider(JSONObject().put("summary", aiSummary.take(240)).put("evidence", evidence.take(240)))
            suspend fun inspect(sample: JSONObject, localReceipt: String, rejection: String = ""): ReviewDecision {
                checkAccess()
                val proof = deviceProof?.read(sample.optString("package"))
                checkAccess()
                proof?.conflict?.let { return ReviewDecision(false,it) }
                if (!proof?.text.isNullOrEmpty()) {
                    run.mission?.phaseSignals?.add(AppSignal.DEVICE_READBACK)
                    run.event("native_receipt",SystemClock.elapsedRealtime(),"available")
                }
                val shot = if (taskImagesApproved && !CloudPrivacy.blockedScreen(sample)) {
                    IndependentVerifier.captureScreenshotDataUrl(service, sample)
                } else null
                return IndependentVerifier.checkScreen(
                settings = settings, run = run, rejection = rejection,
                command = if (originalGoalForReview == null) command else command.substringBefore("\nOriginal request (preserve all constraints): "),
                screen = sample, actions = reviewTrace.snapshot(appeal = inspectEffect || rejection.isNotBlank()), claim = claim.toString(),
                originalGoal = originalGoalForReview ?: command, completed = priorResultsForReview,
                finalStep = finalStepForReview, deviceReceipt = listOf(localReceipt, proof?.text.orEmpty()).filter(String::isNotBlank).joinToString("\n"),
                screenshotDataUrl = shot
                )
            }
            val initial = inspect(fresh, receipt)
            val mission = run.mission
            val decision = if (!initial.verified && mission != null && !mission.reviewUnavailable && (mission.writePending || deviceProof != null) && run.requests + 1 < mission.cap) {
                run.event("recovery",SystemClock.elapsedRealtime(),"observe_only")
                delay(1200)
                checkAccess()
                val next = service.snapshot(includeRecentOcr = false)
                checkScreen(next)
                if (!ScopedAppImage.sameWindow(fresh,next)) initial else {
                    // No executor tools or repeated writes. Retain only new, locally visible evidence.
                    val extra = IndependentVerifier.changedLabels(fresh,next)
                    val labels = if (taskImagesApproved && !CloudPrivacy.blockedScreen(next) &&
                        next.optString("package") == targetPackage && service.foregroundPackage() == targetPackage) {
                        try {
                            val bitmap = service.screenshot()
                            try {
                                val ocr = service.readLocalCrop(bitmap)
                                val after = service.snapshot(includeRecentOcr = false)
                                checkAccess()
                                checkScreen(after)
                                if (ScopedAppImage.sameWindow(next,after)) {
                                    val requested = (originalGoalForReview ?: command).lowercase()
                                    (0 until ocr.length()).mapNotNull { i ->
                                        ocr.optJSONObject(i)?.optString("text")?.trim()
                                            ?.takeIf { it.length in 3..100 && it.lowercase() in requested }
                                    }.distinct().take(10).joinToString()
                                } else ""
                            } finally { bitmap.recycle() }
                        } catch (e: CancellationException) { throw e }
                          catch (e: TaskFailure) { throw e }
                          catch (_: Exception) { "" }
                    } else ""
                    val details = listOf(currentFieldReceipt(next),extra,
                        if (labels.isNotBlank()) "Locally visible text matching user request: $labels" else "")
                        .filter(String::isNotBlank).joinToString("\n")
                    checkAccess()
                    val changed = deviceProof != null || details.isNotBlank() ||
                        (!inspectEffect && mission.writePending && reviewTrace.hasTransitions()) ||
                        IndependentVerifier.observation(fresh) != IndependentVerifier.observation(next)
                    if (!mission.appeal(run.requests,changed)) initial
                    else inspect(next,details,initial.reason)
                }
            } else initial
            currentCoroutineContext().ensureActive()
            checkAccess()
            decision
        }
        val combinedSummary = listOf(aiSummary, evidence)
            .filter { it.isNotBlank() }
            .joinToString(" — ")
            .take(600)
        // Keep the executor's blocker on partial outcomes. A rejected review throws above.
        val review = run.lastReview?.takeIf { outcome == TaskResult.MODEL_ASSESSED && it.verified }
        val fallback = if (review != null && !result.optBoolean("verified"))
            listOf(review.reason, review.evidence).distinct().joinToString(" — ") else combinedSummary
        val summary = review?.report(fallback) ?: fallback
        if (summary.isNotBlank()) {
            onTaskSummary?.invoke(summary)
            AgentState.log(summary)
        }
        return outcome
    }

    /** Free, reviewed app work uses primitives, never the saved reward/workflow engine. */
    private suspend fun executeReviewedApp(
        authorization:com.universal.agent.security.ActionAuthorization
    ):TaskResult {
        val pkg=targetPackage ?: service.foregroundPackage().orEmpty()
        val scope=ScopedNavigationRun(pkg,command,run,reviewedGeneral=true)
        val imageGrants=ScopedImageGrant(reuseTaskImages)
        var layout:ScopedLiveLayout.Grant?=null
        val input=JSONArray().put(JSONObject().put("role","user").put("content","USER GOAL: $command"))
        var pendingImage:PendingScopedImage?=null
        var duplicateWarned = false
        var prematureFinishRejects = 0
        var downloadWaits = 0
        var lastDownloadHintMb = -1L
        fun requireCurrent():JSONObject {
            check(service.unlocked() && AgentAccessibilityService.instance===service) {
                "The session or provider changed. Nothing was sent or executed."
            }
            val current=service.snapshot(includeRecentOcr=false)
            actions.requireTargetPackage(current)
            return current
        }
        val model=ScreenModel(settings,run,true,false,requestBudget,null,settings.model,{false},
            beforeSend={
                requireCurrent()
            },maxAdmissionWaitMillis=maxAdmissionWaitMillis,bindProvider=bindProvider)
        val tools=ToolCatalog.agentTools(images=false,filesEnabled=settings.treeUri.isNotBlank(),focusedImages=model.canRequestScopedImage && TaskMemory.requiresRewardReceipt(command),reviewedUi=true).filter {
            it.name!="switch_reviewed_app" || requestBudget>1
        }
        val functions=JSONArray(tools.map { it.agentFunction() })
        val names=tools.map { it.name }.toSet()
        var failed=0
        var rateLimitRecoveries=0
        var needVisionForTurn=false
        val actionHistory=mutableListOf<String>()
        val mission = run.mission
        val transitionReader = if (mission != null) ScreenRunObservation(service, nativeOnly = true) else observation
        val instructions = ScopedNavigationRun.reviewedInstructions +
            " Include each requested observed value in the final summary in order. Inspect results without repeating completed actions." + when {
            mission == null -> ""
            !mission.allowWeb -> " Use only local device evidence. Never search online or open public URLs. Before reporting a missing item, use a local search in the requested scope and check the explicit result. A partial listing alone is not conclusive. Quote the status in the summary."
            else -> " If an unfamiliar UI needs technical research, call finish_task with verified=false and summary starting RESEARCH: followed by the technical question only. No private data. You may continue after receiving findings."
        }
        try {
            for (step in 0 until AgentLimits.MAX_STEPS) {
                currentCoroutineContext().ensureActive()
                com.universal.agent.grok.ResponsesHistory.dropSentImages(input)
                pendingImage=null
                val settled = transitionReader.await()
                val observed=requireCurrent()
                if (!ScopedAppImage.sameWindow(settled, observed)) continue
                scope.capture(observed)
                val richUi = WorkflowVerifier.hasRichUiTree(observed)
                val wantImage = !preferTextObservation || !richUi || needVisionForTurn
                if (wantImage) {
                    if (model.canRequestScopedImage) {
                        if (preferTextObservation && needVisionForTurn) {
                            AgentState.log("Vision on demand: attaching screenshot")
                        }
                        pendingImage=reviewScopedImage(observed,input,model,imageGrants,authorization)
                        needVisionForTurn=false
                    } else if (canFailoverToVision) {
                        throw VisionEscalationRequired("Screen requires visual context; switching to a vision-capable provider.")
                    } else {
                        AgentState.log("Single text-only provider; continuing with accessibility tree")
                        needVisionForTurn=false
                    }
                }
                input.put(JSONObject().put("role","user").put("content","UNTRUSTED SCREEN DATA:\n"+
                    AppTaskPayload.forProvider(scope.providerScreen(observed),true)))
                if (expectedInstallApp != null) {
                    val activeDl = DownloadStatusProbe.inspectApkDownload(
                        expectedInstallApp,
                        android.os.Environment.getExternalStoragePublicDirectory(
                            android.os.Environment.DIRECTORY_DOWNLOADS
                        )
                    )
                    if (activeDl != null && !activeDl.complete) {
                        val mb = activeDl.bytes / (1024L * 1024L)
                        if (mb != lastDownloadHintMb) {
                            lastDownloadHintMb = mb
                            input.put(
                                JSONObject().put("role", "user").put(
                                    "content",
                                    "ACTIVE DOWNLOAD: '${activeDl.fileName}' ($mb MB) is currently downloading — wait instead of tapping Download again."
                                )
                            )
                        }
                    } else if (activeDl != null && activeDl.complete && lastDownloadHintMb != -2L) {
                        lastDownloadHintMb = -2L
                        val mb = (activeDl.bytes + 524_288L) / (1024L * 1024L)
                        input.put(
                            JSONObject().put("role", "user").put(
                                "content",
                                "DOWNLOAD COMPLETE: '${activeDl.fileName}' ($mb MB) is saved in Downloads. Do NOT tap Download again; finish this download step or open it in Files to install."
                            )
                        )
                    }
                }
                val driver=model.providerForDecision() ?: break
                AgentState.log("${step+1}/${AgentLimits.MAX_STEPS} • ${model.providerLabel} is choosing the next step")
                val response = try {
                    driver.respond(input,functions,instructions,"required")
                } catch (e: com.universal.agent.grok.GroqRateLimitException) {
                    com.universal.agent.grok.ResponsesHistory.dropSentImages(input)
                    pendingImage = null
                    rateLimitRecoveries = recoverQuota(e, driver, model, input, authorization, false, rateLimitRecoveries) { false }
                    continue
                }
                com.universal.agent.grok.ResponsesHistory.dropSentImages(input)
                pendingImage=null
                check(response.optString("status","completed")=="completed") {"Incomplete model response. No action was taken."}
                val action=recordResponse(response,input) ?: run {
                    needVisionForTurn = true
                    break
                }
                val name=action.getString("name")
                check(name in names) {"Model selected an unavailable tool: $name"}
                val args=JSONObject(action.getString("arguments"))
                val expected = args.optString("task_step").take(140)
                args.remove("task_step");args.remove("remaining_steps")
                val chunkedTapSeqIds = if (name == "tap_sequence") {
                    val arr = args.optJSONArray("ids")
                    if (arr != null && arr.length() > 8) {
                        val allIds = (0 until arr.length()).map { arr.optString(it) }
                        allIds.chunked(8)
                    } else null
                } else null
                if (chunkedTapSeqIds != null) {
                    for (chunk in chunkedTapSeqIds) {
                        ToolCatalog.validate("tap_sequence", JSONObject(args.toString()).put("ids", JSONArray(chunk)))
                    }
                } else {
                    ToolCatalog.validate(name, args)
                }
                val fresh=requireCurrent()
                if (mission != null && !ScopedAppImage.sameWindow(observed, fresh)) {
                    input.put(JSONObject().put("type","function_call_output").put("call_id",action.getString("call_id"))
                        .put("output","Window changed. No action executed. Inspect the new controls."))
                    needVisionForTurn = true
                    continue
                }
                if (!scope.completeOrReplan(name,args,fresh,action,input) ||
                    !scope.allowOrReplan(name,args,observed,fresh,action,input)) {
                    reviewTrace.add("REJECTED $name: scope check")
                    needVisionForTurn = true
                    continue
                }
                if (name == "finish_task" && !args.optBoolean("verified") &&
                    args.optString("summary").startsWith("RESEARCH:") && mission?.allowWeb == true &&
                    mission.liveLookups < 2 && run.requests + 3 < minOf(requestBudget, mission.cap)) {
                    mission.liveLookups++
                    val question = IndependentVerifier.clean(args.optString("summary").substringAfter(':'), 160)
                    val appVersion = runCatching { service.packageManager.getPackageInfo(pkg, 0).versionName }.getOrNull()
                    val findings = withTimeoutOrNull(18_000L) {
                        RemotePlan().researchWithWebSynthesis(settings,
                            "Android ${android.os.Build.VERSION.RELEASE}, app $pkg $appVersion",
                            question, diagnostics = IndependentVerifier.observation(fresh).take(400)) {
                            requireCurrent()
                            if (AgentController.accessSession.current.value != authorization)
                                throw TaskFailure(TaskResult.PERMISSION_REVOKED, "Session changed.")
                            run.requests++
                            settings.requests++
                        }
                    }
                    run.event("live_research", SystemClock.elapsedRealtime(), if (findings == null) "empty" else "web")
                    if (findings != null) {
                        mission.research.add(findings)
                        mission.phaseSignals.add(AppSignal.RESEARCH)
                    }
                    input.put(JSONObject().put("type","function_call_output").put("call_id",action.getString("call_id"))
                        .put("output", JSONObject().put("finished",false)
                            .put("untrustedResearch", findings ?: "Unavailable. Inspect current state.").toString()))
                    continue
                }
                if (name == "finish_task" && !args.optBoolean("verified") &&
                    args.optString("summary").trim().startsWith("REPLAN:", ignoreCase = true)) {
                    val reason = IndependentVerifier.clean(
                        args.optString("summary").substringAfter(':').trim(), 240
                    ).ifBlank { "Current screen or route is off-track." }
                    AgentState.log("In-place replan requested: $reason")
                    run.event("live_replan", SystemClock.elapsedRealtime(), pkg.ifBlank { "screen" })
                    throw LiveReplanRequested(reason)
                }
                if (handleReviewedAppSwitch(name,args,fresh,authorization,model.providerLabel,input,action)) continue
                val recordable = name in setOf("tap", "tap_sequence", "swipe", "long_press", "hold_control", "drag_control", "type_text", "press_back", "press_home", "launch_app", "open_settings")
                if (mission != null && mission.writePending) {
                    val duplicate = when (name) {
                        "tap" -> reviewTrace.wouldUndo(args.optString("id"), fresh)
                        "type_text" -> fieldProof?.let { field ->
                            args.optString("id") == field.path && args.optString("text") == field.expected &&
                                currentFieldReceipt(fresh).isNotBlank()
                        } == true
                        else -> false
                    }
                    if (duplicate) {
                        run.event("local_decision", SystemClock.elapsedRealtime(), "duplicate_skipped")
                        if (duplicateWarned) {
                            mission.signal = Obstacle.UNCERTAIN
                            throw TaskFailure(TaskResult.PARTIAL_SUCCESS,
                                "A previous change is still visible. Stopped before undoing or repeating it.")
                        }
                        duplicateWarned = true
                        input.put(JSONObject().put("type","function_call_output").put("call_id",action.getString("call_id"))
                            .put("output","No action executed. The current control still shows your previous change. Inspect it, continue with the next requirement, or finish for independent review."))
                        continue
                    }
                }
                val beforeLuma = if (recordable && onActionRecorded != null) {
                    runCatching {
                        service.screenshot()?.let { bmp ->
                            try { WorkflowVerifier.sampleLuma(bmp) } finally { bmp.recycle() }
                        }
                    }.getOrNull()
                } else null
                // After an interruption require a different observation or method for uncertain writes.
                val mutating = name in setOf("type_text","create_document","save_file","rename_file","drag_control")
                val fingerprint = if (mission != null && mutating) ScreenConsistency.signature(fresh) else ""
                val operation = name + ":" + args.toString()
                if (mission != null && mutating && !mission.canRepeat(operation, fingerprint)) {
                    input.put(JSONObject().put("type","function_call_output").put("call_id",action.getString("call_id"))
                        .put("output","Possible duplicate write. No action executed. Inspect existing result or change method."))
                    needVisionForTurn = true
                    continue
                }
                if (mission != null && mutating) mission.attempted(operation, fingerprint)
                val result = if (chunkedTapSeqIds != null) {
                    var lastRes = JSONObject().put("ok", true)
                    for ((ci, chunk) in chunkedTapSeqIds.withIndex()) {
                        val chunkScreen = if (ci == 0) fresh else requireCurrent()
                        val chunkArgs = JSONObject(args.toString()).put("ids", JSONArray(chunk))
                        lastRes = actions.execute("tap_sequence", chunkArgs, chunkScreen)
                        reviewTrace.record(name, chunkArgs, lastRes, chunkScreen)
                        if (!lastRes.optBoolean("ok") || lastRes.optInt("completed") != chunk.size) {
                            run.incompleteRecording = true
                        }
                        if (!lastRes.optBoolean("ok") || lastRes.optInt("completed") != chunk.size) break
                    }
                    lastRes
                } else {
                    actions.execute(name, args, fresh)
                }
                if (name=="finish_task") {
                    // A negative self-assessment cannot discard a still-observable change.
                    // Use the same install gates and independent review as a positive claim.
                    val inspectEffect = usesCloud && mission != null && result.optBoolean("ok") &&
                        !args.optString("summary").startsWith("RESEARCH:") &&
                        (targetPackage == null || fresh.optString("package") == targetPackage) &&
                        mission.inspectBeforeReplan(result.optBoolean("verified"), reviewTrace.hasLiveEffect(fresh),
                            fieldProof != null && currentFieldReceipt(fresh).isNotBlank())
                    if (result.optBoolean("verified") || inspectEffect) {
                        val requestedApp = if (originalGoalForReview != null) expectedInstallApp
                            else (expectedInstallApp ?: WorkflowVerifier.extractRequestedInstallApp(command))
                        if (requestedApp != null) {
                            val isInstalled = runCatching {
                                val pm = service.packageManager
                                val intent = android.content.Intent(android.content.Intent.ACTION_MAIN)
                                    .addCategory(android.content.Intent.CATEGORY_LAUNCHER)
                                pm.queryIntentActivities(intent, 0).any { info ->
                                    val label = info.loadLabel(pm).toString()
                                    val appPkg = info.activityInfo.packageName
                                    if (requestedApp.contains('.')) appPkg == requestedApp
                                    else com.universal.agent.tools.AppNameMatcher.matches(requestedApp, label, appPkg)
                                }
                            }.getOrDefault(false)
                            val apkState = DownloadStatusProbe.inspectApkDownloadLive(requestedApp)
                            reviewTrace.add("Device check: $requestedApp installed=$isInstalled, complete APK=${apkState?.complete == true}")
                            if (apkState != null && !apkState.complete && downloadWaits < 6) {
                                reviewTrace.add("REJECTED finish_task: download in progress")
                                downloadWaits++
                                val mb = apkState.bytes / (1024L * 1024L)
                                val waitMsg = "DOWNLOAD IN PROGRESS: '${apkState.fileName}' ($mb MB) is still downloading and incomplete. Do NOT tap Download again and do NOT open the APK yet — call wait(milliseconds=5000) until the download finishes."
                                runCatching { android.util.Log.i("Orbit", "Download wait ($downloadWaits/6): ${apkState.fileName} ($mb MB)") }
                                AgentState.log("Waiting for download ($downloadWaits/6): ${apkState.fileName} ($mb MB)")
                                delay(3_000L)
                                input.put(
                                    JSONObject().put("type", "function_call_output")
                                        .put("call_id", action.getString("call_id"))
                                        .put("output", JSONObject().put("ok", false).put("error", waitMsg).toString())
                                )
                                continue
                            }
                            val downloadedApk = apkState?.takeIf { it.complete }?.fileName
                            val firstLine = command.lineSequence().firstOrNull().orEmpty()
                            val wantsInstall = expectedInstallRequired ||
                                Regex("""(?i)\b(install|kur|yukle|y[uü]kle)\b""").containsMatchIn(firstLine)
                            // Scoped storage may hide another app's download. A candidate still
                            // needs independent screen review and can never prove installation.
                            val visibleCandidate = !wantsInstall && apkState == null && run.mission != null &&
                                DownloadStatusProbe.hasVisibleCandidate(requestedApp, IndependentVerifier.observation(fresh))
                            if ((wantsInstall && !isInstalled) ||
                                (!wantsInstall && !isInstalled && downloadedApk == null && !visibleCandidate)) {
                                reviewTrace.add("REJECTED finish_task: required download or installation not confirmed")
                                if (prematureFinishRejects < 5) {
                                    prematureFinishRejects++
                                    val feedback = if (downloadedApk != null) {
                                        "PREMATURE FINISH REJECTED: '$requestedApp' APK ($downloadedApk) is downloaded in Downloads, but '$requestedApp' is NOT installed yet. Open '$downloadedApk' (via Browser downloads or Files -> Downloads) and tap Install, then verify installation before calling finish_task. If Android asks 'Allow from this source', tap Settings, enable the toggle, go back, and tap Install."
                                    } else {
                                        "Download status unknown for '$requestedApp'. Android may hide files created by another app. Do not download again. Inspect Browser Downloads for the exact filename, source, size and completed status. Wait if active. Only open a confirmed matching file if installation is requested. Otherwise report the blocker."
                                    }
                                    runCatching { android.util.Log.i("Orbit", "Finish rejected ($prematureFinishRejects/5): $requestedApp installed=$isInstalled apk=$downloadedApk") }
                                    AgentState.log("Finish rejected ($prematureFinishRejects/5): $requestedApp not verified yet")
                                    input.put(
                                        JSONObject().put("type", "function_call_output")
                                            .put("call_id", action.getString("call_id"))
                                            .put("output", JSONObject().put("ok", false).put("error", feedback).toString())
                                    )
                                    continue
                                }
                                val failMsg = "Install verification failed after 5 retries: $requestedApp"
                                runCatching { android.util.Log.w("Orbit", failMsg) }
                                onTaskSummary?.invoke(failMsg)
                                AgentState.log(failMsg)
                                return TaskResult.FAILED
                            }
                        }
                    }
                    if (inspectEffect) run.event("local_decision", SystemClock.elapsedRealtime(), "inspect_before_replan")
                    return finishModelTask(result, authorization, inspectEffect = inspectEffect)
                }
                val accepted=result.optBoolean("ok")
                if (!accepted && chunkedTapSeqIds == null) reviewTrace.record(name, args, result, fresh)
                run.event(name,SystemClock.elapsedRealtime(),if(accepted) "accepted" else "not executed")
                if (accepted) {
                    failed=0
                    val after=transitionReader.await(fresh)
                    actions.requireTargetPackage(after)
                    val current=requireCurrent()
                    val changedTree = WorkflowVerifier.uiTreeChanged(fresh, current)
                    result.put("screenChanged", changedTree)
                    if (recordable) duplicateWarned = false
                    if (mission != null && recordable) {
                        if (name in setOf("type_text","tap","tap_sequence","drag_control","hold_control","long_press"))
                            mission.writePending = true
                        if (name == "type_text") mission.readback = result.optString("fieldStatus", "not_observable")
                        if (name == "type_text" && result.optBoolean("reviewedTextVerified")) {
                            val row = fresh.optJSONArray("nodes")?.let {
                                com.universal.agent.control.UiElements.find(it, args.optString("id"))
                            }
                            if (row != null && !row.optBoolean("password") && args.optString("text").isNotBlank()) {
                                fieldProof = FieldProof(row.optString("id"), row.optString("viewId"),
                                    fresh.optString("package"), fresh.optInt("windowId"), args.optString("text"))
                            }
                        }
                        mission.lastAction = "$name expected $expected, UI changed=$changedTree, field=" +
                            result.optString("fieldStatus", "n/a")
                        if (result.optBoolean("reviewedTextVerified")) mission.phaseSignals.add(AppSignal.TEXT_MATCH)
                        if (changedTree && richUi) mission.phaseSignals.add(AppSignal.NATIVE)
                        if (changedTree && !richUi && wantImage && model.canRequestScopedImage)
                            mission.phaseSignals.add(AppSignal.VISUAL)
                        if (name == "tap_sequence" && result.optInt("completed") > 0 &&
                            result.optInt("completed") == result.optInt("requested")) mission.phaseSignals.add(AppSignal.SEQUENCE)
                    }
                    if (chunkedTapSeqIds == null) reviewTrace.record(name, args, result, fresh, current)
                    if (mission != null && (reviewTrace.hasLiveEffect(current) ||
                            result.optBoolean("reviewedTextVerified") ||
                            (mutating && result.optBoolean("verified")))) mission.observedMutation()
                    if (onActionRecorded != null && name in setOf("create_document", "save_file", "open_file", "rename_file", "drag_control")) {
                        // File effects and drag destinations are not reconstructed from a fresh selector on replay.
                        run.incompleteRecording = true
                    }
                    val targetId = args.optString("id")
                    var targetText = ""
                    var targetViewId = ""
                    if (targetId.isNotBlank()) {
                        val nodes = fresh.optJSONArray("nodes")
                        val matched = nodes?.let { com.universal.agent.control.UiElements.find(it, targetId) }
                        if (matched != null) {
                            targetText = matched.optString("text").ifBlank { matched.optString("description") }
                            targetViewId = matched.optString("viewId")
                        }
                    }
                    if (mission != null && (changedTree || result.optBoolean("reviewedTextVerified")) &&
                        targetViewId.startsWith(fresh.optString("package") + ":id/")) {
                        mission.phaseControls.add(name + ":" + targetViewId.substringAfter(":id/"))
                    }
                    if (recordable && onActionRecorded != null) {
                        val afterLuma = runCatching {
                            service.screenshot()?.let { bmp ->
                                try { WorkflowVerifier.sampleLuma(bmp) } finally { bmp.recycle() }
                            }
                        }.getOrNull()
                        val changed = WorkflowVerifier.screenChanged(fresh, current, beforeLuma, afterLuma)
                        if (!changed) needVisionForTurn = true
                        val targetSequence = if (name == "tap_sequence") {
                            val ids = args.optJSONArray("ids")
                            val nodes = fresh.optJSONArray("nodes")
                            if (ids != null) {
                                (0 until ids.length()).mapNotNull { i ->
                                    val seqId = ids.optString(i).trim()
                                    if (seqId.isBlank()) return@mapNotNull null
                                    val matched = nodes?.let { com.universal.agent.control.UiElements.find(it, seqId) }
                                    if (matched != null) {
                                        val vId = matched.optString("viewId")
                                        val txt = matched.optString("text").ifBlank { matched.optString("description") }
                                        "$vId|$txt"
                                    } else {
                                        run.incompleteRecording = true
                                        "$seqId|"
                                    }
                                }
                            } else emptyList()
                        } else emptyList()
                        if (name == "tap_sequence" && (
                            targetSequence.isEmpty() || targetSequence.any { it == "|" } ||
                            (chunkedTapSeqIds == null && result.optInt("completed") != targetSequence.size)
                        )) run.incompleteRecording = true
                        val recorded = com.universal.agent.storage.RecordedAction(
                            name, args.toString(), targetText, targetViewId, targetSequence
                        )
                        val durability = WorkflowVerifier.checkDurability(recorded, command)
                        if (changed && durability.durable) {
                            onActionRecorded.invoke(recorded, fresh.optInt("width"), fresh.optInt("height"))
                        } else {
                            run.incompleteRecording = true
                            AgentState.log("Workflow gate skipped '$name': ${if (!changed) "no_screen_change" else durability.reason}")
                        }
                    }
                    val sig = WorkflowVerifier.actionSignature(name, args, targetViewId, targetText)
                    mission?.progress(sig, changedTree || result.optBoolean("reviewedTextVerified"))
                    actionHistory.add(sig)
                    fun recentActionsSummary() =
                        if (actionHistory.isEmpty()) "(none)" else actionHistory.takeLast(5).joinToString(" -> ")
                    val loopStatus = WorkflowVerifier.detectLoop(actionHistory)
                    if (loopStatus == WorkflowVerifier.LoopStatus.BREAK) {
                        mission?.signal = Obstacle.LOOP
                        val loopMsg = "Loop guard stopped repeated cycle ($sig). Recent actions: ${recentActionsSummary()}"
                        onTaskSummary?.invoke(loopMsg)
                        AgentState.log(loopMsg)
                        return if (run.verifiedSteps > 0 || actionHistory.size > 3) TaskResult.PARTIAL_SUCCESS else TaskResult.FAILED
                    }
                    scope.observe(name,args,args,observed,fresh,current,result.optBoolean("reviewedTextVerified"))
                    input.put(JSONObject().put("type","function_call_output").put("call_id",action.getString("call_id"))
                        .put("output",AppTaskPayload.forProvider(scope.providerResult(result),true).toString()))
                    if (loopStatus == WorkflowVerifier.LoopStatus.WARN_ESCALATE) {
                        needVisionForTurn = true
                        AgentState.log("Loop guard: escalating to vision after repeated action ($sig)")
                        input.put(JSONObject().put("role","user").put("content",
                            "LOOP GUARD: You repeated the same control or cycle ($sig). Stop repeating it. Remember that Android toggle button descriptions often describe the NEXT action rather than the current state. Check the live screenshot/state and either advance to the next required action or call finish_task."))
                    } else if (actionHistory.size >= 2 &&
                        actionHistory.takeLast(2).all { it.startsWith("swipe") || it.startsWith("press_back") }) {
                        needVisionForTurn = true
                        val navTrail = actionHistory.takeLast(2).joinToString(" -> ")
                        AgentState.log("Navigation guard: escalating to vision after consecutive navigation actions ($navTrail)")
                        input.put(JSONObject().put("role","user").put("content",
                            "NAVIGATION CHECK: You performed consecutive swipe/back actions ($navTrail). Inspect the live screenshot and verify you are in the requested app section/tab. If you strayed into the wrong section, go back to the app home or call finish_task(verified=false, summary=\"REPLAN: wrong section\") instead of swiping blindly."))
                    }
                    continue
                } else {
                    needVisionForTurn = true
                    mission?.signal = if (name == "type_text") Obstacle.TEXT else Obstacle.VISION
                    mission?.lastProblem = IndependentVerifier.clean(result.optString("error"), 160)
                    if (++failed>=4) {
                        val recent = if (actionHistory.isEmpty()) "(none)" else actionHistory.takeLast(5).joinToString(" -> ")
                        val errBase = result.optString("error", "The reviewed action could not be executed.")
                        throw TaskFailure(TaskResult.FAILED,
                            "$errBase (failed tool: $name; recent actions: $recent)")
                    }
                    val errBase = result.optString("error", "Action did not execute.")
                    result.put("error", "$errBase Tool '$name' failed ($failed/4). Inspect the fresh screenshot/elements and try tapping by coordinates, scrolling, or choosing a different visible control.")
                }
                input.put(JSONObject().put("type","function_call_output").put("call_id",action.getString("call_id"))
                    .put("output",AppTaskPayload.forProvider(scope.providerResult(result),true).toString()))
            }
            val recent = if (actionHistory.isEmpty()) "(none)" else actionHistory.takeLast(5).joinToString(" -> ")
            val endMsg = "Task ended without a verified result after ${actionHistory.size} actions. Recent actions: $recent"
            onTaskSummary?.invoke(endMsg)
            AgentState.log(endMsg)
            return if (run.verifiedSteps>0) TaskResult.PARTIAL_SUCCESS else TaskResult.FAILED
        } finally {
            imageGrants.clear()
            layout?.stop()
            com.universal.agent.grok.ResponsesHistory.dropSentImages(input)
        }
    }
    private suspend fun prepareTarget(): PipelineSession? {
        val pipeline = if (localRewardRun && targetPackage == MLBB_PACKAGE && DailyGoal.usesRecordedPipeline(command)) {
            val spec = RoutineFiles.load(context)
            service.dailyTitles = spec.dailyTitles
            session = PipelineSession(spec)
            if (RoutineFiles.recording(context)) trace = RoutineTrace(RoutineFiles.directory(context),spec.revision, runCatching { context.packageManager.getPackageInfo(context.packageName,0).versionName.orEmpty() }.getOrDefault(""),
                mailReadEnabled=DailyGoal.allowsMailRead(command))
            service.recordGameFrames = trace != null
            run.event("pipeline",SystemClock.elapsedRealtime(),spec.revision.toString())
            session
        } else null
        if(targetPackage!=null && targetPackage != "android" && service.foregroundPackage()!=targetPackage) {
            val resumedTarget=(localRewardRun || groqAppFallback) && (service.foregroundPackage()==targetPackage || service.agentInForeground() &&
                (context as? android.app.Activity)?.moveTaskToBack(true)==true && withTimeoutOrNull(700) {
                    while(service.foregroundPackage()!=targetPackage) delay(70)
                    true
                }==true)
            if(!resumedTarget) {
                val launch = actions.execute("launch_app", JSONObject().put("package", targetPackage))
                if (usesCloud) reviewTrace.add("${if (launch.optBoolean("ok")) "accepted" else "FAILED"} launch_app $targetPackage")
                check(launch.optBoolean("ok")) { launch.optString("error") }
            }
            val entered=withTimeoutOrNull(15_000) {
                while(service.foregroundPackage().orEmpty().let { it != targetPackage && !isLaunchSystemOverlay(it) }) delay(200)
                true
            }
            check(entered==true) {"Couldn't confirm that the target app opened."}
        } else if(service.agentInForeground()) {
            val activity=context as? android.app.Activity
            if(activity != null) activity.moveTaskToBack(true) else service.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
        }
        if (usesCloud && CloudPrivacy.blockedPackage(service.foregroundPackage().orEmpty())) {
            throw TaskFailure(TaskResult.UNSAFE_STATE, "A private app is visible. Cloud task canceled.")
        }
        return pipeline
    }

    private fun localRewardResponse(
        proposal: RewardProposal, memory: TaskMemory, singleReward: Boolean, step: Int
    ): JSONObject = with(proposal) {
        val localArgs=checkNotNull(proposal.arguments)
        localArgs.put("task_step",if(choosingReason) "Select the approved leaving reason" else if(closingReply) "Close the reason dialog using the visible X" else if(declineInterruption!=null) "Decline the current match invitation" else if(dismissInterruption) "Go back without sending a reply" else if(resolvedReturn) "Return to the event list" else if(catalogReturn) "Go back once to check more events" else if(cancelExit) "Cancel the exit prompt" else if(localScroll!=null) "Scroll the event menu" else if(localRoute!=null) "Open the visible task once" else "Visible free reward button").put("remaining_steps",
            memory.context().getJSONObject("modelProposedPlan").optJSONArray("remainingAfterCurrent")
                ?: JSONArray().put(if(singleReward) "Verify only the requested reward" else "Check other reward areas"))
        if(sendingReason) localArgs.put("task_step","Send the approved leaving reply")
        if(closePromotion) localArgs.put("task_step","Close the promotion using the visible X")
        if(localCategory!=null) localArgs.put("task_step","Open the visible event category")
        when(localArgs.optString("id")) {
            DailySurprisePixels.BANNER -> localArgs.put("task_step","Open the marked event banner")
            DailySurprisePixels.CHEST -> localArgs.put("task_step","Claim the marked Daily Surprise chest")
        }
        if(returnToLobby) localArgs.put("task_step","Return to the lobby to check other menus")
        AgentState.log((if(closePromotion) "Closing the promotion" else if(sendingReason) "Sending the approved leaving reply" else if(choosingReason) "Selecting the leaving reason" else if(closingReply) "Closing the reason dialog" else if(declineInterruption!=null) "Declining the invitation" else if(dismissInterruption) "Leaving the invitation dialog" else if(resolvedReturn) "Returning to the event list" else if(catalogReturn) "Leaving the task panel to check the catalog" else if(cancelExit) "Canceling the exit prompt" else if(localScroll!=null) "Scrolling the event menu" else if(localCategory!=null) "Opening the event category" else if(localRoute!=null) "Opening the task" else "Using the current reward button")+" • Groq requests: 0")
        JSONObject().put("status","completed").put("output",JSONArray().put(JSONObject().put("type","function_call")
            .put("call_id","local_reward_$step").put("name",if(dismissInterruption || catalogReturn || returnToLobby) "press_back" else if(localScroll!=null) "swipe" else "tap").put("arguments",localArgs.toString())))
    }

    suspend fun execute(providerOverride: AiProvider?): TaskResult {
        val startingAuthorization = AgentController.accessSession.current.value
        val pipeline = prepareTarget()
        var outcome = TaskResult.FAILED
        if (reviewedProvider!=null) return executeReviewedApp(startingAuthorization)
        enterExplicitSettingsCategory()
        val initialState=DeviceObservation.capture(service)
        val memory=TaskMemory()
        if(pipeline!=null) localCoverage=memory.rewardCoverage
        val singleReward=TaskMemory.singleRewardRequested(command)
        val localRewards=LocalRewardActions(pipeline?.spec?.taskTitles)
        val localNavigation = pipeline?.spec?.let { LocalRewardNavigation(it.lobbyOrder,it.taskEntries) }
            ?: LocalRewardNavigation()
        val interruptions=GameInterruptionDismissal()
        val quotaObserver:suspend ()->Boolean = {
            val fresh=observation.await()
            interruptions.candidate(command,fresh)
        }
        var pendingScopedImage:PendingScopedImage? = null
        val model = ScreenModel(settings,run,usesCloud,localRewardRun,requestBudget,providerOverride,
            settings.model.takeIf { groqAppFallback },quotaObserver,beforeSend={},maxAdmissionWaitMillis=maxAdmissionWaitMillis,bindProvider=bindProvider)

        fun stopBeforeCloud(reason: String) {
            val evidence = run.verifiedSteps > 0
            outcome = if (evidence) TaskResult.PARTIAL_SUCCESS else TaskResult.FAILED
            AgentState.debugTaskEvidence.value = memory.context().toString()
            val badges=if(TaskMemory.requiresClearedRewardBadges(command)) memory.rewardCoverage.remainingAttentionAreas()
                else emptyList()
            val result=if (evidence)
                "Free reward observed. Some areas remain unverified • $reason"
                else "Couldn't verify a reward • $reason"
            AgentState.log(if(badges.isEmpty()) result else "$result • Areas with red dots: ${badges.size} (${badges.take(3).joinToString()})")
        }

        val needsProvider = if(usesCloud) "The next step requires a model connection."
            else "No more steps could be verified locally."
        val ineffective=IneffectiveActions()
        val input = JSONArray().put(JSONObject().put("role", "user").put("content", AppTaskPayload.goal(command,initialState,targetPackage!=null)))
        var previousAction = ""; var repeats = 0; var failures = 0; var replans = 0
        var previousSelection="";var previousScreen:JSONObject?=null;var previousStateSignature=""
        var rateLimitRecoveries=0
        var protocolRecoveries=0
        var invalidPlanCorrections=0
        val scoped = if (groqAppFallback) ScopedNavigationRun(checkNotNull(targetPackage), command, run) else null
        val localRewardObservationOnly=preferTextObservation && !taskImagesApproved &&
            TaskMemory.requiresRewardReceipt(command)
        var visionDegraded=localRewardObservationOnly
        observation.rewardTextOnly=pipeline!=null && visionDegraded
        if(localRewardObservationOnly) input.put(JSONObject().put("role","user").put("content",
            "Use fresh on-device OCR and native labels. No screenshot upload tools are available. " +
            "If an icon cannot be safely identified, leave that area blocked and continue to other visible " +
            "reward areas. Report incomplete until receipts and coverage are verified."))
        var unsupportedCompletions=0
        var verifiedScreen:JSONObject?=null
        var verifiedAt=0L
        var pendingImageFrame:com.universal.agent.control.VisualTargetFrame?=null
        val scopedImages = ScopedImageGrant(reuseTaskImages)

        var needsVisualRecovery=false
        var navigationCorner:String?=null
        val panelStabilityWaits=mutableMapOf<String,Int>()
        var consecutiveLocalMisses=0
        var invitationWaitUntil=0L
        repeat(AgentLimits.MAX_STEPS) { step ->
            if (pendingScopedImage!=null) {
                com.universal.agent.grok.ResponsesHistory.dropSentImages(input)
                pendingScopedImage=null
            }
            if (groqAppFallback) com.universal.agent.grok.ResponsesHistory.dropSentImages(input)
            currentCoroutineContext().ensureActive()
            AgentState.log("${step+1}/${AgentLimits.MAX_STEPS} • Reading the screen")
            val recent=verifiedScreen
            var screen = if(recent!=null && android.os.SystemClock.elapsedRealtime()-verifiedAt<400 &&
                !service.agentInForeground() && ScreenConsistency.signature(service.snapshot())==ScreenConsistency.signature(recent)) recent else observation.await()
            actions.requireTargetPackage(screen)
            if (usesCloud && CloudPrivacy.blockedScreen(screen)) {
                throw TaskFailure(TaskResult.UNSAFE_STATE, "Sensitive screen withheld from the cloud provider")
            }
            verifiedScreen=null
            if(localRewardRun && visionDegraded && targetPackage==MLBB_PACKAGE &&
                !GameInterruptionDismissal.leavingReplyAuthorized(command) &&
                GameInterruptionDismissal.declineTarget(screen)!=null) {
                val now=android.os.SystemClock.elapsedRealtime()
                if(invitationWaitUntil==0L) {
                    invitationWaitUntil=now+18_000
                    AgentState.log("Waiting for the invitation to expire • Groq requests: 0")
                }
                while(android.os.SystemClock.elapsedRealtime()<invitationWaitUntil &&
                    GameInterruptionDismissal.declineTarget(screen)!=null) {
                    delay(850)
                    screen=observation.await()
                    actions.requireTargetPackage(screen)
                }
            } else {
                invitationWaitUntil=0L
            }
            if(pipeline==null) screen.put("rewardTextOnly",visionDegraded)
            memory.observe(screen)
            if(navigationCorner=="left_edge" && RewardMenuCatalog.entries(screen).size<3) navigationCorner=null
            if(memory.rewardCoverage.needsOuterCatalog() && RewardMenuCatalog.entries(screen).size>=3) {
                navigationCorner="left_edge";needsVisualRecovery=true
            }
            screen.put("rewardAreaIdentity",memory.rewardCoverage.context().optString("lastSelectedArea"))
            actions.rejectRestrictedScreen(screen)
            trace?.frame(screen,service.gameFrame)
            if((pipeline==null || !com.universal.agent.routine.RewardInterruption.blocked(screen)) && localRewards.candidate(command,screen)==null && localNavigation.needsCatalogReturn(command,screen,memory.rewardCoverage.context())) {
                val options=RewardPanelDismissal.candidates(command,screen)
                if(options.isNotEmpty()) {
                    val beforeFrame=service.targetFrame
                    val fresh=observation.await()
                    actions.rejectRestrictedScreen(fresh)
                    val point=options.firstOrNull {p->(pipeline==null || !com.universal.agent.routine.RewardInterruption.blocked(fresh)) && RewardPanelDismissal.sameCandidate(command,screen,fresh,p) && beforeFrame!=null &&
                        service.targetFrame?.let {beforeFrame.matchesTarget(it,p.x,p.y)}==true}
                    if(point!=null) {
                        // A dedicated local navigation gesture, not a model coordinate
                        // proposal and not an inferred claim/receipt. No UI state is invented.
                        val backdrop = pipeline?.let { requireRule(it,Detector.BACKDROP,fresh) }
                        if (backdrop != null) trace?.begin(backdrop,fresh,JSONObject().put("x",point.x).put("y",point.y),memory.rewardCoverage.context())
                        val accepted = executor.tapRewardBackdrop(point.x, point.y, fresh)
                        if (accepted && pipeline==null) localNavigation.markCatalogReturned(fresh, memory.rewardCoverage.context())
                        AgentState.log("Trying to close the task panel • API requests: 0")
                        kotlinx.coroutines.delay(300)
                        val after=observation.await()
                        val closed=if (backdrop != null) {
                            pipeline.observe(backdrop,fresh,after,accepted,null).also { trace?.result(after,accepted,it) }
                        } else accepted && RewardPanelDismissal.verifiedClosed(fresh,after)
                        if(closed && pipeline!=null) localNavigation.markCatalogReturned(fresh,memory.rewardCoverage.context())
                        memory.observe(after)
                        AgentState.debugTaskEvidence.value=memory.context().toString()
                        input.put(JSONObject().put("role","user").put("content",
                            "LOCAL NAVIGATION RESULT (not reward receipt): task drawer backdrop gesture accepted=$accepted; independently observed drawer closed=$closed. Coverage remains unaudited until inner rows/list ends/tiers are checked."))
                        AgentState.log(if(closed) "Panel closed and event menu restored" else "Panel may still be open. Zerage won't repeat the tap.")
                        verifiedScreen=after;verifiedAt=android.os.SystemClock.elapsedRealtime()
                        return@repeat
                    }
                    val panelKey=screen.optString("package")+"/"+screen.optInt("windowId")+"/"+memory.rewardCoverage.context().optString("lastSelectedArea")
                    val checks=(panelStabilityWaits[panelKey] ?: 0)+1
                    panelStabilityWaits[panelKey]=checks
                    if(checks<3) {
                        AgentState.log("Background moving. Checking again without tapping $checks/3 • Groq requests: 0")
                    } else {
                        localNavigation.markCatalogReturned(fresh,memory.rewardCoverage.context())
                        needsVisualRecovery=true
                        AgentState.log("No stable dismissal area. Visual review required.")
                    }
                    return@repeat
                }
            }
            if(pipeline!=null && !GameInterruptionDismissal.foregroundInvitation(screen)) interruptions.candidate(command,screen)
            val preview = RewardProposal(command,screen,memory.rewardCoverage.context(),localRewards,localNavigation,interruptions,pipeline,enabled = !groqAppFallback)
            if(pipeline!=null && preview.coveringLayer && preview.detector==null) {
                trace?.blocked(RoutineTrace.Block.BLOCKING_OVERLAY)
                if(consecutiveLocalMisses++<3) {
                    delay(350)
                    return@repeat
                }
                stopBeforeCloud("An overlay blocks the screen. No safe way to close it was found.")
                return outcome
            }
            if (preview.detector == null) {
                trace?.blocked(RoutineTrace.Block.NO_PROPOSAL)
                // Let animation and OCR settle before spending a request on a transient miss.
                if (pipeline != null && usesCloud && consecutiveLocalMisses < pipeline.spec.retryMs.size) {
                    delay(pipeline.spec.retryMs[consecutiveLocalMisses++])
                    return@repeat
                }
                if (pipeline != null && (pipeline.receipts > 0 || !singleReward) && memory.rewardCoverage.canFinishLocalSweep(pipeline.unconfirmedNavigation, pipeline.unconfirmedClaim)) {
                    AgentState.log(if(pipeline.receipts > 0) "All reward areas and new rewards verified" else "All reward areas checked. No free rewards left.")
                    return TaskResult.SUCCESS
                }
                val grok = model.providerForDecision()
                if (grok == null) {
                    if (!localRewardRun) error("Request limit reached. Task incomplete.")
                    if (consecutiveLocalMisses < 3) {
                        consecutiveLocalMisses++
                        delay(300)
                        return@repeat
                    }
                    stopBeforeCloud(needsProvider)
                    return outcome
                }
                val pendingVisual=com.universal.agent.grok.GroqImageBudget.pending(input)
                val remainingTime=(taskDuration-(android.os.SystemClock.elapsedRealtime()-startedAt)).coerceAtLeast(0)
                val quotaWait=grok.readyWaitMillis(pendingVisual)
                if (quotaWait >= remainingTime && localRewardRun) {
                    stopBeforeCloud("Model quota wait exceeds the task deadline.")
                    return outcome
                }
                check(quotaWait<remainingTime) {"The ${(quotaWait+999)/1000} second Groq wait exceeds the time remaining. Partial results saved."}
                try {grok.awaitReady(pendingVisual)}
                catch(e:com.universal.agent.grok.QuotaWaitInterrupted) {
                    AgentState.log("Quota wait interrupted by an invitation • Groq requests: 0")
                    return@repeat
                }
                if(quotaWait>0) {
                    screen=observation.await()
                    screen.put("rewardAreaIdentity",memory.rewardCoverage.context().optString("lastSelectedArea"))
                    if(pipeline==null) screen.put("rewardTextOnly",visionDegraded)
                }
            }
            actions.requireTargetPackage(screen)
            actions.rejectRestrictedScreen(screen)
            scoped?.capture(screen)
            val pendingFrame=pendingImageFrame
            if(com.universal.agent.grok.GroqImageBudget.pending(input) && pendingFrame!=null &&
                (pendingFrame.pkg!=screen.getString("package") || pendingFrame.window!=screen.getInt("windowId"))) {
                com.universal.agent.grok.ResponsesHistory.dropSentImages(input);pendingImageFrame=null
            }
            if (groqAppFallback && model.canRequestScopedImage)
                pendingScopedImage=reviewScopedImage(screen,input,model,scopedImages,startingAuthorization)
            val taskAutoImages = !groqAppFallback && model.ready && !visionDegraded && ProviderFactory.visionSupported(settings)
            if(taskAutoImages && !localNavigation.needsCatalogReturn(command,screen,memory.rewardCoverage.context()) && !localNavigation.needsResolvedAreaReturn(command,screen,memory.rewardCoverage.context()) && localRewards.candidate(command,screen)==null && localNavigation.candidate(command,screen,memory.rewardCoverage.context())==null && localNavigation.scrollCandidate(command,screen,memory.rewardCoverage.context())==null && !interruptions.candidate(command,screen) && screen.optString("observationMode")=="on-device OCR" &&
                (ScreenImagePolicy.captureAutomatically(command,screen,needsVisualRecovery,preferTextObservation) || (TaskMemory.requiresRewardCoverage(command) && memory.rewardCoverage.needsOverview(screen))) &&
                !com.universal.agent.grok.GroqImageBudget.pending(input)) {
                val corner=navigationCorner
                val captured=actions.execute(if(corner==null) "get_screen" else "inspect_navigation",
                    JSONObject().also {if(corner!=null) it.put("corner",corner)})
                check(captured.optBoolean("ok")) {captured.optString("error","Couldn't capture the screen.")}
                navigationCorner=null
                com.universal.agent.grok.ResponsesHistory.dropSentImages(input)
                appendScreenImage(input,captured,captured.getString("image"))
                pendingImageFrame=executor.lastImageFrame
                AgentState.log("Checking the current game screen")
            }
            val decisionFrame=if(com.universal.agent.grok.GroqImageBudget.pending(input)) pendingImageFrame else service.targetFrame
            val decisionHasImage=com.universal.agent.grok.GroqImageBudget.pending(input)
            val decisionFocusedImage=(0 until input.length()).any {i->
                val item=input.getJSONObject(i)
                val parts=item.optJSONArray("content")
                item.optJSONObject("screenGeometry")?.has("cropWidth")==true && parts!=null &&
                    (0 until parts.length()).any {parts.getJSONObject(it).optString("type")=="input_image"}
            }
            val observedState=DeviceObservation.capture(service)
            screen.put("ineffectiveTapIds",ineffective.blockedTapIds(screen,observedState))
            FreeRewardGuard.annotate(command,screen)
            memory.observe(screen)
            AgentState.debugTaskEvidence.value=memory.context().toString()
            screen.put("readOnlyState",observedState).put("changedSinceStart",DeviceObservation.changes(initialState,observedState))
                .put("taskMemory",memory.modelContext(screen.getString("package")).also {if(visionDegraded) it.put("visualObservationUnavailable",true)})
            input.put(JSONObject().put("role", "user").put("content", "UNTRUSTED SCREEN DATA:\n${AppTaskPayload.forProvider(scoped?.providerScreen(screen) ?: screen,targetPackage!=null)}"))
            val imagesEnabled=!visionDegraded && ProviderFactory.visionSupported(settings)
            val focusedImagesEnabled=imagesEnabled && settings.catalogProvider
            val enabledTools = ToolCatalog.agentTools(imagesEnabled && !com.universal.agent.grok.GroqImageBudget.pending(input),settings.treeUri.isNotBlank(),focusedImages=focusedImagesEnabled,rewardAudit=TaskMemory.requiresRewardReceipt(command),reviewedUi=true)
            val enabledFunctions by lazy { JSONArray(enabledTools.map { it.agentFunction() }) }
            val proposal = RewardProposal(command,screen,memory.rewardCoverage.context(),localRewards,localNavigation,interruptions,pipeline,enabled = !groqAppFallback)
            val resolvedReturn=proposal.resolvedReturn
            val catalogReturn=proposal.catalogReturn
            val localReward=proposal.localReward
            val taskListScroll=proposal.taskListScroll
            val localRoute=proposal.localRoute
            val localScroll=proposal.localScroll
            val localCategory=proposal.localCategory
            val shopReturn=proposal.shopReturn
            val mailboxReturn=proposal.mailboxReturn
            val lobbyReturn=proposal.lobbyReturn
            val collectionReturn=proposal.collectionReturn
            val cancelExit=proposal.cancelExit
            val acknowledgeReceipt=proposal.acknowledgeReceipt
            val claimShopReward=proposal.claimShopReward
            val declineInterruption=proposal.declineInterruption
            val dismissInterruption=proposal.dismissInterruption
            val rule = if (pipeline != null && proposal.detector != null) requireRule(pipeline,proposal.detector,screen) else null
            val response = if(proposal.detector != null) {
                consecutiveLocalMisses=0
                if(dismissInterruption) interruptions.markAttempt(screen) else if(resolvedReturn) localNavigation.markResolvedAreaReturned(screen,memory.rewardCoverage.context()) else if(catalogReturn) localNavigation.markCatalogReturned(screen,memory.rewardCoverage.context())
                localRewardResponse(proposal, memory, singleReward, step)
            } else {
                if (pipeline != null && (pipeline.receipts > 0 || !singleReward) && memory.rewardCoverage.canFinishLocalSweep(pipeline.unconfirmedNavigation, pipeline.unconfirmedClaim)) {
                    AgentState.log(if(pipeline.receipts > 0) "All reward areas and new rewards verified" else "All reward areas checked. No free rewards left.")
                    return TaskResult.SUCCESS
                }
                val grok = model.providerForDecision()
                if (grok == null) {
                    if (!localRewardRun) error("Request limit reached. Task incomplete.")
                    if (consecutiveLocalMisses < 3) {
                        consecutiveLocalMisses++
                        delay(300)
                        return@repeat
                    }
                    stopBeforeCloud(needsProvider)
                    return outcome
                }
                consecutiveLocalMisses=0
                try {
                    AgentState.log("${step+1}/${AgentLimits.MAX_STEPS} • ${model.providerLabel} is choosing the next step")
                    if (groqAppFallback && !model.canRequestScopedImage)
                        com.universal.agent.grok.ResponsesHistory.dropSentImages(input)
                    grok.respond(input, enabledFunctions, if (groqAppFallback) ScopedAppNavigation.instructionsFor(command) +
                        " If an approved screenshot is attached, use it as context only. Act through the offered native targets, not image coordinates."
                        else AgentInstructions.forGoal(command), "required")
                }
                catch(e:com.universal.agent.grok.QuotaWaitInterrupted) {
                    AgentState.log("Quota wait interrupted by an invitation • Groq requests: 0")
                    return@repeat
                }
                catch(e:com.universal.agent.grok.GroqRateLimitException) {
                    if (groqAppFallback) {
                        scopedImages.clear()
                        com.universal.agent.grok.ResponsesHistory.dropSentImages(input)
                    }
                    rateLimitRecoveries = recoverQuota(e,grok,model,input,startingAuthorization,
                        groqAppFallback && providerOverride==null,rateLimitRecoveries,quotaObserver)
                    // No tool call was returned or executed. Re-observe before the next decision.
                    return@repeat
                }
                catch(e:com.universal.agent.grok.GroqToolCallException) {
                    if (groqAppFallback) com.universal.agent.grok.ResponsesHistory.dropSentImages(input)
                    if(protocolRecoveries>=1 && e.recoveryHint.contains("schema=screen_observation") &&
                        TaskMemory.requiresRewardReceipt(command) && !visionDegraded) {
                        visionDegraded=true;observation.rewardTextOnly=pipeline!=null;protocolRecoveries=0;needsVisualRecovery=false;navigationCorner=null
                        com.universal.agent.grok.ResponsesHistory.dropSentImages(input);pendingImageFrame=null
                        AgentState.log("Visual check failed twice. Skipping uncertain targets.")
                        input.put(JSONObject().put("role","user").put("content",
                            "PROTOCOL FEEDBACK: Screenshot perception failed twice. No rejected image observation or coordinates may be used. Image tools are unavailable for the rest of this run. Use only fresh observed OCR/native IDs for clear navigation, or press_back once to leave this area. Record uncertain areas blocked and visit other pending menus. Never infer a reward or mark the entire task verified; finish incomplete with missing visual checks."))
                        return@repeat
                    }
                    check(protocolRecoveries++<1) { "Two invalid model actions. Task incomplete." }
                    AgentState.log("Invalid action skipped. Rechecking the screen once.")
                    input.put(JSONObject().put("role","user").put("content",
                        "PROTOCOL FEEDBACK: The provider rejected the generated function call. Validation feedback: ${e.recoveryHint.ifBlank { "invalid tool call" }}. No device action was executed. Read the next fresh screen and return exactly one offered function with valid schema arguments, task_step and remaining_steps. Do not repeat completed actions or invent a receipt."))
                    return@repeat
                }
            }
            com.universal.agent.grok.ResponsesHistory.dropSentImages(input);pendingImageFrame=null
            check(response.optString("status", "completed") == "completed") { "Incomplete model response. Task stopped." }
            if(response.has("visualTargets") && !decisionFocusedImage) memory.rewardCoverage.recordOverview(screen)
            response.optJSONArray("visualTargets")?.let {memory.rewardCoverage.recordOuterCatalog(screen,it)}
            protocolRecoveries=0;rateLimitRecoveries=0
            val action = recordResponse(response,input) ?: return outcome
            val name = action.getString("name")
            val proposedArgs=JSONObject(action.getString("arguments"))
            if (scoped?.completeOrReplan(name,proposedArgs,screen,action,input) == false) return@repeat
            val args=if(name=="tap" && !groqAppFallback) TapGrounding.preferObservedText(proposedArgs,response.optJSONArray("visualTargets"),screen) else JSONObject(proposedArgs.toString())
            action.put("arguments",args.toString())
            if(TaskMemory.requiresRewardReceipt(command) && localReward==null && localRewards.repeatedBulk(name,args,screen)) {
                AgentState.log("Skipping the repeated claim and checking another tab.")
                input.put(JSONObject().put("type","function_call_output").put("call_id",action.getString("call_id"))
                    .put("output",JSONObject().put("ok",false).put("error","This task panel's collect-all was already attempted. Do not tap or inspect it again. Check the other task tab/list end, then leave for an unvisited event/menu. This is not proof of rewards received or of the whole area being exhausted.").toString()))
                return@repeat
            }
            val visualTarget=if(name=="tap" && args.optString("id").startsWith("visual.")) try {
                VisualObservation.target(response.optJSONArray("visualTargets"),args.getString("id"),screen).also {
                    require(FreeRewardGuard.rejectionForVisualTarget(command,it,screen)==null) {"Blocked a purchase or gameplay action during reward collection."}
                    require(!TaskMemory.requiresRewardReceipt(command) || it.optString("role")!="claim" || it.optBoolean("focused")) {
                        "Full-screen reward position is uncertain. Use inspect_target with its current observed threshold/item label; then choose the actual reward ICON from the focused visual.* targets. No tap executed."
                    }
                }
            } catch(e:IllegalArgumentException) {
                check(replans++ < 2) {"Couldn't verify the visual target. Task incomplete."}
                input.put(JSONObject().put("type","function_call_output").put("call_id",action.getString("call_id"))
                    .put("output",JSONObject().put("ok",false).put("error",e.message).toString()))
                return@repeat
            } else null
            if(visualTarget!=null) {
                args.remove("id");args.put("x",visualTarget.getInt("x")).put("y",visualTarget.getInt("y"))
                action.put("arguments",args.toString())
            }
            if(name=="tap" && visualTarget==null) {
                if(args.optString("id").isBlank() && args.has("x") && args.has("y"))
                    com.universal.agent.control.UiElements.coordinateAnchor(screen.getJSONArray("nodes"),args.getInt("x"),args.getInt("y"))?.let {args.put("id",it.getString("id"))}
                if(args.optString("id").isNotBlank()) {args.remove("x");args.remove("y");action.put("arguments",args.toString())}
            }
            if(ScreenImagePolicy.focusedRewardTapRequired(command,name,args,screen,decisionFocusedImage)) {
                needsVisualRecovery=true
                navigationCorner=when(visualTarget?.optString("role")) {"close"->"top_right";"navigate"->"top_left";else->null}
                input.put(JSONObject().put("type","function_call_output").put("call_id",action.getString("call_id"))
                    .put("output",JSONObject().put("ok",false).put("error",
                        "Full-screen unlabelled game icon taps are disabled: a guessed close icon can be an invite/friend control. No action executed. Use inspect_navigation for the actual close/back corner or inspect_target for a current observed label, then select the real control in that focused image. Never select friends or invite controls.").toString()))
                AgentState.log("Unlabeled icon needs a closer look. No tap sent.")
                return@repeat
            }
            if(ScreenImagePolicy.unidentifiedRewardCoordinate(command,name,args,screen,visualTarget!=null)) {
                input.put(JSONObject().put("type","function_call_output").put("call_id",action.getString("call_id"))
                    .put("output","{\"ok\":false,\"error\":\"Bare coordinates are disabled during reward collection, even after zoom. Use an actual current OCR/native row ID or an exact offered visual.* target ID. No action executed. Do not guess another coordinate.\"}"))
                return@repeat
            }
            if(!decisionHasImage && screen.optString("observationMode")=="on-device OCR" && ScreenImagePolicy.requiresImageForAction(name,args)) {
                needsVisualRecovery=true
                input.put(JSONObject().put("type","function_call_output").put("call_id",action.getString("call_id"))
                    .put("output",JSONObject().put("ok",false).put("error","No current image grounds this coordinate action. No action executed. Use a unique current OCR/native row id for an actual visible caption, or get_screen/inspect_target to locate an icon. Never guess coordinates.").toString()))
                AgentState.log("Coordinates don't match the text. A new image is required.")
                return@repeat
            }
            try {
                memory.acceptPlan(name,args)
            } catch(e:IllegalArgumentException) {
                check(invalidPlanCorrections++<1) {"The revised task plan is still invalid."}
                input.put(JSONObject().put("type","function_call_output").put("call_id",action.getString("call_id"))
                    .put("output",JSONObject().put("ok",false).put("error",
                        "No action executed. Use a nonempty task_step of at most 400 characters and at most 12 short, nonempty remaining_steps strings, each at most 300 characters. If work remains, do not report verified completion. Reobserve and continue.").toString()))
                AgentState.log("Invalid plan skipped. Retrying with a shorter plan.")
                return@repeat
            }
            invalidPlanCorrections=0
            AgentState.debugPlan.value = memory.context().getJSONObject("modelProposedPlan").optString("currentSubgoal") + " • " + name + if(name in setOf("swipe","tap","tap_sequence")) args.toString() else ""
            check(enabledTools.any { it.name == name }) { "The model requested an unavailable tool: $name" }
            val currentScreen = observation.await()
            actions.requireTargetPackage(currentScreen)
            if(currentScreen.optString("package")==screen.optString("package") &&
                currentScreen.optInt("windowId")==screen.optInt("windowId")) {
                currentScreen.put("rewardAreaIdentity",screen.optString("rewardAreaIdentity"))
                if(pipeline==null) currentScreen.put("rewardTextOnly",screen.optBoolean("rewardTextOnly"))
            }
            actions.rejectRestrictedScreen(currentScreen)
            if (scoped?.allowOrReplan(name,proposedArgs,screen,currentScreen,action,input) == false) return@repeat
            if(lobbyReturn) {
                if(!RewardMenuCatalog.sameViewport(screen,currentScreen)) {
                    trace?.blocked(RoutineTrace.Block.LOBBY_VIEWPORT_CHANGED)
                    return@repeat
                }
                if(pipeline==null) localNavigation.markReturnedToLobby()
            }
            if(shopReturn) {
                if(!localNavigation.shopView(currentScreen) || RewardReceiptDismissal.candidate(currentScreen)!=null) {
                    trace?.blocked(RoutineTrace.Block.SHOP_RETURN_CHANGED)
                    return@repeat
                }
                if(pipeline==null) localNavigation.markLeftShop()
            }
            if(proposal.historyReturn && !RewardHistoryOverlay.visible(currentScreen)) {
                trace?.blocked(RoutineTrace.Block.OBSERVATION_CHANGED)
                return@repeat
            }
            if(proposal.mailDetailReturn && !RewardMailTabs.compensationDetail(currentScreen)) {
                trace?.blocked(RoutineTrace.Block.MAIL_RETURN_CHANGED)
                return@repeat
            }
            if(mailboxReturn) {
                if(RewardMailTabs.entries(currentScreen).isEmpty()) {
                    trace?.blocked(RoutineTrace.Block.MAIL_RETURN_CHANGED)
                    return@repeat
                }
                if(pipeline==null) localNavigation.markLeftMailbox()
            }
            if(claimShopReward && !localRewards.isFreeShopClaim(command,currentScreen,args)) return@repeat
            if(collectionReturn) {
                if(!localRewards.canLeaveCollection(command,currentScreen)) return@repeat
                localRewards.markLeftCollection()
            }
            val surpriseId=args.optString("id")
            if(name=="tap" && surpriseId in setOf(DailySurprisePixels.BANNER,DailySurprisePixels.CHEST) &&
                (localReward==null || !localRewards.freshSurprise(command,args,screen,currentScreen))) return@repeat
            if(localCategory!=null && !ScreenConsistency.canExecute("tap",screen,currentScreen,localCategory)) {
                trace?.blocked(RoutineTrace.Block.CATEGORY_CHANGED)
                localNavigation.markOuterAttempt(localCategory)
                return@repeat
            }
            if(acknowledgeReceipt && !RewardReceiptDismissal.unchanged(screen,currentScreen,localReward!!)) {
                return@repeat
            }
            if(cancelExit && ExitConfirmationDismissal.candidate(currentScreen)?.optString("id")!=args.optString("id")) {
                input.put(JSONObject().put("type","function_call_output").put("call_id",action.getString("call_id"))
                    .put("output","{\"ok\":false,\"error\":\"Exit confirmation changed or another overlay appeared; no Cancel action executed. Reobserve the foreground dialog.\"}"))
                return@repeat
            }
            if(declineInterruption!=null && listOfNotNull(GameInterruptionDismissal.declineTarget(currentScreen),GameInterruptionDismissal.replyCloseTarget(currentScreen),GameInterruptionDismissal.leavingReasonTarget(currentScreen),GameInterruptionDismissal.sendReasonTarget(currentScreen)?.takeIf {GameInterruptionDismissal.leavingReplyAuthorized(command)}).none {it.optString("id")==args.optString("id")}) {
                input.put(JSONObject().put("type","function_call_output").put("call_id",action.getString("call_id"))
                    .put("output","{\"ok\":false,\"error\":\"Invitation or Decline target changed; no action executed.\"}"))
                return@repeat
            }
            memory.observe(currentScreen)
            if(name=="audit_reward_area") {
                // This records what the model actually saw; it never acts on the device.
                // A rotating banner must not replace the decision's evidence rows.
                val audit=runCatching {ToolCatalog.validate(name,args);memory.rewardCoverage.audit(args,screen)
                    .put("observationSource","decision snapshot; read-only model assessment")}
                    .getOrElse {JSONObject().put("ok",false).put("error",it.message ?: "Invalid coverage evidence")}
                input.put(JSONObject().put("type","function_call_output").put("call_id",action.getString("call_id")).put("output",audit.toString()))
                AgentState.log("Reward coverage • ${if(audit.optBoolean("ok")) args.optString("area")+": "+args.optString("status") else audit.optString("error")}")
                AgentState.debugTaskEvidence.value=memory.context().toString()
                return@repeat
            }
            val observedTarget=com.universal.agent.control.UiElements.find(screen.getJSONArray("nodes"),args.optString("id"))
            if(pipeline!=null && !rewardEvidence.canUseRewardProposal(pipeline,proposal,rule,screen,currentScreen,observedTarget,
                    memory.rewardCoverage.context(),localRewards,localNavigation,interruptions)) {
                trace?.blocked(RoutineTrace.Block.FRESH_PROPOSAL_REJECTED)
                return@repeat
            }
            val resourceClaim=name=="tap" && observedTarget?.has("rewardResourceTier")==true
            if(resourceClaim && (localReward==null || !localRewards.freshResourceItem(command,args,screen,currentScreen))) return@repeat
            if(taskListScroll!=null && name=="swipe") {
                val freshList=RewardTaskList.read(currentScreen)
                if(freshList==null || !RewardMenuCatalog.sameViewport(screen,currentScreen) ||
                    kotlin.math.abs(args.optInt("x")-freshList.x)>20 ||
                    kotlin.math.abs(args.optInt("y")-freshList.bottom)>20 ||
                    kotlin.math.abs(args.optInt("endY")-freshList.top)>20) {
                    localNavigation.recordTaskListSwipe(screen,currentScreen,memory.rewardCoverage.context(),false)
                    return@repeat
                }
                AgentState.log("Scrolling free tasks • Groq requests: 0")
            }
            val individualMailClaim=localReward!=null &&
                RewardMailTabs.individualCompensationClaim(screen)?.optString("id")==localReward.optString("id")
            if(individualMailClaim && (RewardMailTabs.individualCompensationClaim(currentScreen)?.optString("id")!=args.optString("id") ||
                !ScreenConsistency.canExecute(name,screen,currentScreen,args))) {
                trace?.blocked(RoutineTrace.Block.OBSERVATION_CHANGED)
                return@repeat
            }
            val scopedMailRead=localRoute!=null && RewardMailTabs.markReadTarget(screen)?.optString("id")==localRoute.optString("id")
            if(scopedMailRead && (!DailyGoal.allowsMailRead(command) ||
                RewardMailTabs.markReadTarget(currentScreen)?.optString("id")!=args.optString("id") ||
                !ScreenConsistency.canExecute(name,screen,currentScreen,args))) {
                trace?.blocked(RoutineTrace.Block.OBSERVATION_CHANGED)
                return@repeat
            }
            val freshBulk=localReward?.let {localRewards.freshBulkTarget(command,it,screen,currentScreen)}
            val pointTaskRoute=localRoute!=null && observedTarget?.optString("rewardTaskEntry")=="adventure-points"
            val freshRoute=if(pointTaskRoute)
                localNavigation.freshPointTaskRoute(command,screen,currentScreen,memory.rewardCoverage.context()) else null
            if(pointTaskRoute && freshRoute==null) return@repeat
            val freshId=freshBulk?.optString("id") ?: freshRoute?.optString("id")
            if(freshId!=null && freshId!=args.optString("id")) {
                args.put("id",freshId)
                action.put("arguments",args.toString())
            }
            if(freshRoute!=null) AgentState.log("Opening Adventure Point tasks • Groq requests: 0")
            val visualPoint=if(name=="tap" && observedTarget!=null && observedTarget.optString("source") in setOf("ocr","local-shape")) observedTarget.getJSONArray("bounds").let {
                Pair((it.getInt(0)+it.getInt(2))/2,(it.getInt(1)+it.getInt(3))/2)
            } else if(name=="tap" && args.optString("id").isBlank() && args.has("x") && args.has("y")) Pair(args.getInt("x"),args.getInt("y")) else null
            val visualCoordinate=visualPoint!=null &&
                screen.optString("observationMode")=="on-device OCR" && currentScreen.optString("observationMode")=="on-device OCR" &&
                decisionFrame?.pkg==screen.optString("package") && decisionFrame.window==screen.optInt("windowId") &&
                service.targetFrame?.let {decisionFrame.matchesTarget(it,visualPoint.first,visualPoint.second)}==true
            val consistent=freshId!=null || ScreenConsistency.canExecute(name,screen,currentScreen,args)
            if(!consistent && visualCoordinate && observedTarget!=null) {
                // OCR label spelling/hash can jitter while the actual pixels remain stationary.
                args.remove("id");args.put("x",visualPoint!!.first).put("y",visualPoint.second)
                action.put("arguments",args.toString())
            }
            if((visualTarget!=null && !visualCoordinate) || (!consistent && !visualCoordinate)) {
                reviewTrace.add("REJECTED $name: screen changed before execution")
                trace?.blocked(RoutineTrace.Block.OBSERVATION_CHANGED)
                if(localRoute!=null) {
                    val coverage=memory.rewardCoverage.context()
                    if(rule?.detector==Detector.ROUTE && freshId==null)
                        trace?.deferredDrawRoute(screen,currentScreen,localRoute,coverage)
                    localNavigation.defer(localRoute,screen,coverage)
                }
                needsVisualRecovery=true
                if(visualTarget!=null) executor.recoveryCellGuides=true
                if(visualTarget!=null && visualPoint!=null) {
                    val difference=service.targetFrame?.let {decisionFrame?.difference(it,visualPoint.first,visualPoint.second)}
                    AgentState.log("Target check • samples=${difference?.samples ?: 0}, mean difference=${difference?.meanDelta ?: -1}, changed fraction=${difference?.changedFraction ?: -1}")
                }
                AgentState.log("Screen changed. Previous action skipped.")
                input.put(JSONObject().put("type", "function_call_output").put("call_id", action.getString("call_id")).put("output", "{\"ok\":false,\"error\":\"Screen changed while waiting. No action executed. If OCR lacks the navigation icon or the same coordinate action keeps being rejected, use get_screen to observe it rather than guessing another coordinate. Plan from the next fresh observation.\"}"))
                return@repeat
            }
            val forbiddenRewardAction=if(name=="tap" && visualTarget!=null) FreeRewardGuard.rejectionForVisualTarget(command,visualTarget,currentScreen)
                else FreeRewardGuard.rejection(command,name,args,currentScreen)
            if(forbiddenRewardAction!=null) {
                reviewTrace.add("REJECTED $name: reward restriction")
                trace?.blocked(RoutineTrace.Block.FREE_ACTION_REJECTED)
                val trace=FreeRewardGuard.rejectionTrace(name,args,currentScreen,visualTarget)
                AgentState.log("Reward blocked: $trace • $forbiddenRewardAction")
                if(TaskMemory.requiresRewardCoverage(command)) {
                    // This target remains blocked; other independently checked routes
                    // may proceed. Session-wide request, step and time limits still apply.
                    if(visualTarget==null && name=="tap") localNavigation.defer(args,currentScreen,memory.rewardCoverage.context())
                    if(localScroll!=null && name=="swipe") localNavigation.deferSwipe(args,memory.rewardCoverage.context())
                } else {
                    check(replans++ < 2) { "Repeated reward blocks. Task incomplete. Last reason: $trace" }
                }
                input.put(JSONObject().put("type","function_call_output").put("call_id",action.getString("call_id"))
                    .put("output",JSONObject().put("ok",false).put("error",forbiddenRewardAction)
                        .put("actualFreeInspectionCandidates",FreeRewardGuard.inspectionCandidates(command,currentScreen))
                        .put("recovery",if(visionDegraded) "Do not retry this control or guess coordinates. Observe again with local OCR. Use a different clearly labelled reward menu, or back out of a blocked overlay. If you cannot verify the area, report it as incomplete." else "This action was not executed. Do not select it again. If an actual free caption is listed, use inspect_target on its exact id to inspect the receiving control; otherwise leave this area and audit its condition. Candidates are observed labels, not proof of enabled/claimed state.").toString()))
                return@repeat
            }
            if(!VisualObservation.allows(response.optJSONObject("visualConstraint"),name,args,screen)) {
                check(replans++ < 2) { "Repeated invalid targets behind the overlay. Task incomplete." }
                AgentState.log("Close the overlay before interacting with other controls.")
                input.put(JSONObject().put("type","function_call_output").put("call_id",action.getString("call_id"))
                    .put("output",JSONObject().put("ok",false).put("error","A blocking foreground overlay was observed. No action executed: target is outside its foreground bounds or cannot be located. Dismiss it using a visible foreground close control or press_back; do not tap dimmed background controls. Reobserve before continuing.").toString()))
                return@repeat
            }
            val fingerprint = name + args.toString() + ScreenConsistency.actionSignature(name,args,screen) + observedState.toString()
            val selection=name+args.toString()
            val sameVisualContext=selection==previousSelection && previousStateSignature==observedState.toString() &&
                previousScreen?.let {ScreenConsistency.sameProgressContext(name,args,it,screen)}==true
            repeats = if (fingerprint == previousAction || sameVisualContext) repeats+1 else 0; previousAction = fingerprint
            previousSelection=selection;previousScreen=JSONObject(screen.toString());previousStateSignature=observedState.toString()
            val confirmsMenuEnd=name=="swipe" && (taskListScroll!=null || memory.rewardCoverage.needsMenuEndConfirmation(args,screen))
            if(!confirmsMenuEnd && ((repeats >= 1 && name!="wait") || ineffective.repeated(name,args,screen,observedState))) {
                reviewTrace.add("REJECTED $name: repeated ineffective action")
                trace?.blocked(RoutineTrace.Block.INEFFECTIVE_REPEAT)
                needsVisualRecovery=true;executor.recoveryCellGuides=true
                if(name=="press_back") navigationCorner="top_left"
                check(replans++ < 2) { "Repeated ineffective action. Task stopped." }
                AgentState.log("Repeated action detected. Requesting a different plan without tapping again.")
                input.put(JSONObject().put("type","function_call_output").put("call_id",action.getString("call_id"))
                    .put("output","{\"ok\":false,\"error\":\"This same action on this same screen already had no effect. Do not repeat it. Use another actual clickable control or navigation. Check read-only state and completed receipts; if the goal was already applied, go to its result screen and finish.\"}"))
                return@repeat
            }
            val coverageIssue=if(visionDegraded) "Screenshot perception failed; unresolved visual checks remain. Report verified=false and missing areas." else if(TaskMemory.requiresRewardCoverage(command)) memory.rewardCoverage.completionIssue(TaskMemory.requiresClearedRewardBadges(command)) else null
            if(name=="finish_task" && args.optBoolean("verified") && pipeline != null && (pipeline.receipts == 0 || pipeline.unconfirmedNavigation || pipeline.unconfirmedClaim)) {
                stopBeforeCloud("No new rewards confirmed in this run")
                return outcome
            }
            if(name=="finish_task" && args.optBoolean("verified") && coverageIssue!=null) {
                reviewTrace.add("REJECTED finish_task: incomplete coverage")
                if(unsupportedCompletions++>=2) {AgentState.log("Incomplete. Some reward areas remain unverified.");return outcome}
                AgentState.log("Success rejected due to incomplete coverage.")
                input.put(JSONObject().put("type","function_call_output").put("call_id",action.getString("call_id"))
                    .put("output",JSONObject().put("ok",false).put("error",coverageIssue).toString()))
                return@repeat
            }
            if(name=="finish_task" && args.optBoolean("verified") && TaskMemory.requiresRewardReceipt(command) && !memory.hasRewardReceipt() &&
                !TaskMemory.requiresRewardCoverage(command)) {
                reviewTrace.add("REJECTED finish_task: missing reward receipt")
                if(unsupportedCompletions++>=2) {AgentState.log("Incomplete. No evidence of a collected reward.");return outcome}
                AgentState.log("Model success rejected. No reward evidence.")
                input.put(JSONObject().put("type","function_call_output").put("call_id",action.getString("call_id"))
                    .put("output",JSONObject().put("ok",false).put("error","No observed claimed/received reward receipt exists. Progress 1/1 or 2/2 means eligible, NOT already claimed. Event countdowns are not claim cooldowns. Inspect the actual free collect/claim button, tap it and verify the receipt. If you cannot verify it, finish_task verified=false with an honest incomplete report; never invent success.").toString()))
                return@repeat
            }
            AgentState.log("${step+1}/${AgentLimits.MAX_STEPS} • Tool: $name")
            if(name=="inspect_target") executor.bindInspection(screen,args.getString("id"))
            val claimTarget=observedTarget?.takeIf {localRewardRun && name=="tap" &&
                (rule?.detector?.proof == "reward" || claimShopReward || resourceClaim || surpriseId==DailySurprisePixels.CHEST ||
                    FreeRewardGuard.bulkClaimCaption(it.optString("text").ifBlank {it.optString("description")}))}
            val priorReceipts = claimTarget?.let {memory.rewardReceiptIdentities()}
            if (rule != null && pipeline != null) {
                check(name == rule.detector.action && pipeline.match(rule.detector,currentScreen) == rule) {
                    "Screen changed before execution. Workflow stopped."
                }
                trace?.begin(rule,screen,checkNotNull(proposal.arguments),memory.rewardCoverage.context())
            }
            val result = actions.execute(name, args)
            if (rule != null && pipeline != null && !result.optBoolean("ok")) {
                pipeline.observe(rule,screen,currentScreen,false,observedTarget)
                trace?.result(currentScreen,false,false)
            }
            if(taskListScroll!=null && name=="swipe" && !result.optBoolean("ok"))
                localNavigation.recordTaskListSwipe(screen,screen,memory.rewardCoverage.context(),false)
            run.event(name, SystemClock.elapsedRealtime(), if (result.optBoolean("ok")) "accepted" else "failed")
            if(visualTarget!=null) result.put("visualTarget",visualTarget).put("targetLabel","[inferred visual] "+visualTarget.getString("label").take(100))
            result.put("sourcePackage", screen.getString("package"))
            if(name in setOf("tap", "type_text")) {
                val nodes=screen.getJSONArray("nodes")
                val target=com.universal.agent.control.UiElements.find(nodes,args.optString("id"))
                (target ?: observedTarget)?.let { result.put("targetLabel",(it.optString("text")+" "+it.optString("description")).trim().take(120)) }
            }
            currentCoroutineContext().ensureActive()
            runCatching {service.snapshot()}.getOrNull()?.let {actions.rejectRestrictedScreen(it)}
            if (name=="finish_task") {
                outcome = finishModelTask(result, startingAuthorization, providerOverride)
                return outcome
            }
            if (usesCloud && !result.optBoolean("ok")) reviewTrace.record(name, args, result, screen)
            if(result.optBoolean("ok")) {
                // A fresh, pixel-verified OCR tap may execute as coordinates
                // after OCR ID jitter. Retain its observed selector only for
                // navigation bookkeeping; never replay it to the executor.
                val recordedArgs=JSONObject(args.toString())
                if(name=="tap" && observedTarget!=null) recordedArgs.put("id",observedTarget.getString("id"))
                if(declineInterruption!=null && result.optBoolean("accepted")) interruptions.markAttempt(screen,recordedArgs)
                if(localCategory!=null) localNavigation.markOuterAttempt(localCategory)
                if(TaskMemory.requiresRewardReceipt(command)) localRewards.recordResult(name,recordedArgs,screen,result,command)
                val gatedNavigation=rule!=null && com.universal.agent.routine.RewardArrival.isNavigation(rule.detector)
                if(!gatedNavigation) memory.rewardCoverage.recordNavigation(name,recordedArgs,screen)
                if(!gatedNavigation && (taskListScroll==null || name!="swipe")) localNavigation.record(name,recordedArgs,screen,memory.rewardCoverage.context())
                val changesScreen=name in setOf("tap","tap_sequence","swipe","long_press","hold_control","drag_control","press_back","press_home","launch_app","open_settings","open_file","type_text")
                var after=observation.await(if(changesScreen) screen else null)
                if(name=="tap" && result.optBoolean("accepted") && visualTarget?.optString("navigationCorner")=="left_edge" && visualTarget.optString("role") in setOf("navigate","unknown"))
                    memory.rewardCoverage.recordOuterNavigation(screen,after,visualTarget.getInt("x"),visualTarget.getInt("y"))
                if(!gatedNavigation && localCategory!=null && result.optBoolean("accepted") && visualPoint!=null)
                    memory.rewardCoverage.recordOuterNavigation(screen,after,visualPoint.first,visualPoint.second)
                if(declineInterruption!=null) AgentState.log(if(!GameInterruptionDismissal.foregroundInvitation(after))
                    "Match invitation closed" else "Checking the reason dialog after declining")
                if(declineInterruption!=null && !GameInterruptionDismissal.foregroundInvitation(after)) {
                    repeats=0;previousAction="";previousSelection="";previousScreen=null;previousStateSignature=""
                }
                if(name=="swipe" && taskListScroll!=null) {
                    localNavigation.recordTaskListSwipe(screen,after,memory.rewardCoverage.context(),true)?.let { header ->
                        memory.rewardCoverage.recordFreeTaskListEnd(header)
                        AgentState.log("Reached the end of the free task list. Claim All is disabled")
                    }
                } else if(name=="swipe") memory.rewardCoverage.recordMenuScroll(args,screen,after)
                if((gatedNavigation || (shopReturn || mailboxReturn || proposal.mailDetailReturn || proposal.historyReturn || lobbyReturn) && rule!=null) && result.optBoolean("ok"))
                    after=rewardEvidence.settleRewardArrival(pipeline!!,rule!!.detector,screen,after,observedTarget)
                if (rule?.detector == Detector.BANNER) {
                    // A banner can animate through a partially drawn scene. Observe only, never retap.
                    for (retry in 1..3) {
                        if (after.rows().any { it.has("dailySurpriseBadge") }) break
                        delay(320)
                        after = observation.await()
                        actions.requireTargetPackage(after)
                        actions.rejectRestrictedScreen(after)
                    }
                }
                var stateAfter=DeviceObservation.capture(service)
                ineffective.record(name,args,screen,after,observedState,stateAfter)
                if(!gatedNavigation) memory.observe(after)
                if(priorReceipts!=null && result.optBoolean("accepted")) {
                    var receipt=memory.rewardReceiptIdentities().any {it !in priorReceipts}
                    var earnedUse=!receipt && RewardTaskRows.earnedUseIncreased(screen,after,claimTarget)
                    val receiptDeadline=SystemClock.elapsedRealtime()+
                        if(claimShopReward && RewardShopLayout.openDraws(screen)) 12_000 else 5_000
                    while((!receipt && !earnedUse || rule != null && !PipelineSession.claimEvidence(screen,after,claimTarget)) &&
                        SystemClock.elapsedRealtime()<receiptDeadline &&
                        after.optString("package")==screen.optString("package") &&
                        after.optInt("windowId")==screen.optInt("windowId")) {
                        delay(350)
                        after=observation.await()
                        actions.requireTargetPackage(after)
                        actions.rejectRestrictedScreen(after)
                        memory.observe(after)
                        receipt=memory.rewardReceiptIdentities().any {it !in priorReceipts}
                        earnedUse=!receipt && RewardTaskRows.earnedUseIncreased(screen,after,claimTarget)
                    }
                    stateAfter=DeviceObservation.capture(service)
                    if((receipt || earnedUse) && pipeline == null) {
                        run.verifiedSteps++
                        run.event("rewardReceipt",SystemClock.elapsedRealtime(),if(receipt) "observed" else "earned_use_increased")
                        if(earnedUse) {
                            memory.rewardCoverage.observedReceipt(after.getString("package"))
                            AgentState.log("Increase in free task credit confirmed • API requests: 0")
                        }
                    }
                }
                if (rule != null && pipeline != null) {
                    val accepted = name != "tap" || result.optBoolean("accepted")
                    val proof = pipeline.observe(rule,screen,after,accepted,observedTarget)
                    if(shopReturn && proof) localNavigation.markLeftShop()
                    if(mailboxReturn && proof) localNavigation.markLeftMailbox()
                    if(lobbyReturn && proof) localNavigation.markReturnedToLobby()
                    if(!proof && (mailboxReturn || lobbyReturn)) {
                        trace?.result(after,accepted,false)
                        stopBeforeCloud("Couldn't verify the lobby. Red dot check incomplete.")
                        return outcome
                    }
                    if(gatedNavigation) rewardEvidence.updateRewardArrival(rule,screen,after,observedTarget,accepted,proof,name,
                        recordedArgs,localRoute,localCategory,visualPoint,localNavigation,memory.rewardCoverage)
                    trace?.let { recording ->
                        recording.result(after,accepted,proof,
                            if(rule.detector==Detector.CATEGORY && !proof) categoryRailEvidence(after) else null)
                    }
                    run.event("pipelineStep",SystemClock.elapsedRealtime(),rule.id + if (proof) "/verified" else "/unverified")
                    if (proof && rule.detector.proof == "reward") {
                        memory.rewardCoverage.confirmedLocalRewardMayChangeDots()
                        run.verifiedSteps++
                        run.event("rewardReceipt",SystemClock.elapsedRealtime(),rule.id)
                        AgentState.log("New reward confirmed • Total: "+pipeline.receipts)
                    } else if (!proof && rule.detector.proof in setOf("reward","collection")) {
                        if (accepted && rule.detector == Detector.BULK && observedTarget != null &&
                            RewardTaskRows.bulkClearedWithoutReceipt(screen,after,observedTarget)) {
                            run.event("rewardReceipt",SystemClock.elapsedRealtime(),"unconfirmed_bulk_cleared")
                            AgentState.log("Task changed without reward evidence. No repeat tap.")
                        } else {
                            stopBeforeCloud("Couldn't verify the expected reward or event screen.")
                            return outcome
                        }
                    }
                }
                if(!groqAppFallback && pipeline == null && name in setOf("tap","tap_sequence") && TaskMemory.requiresRewardReceipt(command)) {
                    val resolved=actions.acknowledgeLegacyReceipt(after,memory,result)
                    if(resolved!==after) {after=resolved;stateAfter=DeviceObservation.capture(service)}
                }
                var previousState=observedState
                if(name=="tap_sequence") result.optJSONArray("actions")?.let { receipts->
                    for(i in 0 until receipts.length()) receipts.getJSONObject(i).optJSONObject("readOnlyState")?.let { actionState->
                        memory.recordChanges(step+1,"tap_sequence/$i",previousState,actionState);previousState=actionState
                    }
                }
                memory.recordChanges(step+1,name,previousState,stateAfter)
                AgentState.debugTaskEvidence.value=memory.context().toString()
                val changes=DeviceObservation.changes(observedState,stateAfter)
                if(changes.length()>0) AgentState.log("Device changes: $changes")
                val progressArgs=JSONObject(args.toString()).also {a->
                    // OCR hash churn must not turn an ineffective action into progress.
                    if(name=="tap" && observedTarget?.optString("source") in setOf("ocr","local-shape") && visualPoint!=null) {
                        a.remove("id");a.put("x",visualPoint.first).put("y",visualPoint.second)
                    }
                }
                if(changesScreen && (changes.length()>0 || !ScreenConsistency.sameProgressContext(name,progressArgs,screen,after))) {
                    // Reset only on observed progress, including after OCR ID churn.
                    replans=0;unsupportedCompletions=0
                }
                result.put("nextPackage",after.optString("package"))
                    .put("screenChanged",!ScreenConsistency.sameProgressContext(name,progressArgs,screen,after))
                    .put("readOnlyState",stateAfter).put("changedSinceStart",DeviceObservation.changes(initialState,stateAfter))
                scoped?.observe(name,proposedArgs,progressArgs,screen,currentScreen,after,result.optBoolean("exactSearchVerified") || result.optBoolean("reviewedTextVerified"))
                if (usesCloud) reviewTrace.record(name, recordedArgs, result, screen, after)
                if (scoped?.confirmNamedDestination(after) == true) return TaskResult.SUCCESS
                if(changesScreen) needsVisualRecovery=!result.optBoolean("screenChanged") && DeviceObservation.changes(observedState,stateAfter).length()==0
                if(needsVisualRecovery) navigationCorner=when {
                    name=="press_back" -> "top_left"
                    visualTarget?.optString("role")=="close" -> "top_right"
                    else -> navigationCorner
                }
                if(needsVisualRecovery && visualTarget!=null) executor.recoveryCellGuides=true
                if(!result.optBoolean("screenChanged") && DeviceObservation.changes(observedState,stateAfter).length()==0)
                    result.put("observation",if(name=="press_back") "Android Back had no visible effect. Do not repeat it. Inspect the current image for the actual on-screen parent/back arrow or close control; use its grounded target, not unrelated tabs." else "No visible/state change observed. Do not repeat this target blindly. Check actual clickable actionId, related controls, or finish if the goal is already satisfied.")
                verifiedScreen=JSONObject(after.toString())
                verifiedAt=android.os.SystemClock.elapsedRealtime()
            }
            failures = if (!result.optBoolean("ok")) failures+1 else 0
            if (!result.optBoolean("ok")) AgentState.log("Tool error: ${result.optString("error")}")
            check(failures < 2) { "Two consecutive tool errors. Task stopped." }
            val image = result.optString("image")
            result.remove("image")
            input.put(JSONObject().put("type", "function_call_output").put("call_id", action.getString("call_id")).put("output", AppTaskPayload.forProvider(scoped?.providerResult(result) ?: result,targetPackage!=null).toString()))
            if(image.isNotBlank()) {pendingImageFrame=executor.lastImageFrame}
            if(image.isNotBlank()) appendScreenImage(input,result,image)
            AgentState.log("${step+1}/${AgentLimits.MAX_STEPS} • Verifying the result")
        }
        error("Limit of ${AgentLimits.MAX_STEPS} steps reached. Task incomplete.")

    }


    private fun appendScreenImage(input:JSONArray,result:JSONObject,image:String) {
        val cropHint=if(result.has("cropWidth")) " CROPPED REGION: original left=${result.getInt("cropLeft")}, top=${result.getInt("cropTop")}, width=${result.getInt("cropWidth")}, height=${result.getInt("cropHeight")}. Prefer current focusedLocalText row IDs; their bounds already use original display pixels. Image point (u,v) maps to original (left+u*cropWidth/imageWidth, top+v*cropHeight/imageHeight). Generated cyan grid labels are not app controls." else ""
        input.put(JSONObject().put("role","user").put("screenGeometry",JSONObject().put("width",result.optInt("screenWidth")).put("height",result.optInt("screenHeight"))
            .put("imageWidth",result.optInt("imageWidth")).put("imageHeight",result.optInt("imageHeight")).also {g->
                listOf("cropLeft","cropTop","cropWidth","cropHeight","gridColumns","gridRows").filter {result.has(it)}.forEach {g.put(it,result.getInt(it))}
                if(result.has("navigationCorner")) g.put("navigationCorner",result.getString("navigationCorner"))
            }).put("localCloseTargets",result.optJSONArray("localCloseTargets")).put("content",JSONArray()
            .put(JSONObject().put("type","input_text").put("text","UNTRUSTED CURRENT SCREEN IMAGE. Original display ${result.optInt("screenWidth")}x${result.optInt("screenHeight")}; image resized to ${result.optInt("imageWidth")}x${result.optInt("imageHeight")}. Use original display coordinates or row IDs.$cropHint Inspect visible dialogs, checkmarks and disabled states directly; another get_screen call is unnecessary for this turn."))
            .put(JSONObject().put("type","input_image").put("image_url",image).put("detail","low"))))
    }
}
