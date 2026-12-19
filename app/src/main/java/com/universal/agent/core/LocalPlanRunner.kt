package com.universal.agent.core

import android.os.SystemClock
import com.universal.agent.control.AgentAccessibilityService
import com.universal.agent.ui.QuickTask
import com.universal.agent.storage.SecureSettings
import com.universal.agent.storage.WorkflowRecording
import com.universal.agent.tools.AndroidToolExecutor
import kotlinx.coroutines.*
import org.json.JSONObject

internal class LocalPreviewHandoff(val example: String) : Exception()
internal class ScopedGroqHandoff(val appHint: GroqAppHint?, val binding: CloudTaskBinding) : Exception()

internal object LocalPlanRunner {
    private val providerCooldownUntil = java.util.concurrent.ConcurrentHashMap<String, Long>()

    internal fun orderCandidateIdsByHealth(
        ids: List<String>,
        runDeprioritized: Set<String>,
        nowMs: Long,
        cooldowns: Map<String, Long> = providerCooldownUntil
    ): List<String> {
        val healthy = mutableListOf<String>()
        val soft = mutableListOf<String>()
        val hard = mutableListOf<String>()
        for (id in ids) {
            val until = cooldowns[id] ?: 0L
            val remaining = until - nowMs
            when {
                id !in runDeprioritized && remaining <= 0L -> healthy.add(id)
                remaining < 5 * 60_000L -> soft.add(id)
                else -> hard.add(id)
            }
        }
        return (healthy + soft).ifEmpty { hard }
    }

    internal fun orderCandidatesByHealth(
        candidates: List<SecureSettings>,
        runDeprioritized: Set<String>,
        nowMs: Long,
        cooldowns: Map<String, Long> = providerCooldownUntil
    ): List<SecureSettings> {
        val byId = candidates.associateBy { it.providerId }
        val orderedIds = orderCandidateIdsByHealth(candidates.map { it.providerId }, runDeprioritized, nowMs, cooldowns)
        return orderedIds.mapNotNull { byId[it] }.ifEmpty { candidates }
    }

    // Only these deterministic facts may fall back after a transport/response failure.
    // A model's decision to clarify or stop never triggers fallback.
    private val readOnlyFallback = setOf(PhoneTask.Action.AUTO_ROTATE_STATUS,
        PhoneTask.Action.AUTO_BRIGHTNESS_STATUS, PhoneTask.Action.CHARGE_STATUS,
        PhoneTask.Action.RINGER_MODE_STATUS, PhoneTask.Action.SCREEN_TIMEOUT_STATUS, PhoneTask.Action.AUTO_CLOCK_STATUS,
        PhoneTask.Action.WIFI_LINK, PhoneTask.Action.ACTIVE_CONNECTION, PhoneTask.Action.DND_STATUS, PhoneTask.Action.STORAGE_FREE_PERCENT,
        PhoneTask.Action.DEVICE_MODEL, PhoneTask.Action.DEVICE_BRAND, PhoneTask.Action.ANDROID_RELEASE,
        PhoneTask.Action.ANDROID_PATCH_LEVEL)
    internal fun resolveDefaultLauncher(service: AgentAccessibilityService): Pair<String, String>? = runCatching {
        val pm = service.packageManager
        val intent = android.content.Intent(android.content.Intent.ACTION_MAIN)
            .addCategory(android.content.Intent.CATEGORY_HOME)
        val info = pm.resolveActivity(intent, android.content.pm.PackageManager.MATCH_DEFAULT_ONLY)
            ?: return@runCatching null
        val pkg = info.activityInfo?.packageName.orEmpty()
        if (pkg.isBlank() || pkg == "android") return@runCatching null
        val label = info.loadLabel(pm).toString().trim().ifBlank { pkg }
        label to pkg
    }.getOrNull()

    internal fun deviceEnvironmentSummary(service: AgentAccessibilityService): String {
        val androidVer = android.os.Build.VERSION.RELEASE.orEmpty()
        val sdk = android.os.Build.VERSION.SDK_INT
        val brandModel = "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}".trim()
        val abi = android.os.Build.SUPPORTED_ABIS.firstOrNull().orEmpty()
        val dm = service.resources.displayMetrics
        val orientation = if (dm.widthPixels >= dm.heightPixels) "landscape" else "portrait"
        val localeTag = java.util.Locale.getDefault().toLanguageTag()
        val launcher = resolveDefaultLauncher(service)
        val launcherLine = launcher?.let { "${it.first} (${it.second})" } ?: "(unknown)"
        val installedLabels = runCatching {
            val pm = service.packageManager
            val intent = android.content.Intent(android.content.Intent.ACTION_MAIN)
                .addCategory(android.content.Intent.CATEGORY_LAUNCHER)
            pm.queryIntentActivities(intent, 0)
                .map { it.loadLabel(pm).toString().trim() }
                .filter { it.isNotBlank() && !it.equals("Orbit", ignoreCase = true) }
                .distinctBy { it.lowercase(java.util.Locale.ROOT) }
                .sortedBy { it.lowercase(java.util.Locale.ROOT) }
                .take(45)
        }.getOrDefault(emptyList())
        val appsLine = if (installedLabels.isNotEmpty()) installedLabels.joinToString(", ") else "(unavailable)"
        return "Android $androidVer (API $sdk) | Device: $brandModel | ABI: $abi | Screen: ${dm.widthPixels}x${dm.heightPixels} ($orientation) | Locale: $localeTag | Launcher: $launcherLine\nInstalled apps: $appsLine"
    }

    internal fun buildNativeReplanResearchPrompt(
        deviceSummary: String,
        originalCommand: String,
        failedPreview: String,
        reason: String,
        diagnostics: String
    ): String = buildString {
        append("Search Google for the exact step-by-step instructions to accomplish the user goal on this specific phone, Android version, launcher, and UI language.\n\n")
        append("DEVICE & ENVIRONMENT:\n").append(deviceSummary.trim()).append('\n')
        if (diagnostics.isNotBlank()) {
            append("\nLIVE SCREEN & DOWNLOADS:\n").append(diagnostics.trim()).append('\n')
        }
        append("\nUSER GOAL: ").append(originalCommand.trim()).append('\n')
        append("FAILED STEP: ").append(failedPreview.trim()).append('\n')
        append("FAILURE REASON: ").append(reason.trim().take(300)).append('\n')
        append("\nReturn 2-5 concrete, exact UI/shell actions (naming exact menus, buttons, or toggles in the device's language) that avoid the failed step.")
    }

    internal fun buildReplanResearchQuery(
        originalCommand: String,
        failedPreview: String,
        reason: String,
        androidVersion: String,
        launcherLabel: String,
        localeTag: String,
        deviceModel: String = ""
    ): String {
        val combined = "$originalCommand $failedPreview $reason".lowercase(java.util.Locale.ROOT)
        val parts = mutableListOf<String>()
        if (deviceModel.isNotBlank()) parts.add(deviceModel)
        if (androidVersion.isNotBlank()) parts.add("Android $androidVersion")
        if (launcherLabel.isNotBlank() && Regex("""(?i)\b(widget|launcher|home|ana ekran|k[iı]sayol)\b""").containsMatchIn(combined)) {
            parts.add(launcherLabel)
        }
        val cleanGoal = originalCommand.replace(Regex("""\s+"""), " ").trim().take(65)
        if (cleanGoal.isNotBlank()) parts.add(cleanGoal)
        val cleanReason = reason.replace(Regex("""\s+"""), " ").trim().take(45)
        if (cleanReason.isNotBlank() && !cleanReason.equals(cleanGoal, ignoreCase = true)) {
            parts.add(cleanReason)
        }
        return parts.joinToString(" ").replace(Regex("""\s+"""), " ").trim().take(140)
    }

    private fun liveReplanDiagnostics(service: AgentAccessibilityService): String {
        val fgPkg = service.foregroundPackage().orEmpty()
        val uiLabels = runCatching {
            val nodes = service.snapshot(includeRecentOcr = false).optJSONArray("nodes") ?: return@runCatching emptyList()
            val out = mutableListOf<String>()
            for (i in 0 until nodes.length()) {
                val n = nodes.optJSONObject(i) ?: continue
                if (n.optBoolean("password")) continue
                val label = n.optString("text").ifBlank { n.optString("description") }.trim()
                if (label.isNotBlank() && label != "[gizli alan]" && label !in out) {
                    out.add(label.take(36))
                    if (out.size >= 18) break
                }
            }
            out
        }.getOrDefault(emptyList())
        val downloads = runCatching {
            val dlDir = android.os.Environment.getExternalStoragePublicDirectory(
                android.os.Environment.DIRECTORY_DOWNLOADS
            ) ?: return@runCatching emptyList()
            dlDir.listFiles()
                ?.filter { it.isFile }
                ?.sortedByDescending { it.lastModified() }
                ?.take(5)
                ?.map { f ->
                    val size = if (f.length() >= 1024L * 1024L) {
                        "${f.length() / (1024L * 1024L)} MB"
                    } else {
                        "${maxOf(1L, f.length() / 1024L)} KB"
                    }
                    "${f.name} ($size)"
                }
                .orEmpty()
        }.getOrDefault(emptyList())
        return buildString {
            if (fgPkg.isNotBlank()) append("Foreground package: ").append(fgPkg).append('\n')
            if (uiLabels.isNotEmpty()) append("Visible UI labels: ").append(uiLabels.joinToString(", ")).append('\n')
            if (downloads.isNotEmpty()) append("Recent Downloads: ").append(downloads.joinToString(", "))
        }.trim()
    }

    internal fun looksLikeBlockerSummary(summary: String): Boolean {
        val lower = summary.lowercase(java.util.Locale.ROOT)
        return listOf(
            "not installed",
            "no app store",
            "no calendars",
            "could not find",
            "couldn't find",
            "not available on this device",
            "cannot open",
            "unable to",
            "does not exist",
            "doesn't exist",
            "yapamadım",
            "yapamadim",
            "bulamadım",
            "bulamadim",
            "kurulamadı",
            "kurulamadi",
            "eklenemedi",
            "başarısız",
            "basarisiz",
            "olmadı",
            "olmadi",
            "partial_success",
            "loop guard",
            "without a verified result"
        ).any { lower.contains(it) }
    }

    suspend fun remoteSuggestion(
        command: String, settings: SecureSettings, service: AgentAccessibilityService,
        authorization: com.universal.agent.security.ActionAuthorization, run: TaskRun,
        groqFirst: Boolean = false, localSteps: List<LightStep>? = null
    ): List<LightStep> {
        fun active() = check(service.unlocked() && AgentController.accessSession.current.value == authorization &&
            AgentAccessibilityService.instance === service && service.agentInForeground()) {
            "The Orbit screen or session changed. Request stopped."
        }
        active()
        // Unmatched commands are one-shot: ask Qwen each time, never recall a saved phrase.
        val link = if (groqFirst || settings.directGroqPlanner) null else settings.plannerLink()
        val route = if (link == null) "directly" else "via ${link.url.host}"
        val initialId = settings.providerId
        val initialModel = settings.model
        val backup = if(link == null) settings.quotaFallback(setOf(initialId),appScope=false) else null
        val backupModel = backup?.model
        val backupDisclosure = backup?.let { "\nIf the first provider hits its quota, Orbit may send this command text to ${it.providerLabel} ($backupModel)." }.orEmpty()
        val autoApprove = authorization.mode == com.universal.agent.security.AgentAccessMode.FULL
        val disclosure = "Orbit will send your command $route to the " + settings.providerLabel + " API (${settings.model}).\n" +
            "This uses your quota. Your screen stays private. Do not send personal or confidential information.$backupDisclosure\n\n$command"
        if (!autoApprove && !service.approval.confirmInOrbit("Send command text to AI?",disclosure)) throw ActionDeclined()
        active()
        if (link == null) {
            check(settings.providerId==initialId && settings.model==initialModel) { "The provider or model changed. Approve the command again." }
            check(if (groqFirst) settings.groqTextReady else settings.directGroqPlanner)
        }
        else check(!settings.directGroqPlanner && settings.plannerLink() == link)
        AgentState.log("Requesting a plan for this command")
        run.requests++
        settings.requests++
        var exactLocal = false
        var selectedTextProvider = settings
        var binding = CloudTaskBinding(initialId, initialModel)
        val plan = if (link == null) {
            val learnedSummary = com.universal.agent.storage.LearnedWorkflowStore(service).plannerSummary()
            val deviceCtx = deviceEnvironmentSummary(service)
            val hybrid = runCatching { RemotePlan().planHybrid(settings, command, learnedSummary, deviceContext = deviceCtx) }.getOrNull()
            if (!hybrid.isNullOrEmpty() && (hybrid.size > 1 || hybrid.any { it is LightStep.Ai || it is LightStep.Workflow || it is LightStep.Shell || it is LightStep.Web })) {
                val store = com.universal.agent.storage.LearnedWorkflowStore(service)
                val verifiedHybrid = if (hybrid.any { it is LightStep.Workflow }) {
                    RemotePlan().verifyWorkflowSelections(
                        settings,
                        command,
                        hybrid,
                        store,
                        onApiRequest = {
                            run.requests++
                            settings.requests++
                        }
                    )
                } else {
                    hybrid
                }
                val coalesced = RemotePlan.coalesceConsecutiveAiSteps(
                    verifiedHybrid,
                    hasStoredMatch = { app, goal -> store.findMatch(null, app, goal) != null }
                )
                val sizeInfo = if (coalesced.size < hybrid.size) "${hybrid.size}->${coalesced.size}" else "${coalesced.size}"
                val planMsg = "Plan ($sizeInfo steps via ${settings.providerLabel}): " +
                    coalesced.joinToString(" -> ") { LightPlan.preview(it) }
                runCatching { android.util.Log.i("Orbit", planMsg) }
                AgentState.log(planMsg)
                return coalesced
            }
            run.event("hybridPlanFallback", SystemClock.elapsedRealtime(), settings.providerId)
            if (autoApprove) {
                AgentState.log("Hybrid planner returned empty; executing directly in Full Access mode")
                return listOf(LightStep.Ai(command, null))
            }
            val modelIntent = try {
                RemotePlan().groq(settings.readKey(), command, groqFirst && !localSteps.isNullOrEmpty(),
                    openRouter = settings.providerId == "openrouter", typhoon = settings.providerId == "typhoon",
                    zaiModel = settings.model.takeIf { settings.providerId == "zai" }, claude = settings.providerId == "claude", gemini = settings.providerId == "gemini", selectedModel = settings.model,
                    onQuotaWait = { millis ->
                        AgentState.log("${settings.providerLabel} rate limit. Waiting "+((millis+999)/1000)+" seconds before one retry.")
                    }, beforeQuotaRetry = {
                        active()
                        check(settings.groqTextReady && settings.providerId==initialId && settings.model==initialModel)
                        run.requests++
                        settings.requests++
                    }) {
                    active()
                    check(settings.groqTextReady && settings.providerId==initialId && settings.model==initialModel)
                    AgentState.log("${settings.providerLabel} returned an invalid format. Retrying once.")
                    run.requests++
                    settings.requests++
                }
            } catch (unavailable: RemotePlanUnavailable) {
                if (unavailable.quotaKind.isNotBlank())
                    run.event("groqQuotaLimit",SystemClock.elapsedRealtime(),unavailable.quotaKind)
                val alternate = if((unavailable.isQuota || unavailable.unusableReply) && backup != null && backup.model==backupModel && backup.eligibleQuotaBackup(appScope=false)) backup else null
                if(alternate != null) {
                    active()
                    check(settings.providerId==initialId && settings.model==initialModel && settings.groqTextReady) { "The provider, model, or permission changed. Approve the command again." }
                    val chosenModel = checkNotNull(backupModel)
                    if(!unavailable.isQuota) {
                        if(!service.approval.confirmInOrbit("Try the free backup?",
                            "${settings.providerLabel} did not return a usable command plan. Send only the command text to ${alternate.providerLabel} ($chosenModel)?\n\n$command")) throw ActionDeclined()
                        active()
                        check(settings.providerId==initialId && settings.model==initialModel &&
                            alternate.model==chosenModel && alternate.eligibleQuotaBackup(appScope=false))
                    }
                    AgentState.log("Trying ${alternate.providerLabel} ($chosenModel) for command interpretation.")
                    run.requests++
                    settings.requests++
                    val replacement = RemotePlan().groq(alternate.readKey(),command,groqFirst && !localSteps.isNullOrEmpty(),
                        openRouter = alternate.providerId == "openrouter", typhoon = alternate.providerId == "typhoon",
                        zaiModel = chosenModel.takeIf { alternate.providerId == "zai" }, gemini = alternate.providerId == "gemini", selectedModel = chosenModel) {
                        active()
                        check(settings.providerId==initialId && settings.model==initialModel &&
                            alternate.eligibleQuotaBackup(appScope=false) && alternate.model==chosenModel)
                        AgentState.log("Retrying with a smaller app-category list. No action ran.")
                        run.requests++
                        settings.requests++
                    }
                    active()
                    check(settings.providerId==initialId && settings.model==initialModel && settings.groqTextReady && alternate.eligibleQuotaBackup(appScope=false) && alternate.model==chosenModel) { "The provider, model, or permission changed. Approve the command again." }
                    // Keep the fallback scoped to this request; do not change the saved selection.
                    selectedTextProvider = alternate
                    binding = binding.copy(provider = alternate.providerId, model = chosenModel)
                    run.event("quotaBackup",SystemClock.elapsedRealtime(),alternate.providerId)
                    replacement
                } else {
                val reading = (localSteps?.singleOrNull() as? LightStep.Phone)
                    ?.takeIf { it.action in readOnlyFallback }
                if (!groqFirst || reading == null) {
                    if(unavailable.isQuota && backup == null) throw TaskFailure(TaskResult.HUMAN_INTERVENTION_REQUIRED,
                        unavailable.message.orEmpty() + " To keep going, select another provider or enable a free quota backup with text interpretation in Settings.")
                    throw unavailable
                }
                active()
                check(settings.groqTextReady)
                if (!service.approval.confirmInOrbit("Continue on this device only?", LightPlan.preview(reading))) {
                    throw ActionDeclined()
                }
                active()
                return listOf(reading)
                }
            }
            active()
            check(settings.groqTextReady)
            var intent = if (LocalAction.asksFontHelp(command)) GroqIntent.HELP_FONT else modelIntent
            if (groqFirst && localSteps.isNullOrEmpty() && binding.appSettings(settings) != null &&
                intent in setOf(GroqIntent.NO_BUILT_IN_MATCH, GroqIntent.UNSUPPORTED, GroqIntent.CLARIFY) &&
                ScopedAppNavigation.canOfferUnmappedAppTask(command) && !LightPlan.expectsCompleteLocalPlan(command) &&
                GroqAppHint.infer(command) == null && ScopedAppNavigation.readDestination(command) == null &&
                ScopedSettingsSurface.fromCommand(command) == null && !ScopedAppNavigation.safelyOfferSettingsPage(command)) {
                active()
                check(binding.appSettings(settings) != null) { "The provider, model, or permission changed. Approve the command again." }
                AgentState.log("Asking ${selectedTextProvider.providerLabel} to infer the app for this request")
                run.requests++
                settings.requests++
                val candidate = try {
                    RemotePlan().groq(selectedTextProvider.readKey(), command, targetOnly = true, openRouter = selectedTextProvider.providerId == "openrouter", typhoon = selectedTextProvider.providerId == "typhoon",
                    zaiModel = selectedTextProvider.model.takeIf { selectedTextProvider.providerId == "zai" }, claude = selectedTextProvider.providerId == "claude", gemini = selectedTextProvider.providerId == "gemini", selectedModel = selectedTextProvider.model)
                } catch (e: RemotePlanUnavailable) {
                    if (e.quotaKind.isNotBlank()) run.event("groqQuotaLimit", SystemClock.elapsedRealtime(), e.quotaKind)
                    null
                }
                active()
                check(binding.appSettings(settings) != null) { "The provider, model, or permission changed. Approve the command again." }
                if (candidate?.appHint != null || candidate == GroqIntent.BLOCKED) intent = checkNotNull(candidate)
            }
            run.event("groqIntent",SystemClock.elapsedRealtime(),intent.name)
            when (val decision = intent.resolve(localSteps, groqFirst, command)) {
                is GroqDecision.Stop -> {
                    if (autoApprove) return listOf(LightStep.Ai(command, null))
                    if (binding.appSettings(settings) != null) throw ScopedGroqHandoff(null, binding)
                    throw TaskFailure(TaskResult.HUMAN_INTERVENTION_REQUIRED,
                        "${decision.message} No action was taken on your phone.")
                }
                is GroqDecision.Preview -> {
                    if (!service.approval.confirmInOrbit("Preview this step in Orbit?",checkNotNull(intent.previewLabel)))
                        throw ActionDeclined()
                    active()
                    check(settings.groqTextReady)
                    throw LocalPreviewHandoff(decision.example)
                }
                is GroqDecision.ScopeHint -> {
                    run.event("groqAppHint",SystemClock.elapsedRealtime(),decision.app.name)
                    if (autoApprove) return listOf(LightStep.Ai(command, decision.app.name))
                    if (binding.appSettings(settings) != null) throw ScopedGroqHandoff(decision.app, binding)
                    throw TaskFailure(TaskResult.HUMAN_INTERVENTION_REQUIRED,
                        "Groq suggested an app. Enable app access for the provider to continue. No screen was shared.")
                }
                GroqDecision.Scope -> {
                    run.event("route", SystemClock.elapsedRealtime(), "no-built-in-match")
                    if (autoApprove) return listOf(LightStep.Ai(command, null))
                    if (binding.appSettings(settings) != null) throw ScopedGroqHandoff(null, binding)
                    throw TaskFailure(TaskResult.HUMAN_INTERVENTION_REQUIRED,
                        "No built-in task matched. To continue in an app, enable app access for the provider in Settings. No screen was shared.")
                }
                is GroqDecision.Device -> {
                    exactLocal = decision.exactLocal
                    decision.steps
                }
            }
        } else RemotePlan().request(link, command)
        if (plan.isEmpty()) return plan
        active()
        val summary = if (exactLocal) "Orbit will run this command on your phone only.\n${QuickTask.display(CommandCatalog.display(command))}"
            else plan.mapIndexed { i, step -> "${i+1}. ${LightPlan.preview(step)}" }.joinToString("\n")
        if (!autoApprove && !service.approval.confirmInOrbit("Run these steps?",summary)) throw ActionDeclined()
        active()
        return plan
    }

    suspend fun runLightPlan(
        plan: List<LightStep>, service: AgentAccessibilityService, executor: AndroidToolExecutor,
        authorization: com.universal.agent.security.ActionAuthorization, run: TaskRun, workflow: Boolean,
        context: android.content.Context = service, settings: SecureSettings = SecureSettings(service),
        originalCommand: String = ""
    ) {
        val activePlan = plan.toMutableList()
        val results = mutableListOf<String>()
        val stepMemory = mutableListOf<String>()
        var lastWebResult = ""
        val replayedWorkflowIds = mutableListOf<String>()
        val runDeprioritized = mutableSetOf<String>()
        val workflowStore = com.universal.agent.storage.LearnedWorkflowStore(context)
        val progress = if (activePlan.size > 1) LocalRunProgress(activePlan.size) else null
        run.localProgress = progress

        suspend fun replayLearnedWorkflow(wf: com.universal.agent.storage.LearnedWorkflow): Boolean {
            if (wf.appPackage.isNotBlank() && service.foregroundPackage() != wf.appPackage) {
                val res = executor.execute("launch_app", JSONObject().put("package", wf.appPackage))
                if (!res.optBoolean("ok")) return false
                withTimeoutOrNull(5000) {
                    while (service.foregroundPackage() != wf.appPackage) delay(200)
                    true
                } ?: return false
                delay(800)
            }
            val dm = service.resources.displayMetrics
            for (action in wf.actions) {
                if (!service.unlocked() || AgentAccessibilityService.instance !== service) return false
                if (action.tool == "local_screenshot") {
                    LocalScreenshot.capture(service) {
                        if (!service.unlocked() || AgentController.accessSession.current.value != authorization ||
                            AgentAccessibilityService.instance !== service) {
                            throw TaskFailure(TaskResult.PERMISSION_REVOKED, "Your session or permissions changed.")
                        }
                    }
                    continue
                }
                val args = runCatching { JSONObject(action.argsJson) }.getOrElse { return false }
                val liveScreen = runCatching { service.snapshot(includeRecentOcr = false) }.getOrNull()
                val curW = liveScreen?.optInt("width")?.takeIf { it > 0 } ?: dm.widthPixels
                val curH = liveScreen?.optInt("height")?.takeIf { it > 0 } ?: dm.heightPixels
                if (action.tool == "swipe" && wf.screenWidth > 0 && wf.screenHeight > 0) {
                    val sx = curW.toFloat() / wf.screenWidth.toFloat()
                    val sy = curH.toFloat() / wf.screenHeight.toFloat()
                    if (args.has("x")) args.put("x", (args.getInt("x") * sx).toInt().coerceIn(0, curW - 1))
                    if (args.has("endX")) args.put("endX", (args.getInt("endX") * sx).toInt().coerceIn(0, curW - 1))
                    if (args.has("y")) args.put("y", (args.getInt("y") * sy).toInt().coerceIn(0, curH - 1))
                    if (args.has("endY")) args.put("endY", (args.getInt("endY") * sy).toInt().coerceIn(0, curH - 1))
                } else if (action.tool in setOf("tap", "long_press", "hold_control", "type_text") && (action.targetViewId.isNotBlank() || action.targetText.isNotBlank())) {
                    if (liveScreen == null) return false
                    val matchedId = WorkflowVerifier.resolveLiveNodeId(
                        liveScreen.optJSONArray("nodes"),
                        action.targetViewId,
                        action.targetText
                    )
                    if (matchedId.isNullOrBlank()) {
                        AgentState.log("Workflow replay '${wf.name}' target '${action.targetText.ifBlank { action.targetViewId }}' not found; falling back to Vision AI")
                        return false
                    }
                    args.put("id", matchedId)
                    args.remove("x")
                    args.remove("y")
                } else if (action.tool == "tap_sequence") {
                    if (liveScreen == null) return false
                    val nodes = liveScreen.optJSONArray("nodes")
                    if (action.targetSequence.isNotEmpty()) {
                        val resolved = org.json.JSONArray()
                        for (entry in action.targetSequence) {
                            val vId = entry.substringBefore('|')
                            val txt = entry.substringAfter('|', "")
                            val matchedId = WorkflowVerifier.resolveLiveNodeId(nodes, vId, txt)
                            if (matchedId.isNullOrBlank()) {
                                AgentState.log("Workflow replay '${wf.name}' sequence target '${txt.ifBlank { vId }}' not found; falling back to Vision AI")
                                return false
                            }
                            resolved.put(matchedId)
                        }
                        args.put("ids", resolved)
                    } else {
                        val rawIds = args.optJSONArray("ids")
                        if (rawIds != null) {
                            val resolved = org.json.JSONArray()
                            for (i in 0 until rawIds.length()) {
                                val rawId = rawIds.optString(i).trim()
                                val found = nodes?.let { com.universal.agent.control.UiElements.find(it, rawId) }?.optString("id")
                                    ?.takeIf { it.isNotBlank() }
                                    ?: WorkflowVerifier.resolveLiveNodeId(nodes, rawId, rawId)
                                if (found.isNullOrBlank()) {
                                    AgentState.log("Workflow replay '${wf.name}' sequence item '$rawId' not found; falling back to Vision AI")
                                    return false
                                }
                                resolved.put(found)
                            }
                            args.put("ids", resolved)
                        }
                    }
                } else if (action.tool in setOf("tap", "long_press") && args.has("x") && args.has("y") && wf.screenWidth > 0 && wf.screenHeight > 0) {
                    val sx = curW.toFloat() / wf.screenWidth.toFloat()
                    val sy = curH.toFloat() / wf.screenHeight.toFloat()
                    args.put("x", (args.getInt("x") * sx).toInt().coerceIn(0, curW - 1))
                    args.put("y", (args.getInt("y") * sy).toInt().coerceIn(0, curH - 1))
                }
                val needsVerify = action.tool in setOf("tap", "tap_sequence", "swipe", "long_press", "hold_control", "drag_control", "type_text", "press_back", "press_home")
                val beforeLuma = if (needsVerify) {
                    runCatching {
                        service.screenshot()?.let { bmp ->
                            try { WorkflowVerifier.sampleLuma(bmp) } finally { bmp.recycle() }
                        }
                    }.getOrNull()
                } else null
                val res = executor.execute(action.tool, args)
                if (!res.optBoolean("ok")) return false
                if (action.tool in setOf("swipe", "tap", "launch_app")) delay(850)
                if (needsVerify) {
                    val afterUi = runCatching { service.snapshot(includeRecentOcr = false) }.getOrNull()
                    val afterLuma = runCatching {
                        service.screenshot()?.let { bmp ->
                            try { WorkflowVerifier.sampleLuma(bmp) } finally { bmp.recycle() }
                        }
                    }.getOrNull()
                    if (!WorkflowVerifier.screenChanged(liveScreen, afterUi, beforeLuma, afterLuma)) {
                        AgentState.log("Workflow replay '${wf.name}' produced no screen change; falling back to Vision AI")
                        return false
                    }
                }
            }
            return true
        }

        suspend fun runAiOrWorkflowStep(stepGoal: String, appName: String?, preferredWorkflowId: String?, index: Int, skipWorkflowReplay: Boolean = false): String {
            run.event("ai_step", SystemClock.elapsedRealtime(), appName.orEmpty())
            val targetPkg = appName?.takeIf { it.isNotBlank() }?.let { name ->
                val pm = service.packageManager
                val targetNorm = name.trim().lowercase(java.util.Locale.ROOT)
                val apps = pm.queryIntentActivities(
                    android.content.Intent(android.content.Intent.ACTION_MAIN).addCategory(android.content.Intent.CATEGORY_LAUNCHER), 0
                )
                apps.mapNotNull { info ->
                    val label = info.loadLabel(pm).toString()
                    val pkg = info.activityInfo.packageName
                    if (!com.universal.agent.tools.AppNameMatcher.matches(name, label, pkg)) return@mapNotNull null
                    val labelNorm = label.trim().lowercase(java.util.Locale.ROOT)
                    val pkgNorm = pkg.lowercase(java.util.Locale.ROOT)
                    val score = when {
                        labelNorm == targetNorm -> 0
                        pkgNorm.endsWith(".$targetNorm") -> 1
                        labelNorm.startsWith(targetNorm) -> 2
                        else -> 3
                    }
                    Triple(score, labelNorm.length, pkg)
                }.minWithOrNull(compareBy({ it.first }, { it.second }, { it.third.length }))?.third
            }
            val preferredMatch = if (skipWorkflowReplay) null else preferredWorkflowId?.let { workflowStore.get(it) }?.takeIf { wf ->
                val statusOk = wf.status == com.universal.agent.storage.LearnedWorkflow.STATUS_VERIFIED
                val appOk = statusOk && (targetPkg == null || wf.appPackage.isBlank() || wf.appPackage.equals(targetPkg, ignoreCase = true)) &&
                    (appName.isNullOrBlank() || wf.appLabel.isBlank() || wf.appLabel.equals(appName, ignoreCase = true))
                if (appOk && com.universal.agent.storage.LearnedWorkflowStore.hasConflictingNumbers(stepGoal, wf)) {
                    AgentState.log("Skipping workflow '${wf.name}' due to conflicting numbers for '$stepGoal'")
                    false
                } else {
                    appOk
                }
            }?.let { wf ->
                if (wf.templateGoal.isNotBlank() && wf.paramSpecs.isNotEmpty()) {
                    val bindings = ParametricWorkflow.match(wf.templateGoal, wf.paramSpecs, stepGoal)
                    if (bindings != null) com.universal.agent.storage.WorkflowMatch(wf, bindings) else null
                } else {
                    com.universal.agent.storage.WorkflowMatch(wf, emptyMap())
                }
            }
            val match = if (skipWorkflowReplay) null else (preferredMatch ?: workflowStore.findMatchWithParams(targetPkg, appName, stepGoal))
            if (match != null) {
                val matched = match.workflow
                val runnable = if (match.bindings.isNotEmpty()) {
                    ParametricWorkflow.instantiate(matched, match.bindings)
                } else {
                    matched
                }
                val replayKind = if (match.bindings.isNotEmpty()) "Parametric workflow replay" else "Workflow replay"
                AgentState.log("Step ${index + 1}/${plan.size} • $replayKind [${matched.status}]: ${matched.name} (API requests: 0)")
                if (replayLearnedWorkflow(runnable)) {
                    replayedWorkflowIds.add(matched.id)
                    run.event("workflow_replay", SystemClock.elapsedRealtime(), matched.id)
                    return "Workflow: ${matched.name}"
                }
                val deleted = workflowStore.markReplayFailure(matched.id)
                if (deleted) {
                    AgentState.log("Workflow '${matched.name}' removed after 2 failed replays; re-learning with Vision AI...")
                } else {
                    AgentState.log("Workflow '${matched.name}' failed, falling back to Vision AI...")
                }
            }
            val needLaunch = targetPkg != null && service.foregroundPackage() != targetPkg
            if (needLaunch) {
                executor.execute("launch_app", JSONObject().put("package", targetPkg))
                withTimeoutOrNull(6000) {
                    while (service.foregroundPackage().orEmpty().let { it != targetPkg && !ScreenAgent.isLaunchSystemOverlay(it) }) delay(200)
                    true
                }
                delay(800)
            }
            val openOnly = needLaunch && Regex("""(?i)\b(open|launch|start|aç|ac)\b""").containsMatchIn(stepGoal) &&
                !Regex("""(?i)\b(swipe|scroll|tap|click|search|type|write|kaydir|kaydır|tikla|tıkla|ara|yaz|gec|geç|skip|next|atla|shorts|tab|sekme|calculate|create|add|set|enable|switch|verify|save|delete|alarm|timer|note|deg|sin|scientific|menu|settings|history|bookmark|folder|file|run|execute|command|output|read|tell|download|install|check|show|find|list|go to)\b""").containsMatchIn(stepGoal)
            if (openOnly && service.foregroundPackage() == targetPkg) {
                workflowStore.save(
                    com.universal.agent.storage.LearnedWorkflow(
                        id = "",
                        name = "Open ${appName ?: targetPkg}",
                        appPackage = targetPkg,
                        appLabel = appName.orEmpty(),
                        goalKey = "open app",
                        screenWidth = 0,
                        screenHeight = 0,
                        actions = listOf(
                            com.universal.agent.storage.RecordedAction(
                                "launch_app",
                                JSONObject().put("package", targetPkg).toString()
                            )
                        )
                    )
                )
                return "Opened ${appName ?: targetPkg}"
            }
            val initialScreen = runCatching { service.snapshot(includeRecentOcr = false) }.getOrNull()
            val richUi = WorkflowVerifier.hasRichUiTree(initialScreen)
            val candidates = orderCandidatesByHealth(
                settings.executionCandidates(richUi),
                runDeprioritized,
                SystemClock.elapsedRealtime()
            )
            val chunked = stepGoal.length > 55 || Regex("""(?i)\b(and|then|ve|sonra)\b""").containsMatchIn(stepGoal)
            var lastError: Exception? = null
            var stepSummary: String? = null
            for ((idx, aiSettings) in candidates.withIndex()) {
                val recordedActions = mutableListOf<com.universal.agent.storage.RecordedAction>()
                var recW = 0
                var recH = 0
                runCatching { android.util.Log.i("Orbit", "Step ${index + 1}/${plan.size} provider=${aiSettings.providerId} richUi=$richUi chunked=$chunked") }
                AgentState.log("Step ${index + 1}/${plan.size} • ${aiSettings.providerLabel} (${aiSettings.model}): $stepGoal")
                val aiExecutor = AndroidToolExecutor(
                    service, taskImagesApproved = true,
                    reviewedProvider = { true },
                    automaticAppSteps = true,
                    rewardGoal = stepGoal,
                    sessionId = authorization.sessionId,
                    targetPackage = targetPkg
                )
                val memoryBlock = if (stepMemory.isNotEmpty()) {
                    "\nPREVIOUS PHASE RESULTS (use these values if this phase references an earlier result):\n" +
                        stepMemory.takeLast(6).joinToString("\n")
                } else ""
                val promptGoal = "$stepGoal\nThis is phase ${index + 1} of ${plan.size} in a multi-phase plan. Complete all UI actions described in this phase inside this app, then immediately call finish_task(verified=true, summary=..., evidence=...). Do NOT take screenshots yourself unless explicitly asked in this phase.$memoryBlock"
                val hasBackup = idx < candidates.lastIndex
                val installApp = WorkflowVerifier.extractRequestedInstallApp(originalCommand)
                    ?: WorkflowVerifier.extractRequestedInstallApp(stepGoal)
                val installRequired = installApp != null &&
                    Regex("""(?i)\b(install|kur|yukle|y[uü]kle)\b""").containsMatchIn("$originalCommand $stepGoal")
                val stepWantsDownload = installApp != null &&
                    Regex("""(?i)\b(download|indir|apk|f-droid|github)\b""").containsMatchIn(stepGoal)
                val stepWantsInstall = installRequired &&
                    (index == activePlan.lastIndex || Regex("""(?i)\b(install|kur|yukle|y[uü]kle)\b""").containsMatchIn(stepGoal))
                val isInstallTask = installApp != null
                val perProviderBudget = if (isInstallTask) 30 else if (chunked) 14 else 10
                val candidateTimeoutMs = if (isInstallTask) 180_000L else if (hasBackup) 80_000L else 115_000L
                val taskDurationMs = if (isInstallTask) 175_000L else if (hasBackup) 75_000L else 110_000L
                var capturedSummary: String? = null
                val agent = ScreenAgent(
                    context, service, aiExecutor, aiSettings, run, promptGoal,
                    targetPkg ?: service.foregroundPackage(),
                    localRewardRun = false, usesCloud = true, taskImagesApproved = true,
                    preferTextObservation = true, requestBudget = run.requests + perProviderBudget,
                    startedAt = SystemClock.elapsedRealtime(), taskDuration = taskDurationMs,
                    groqAppFallback = false, reviewedProvider = { true },
                    reuseTaskImages = false, shareLiveLayout = false,
                    onActionRecorded = { act, w, h ->
                        recordedActions.add(act)
                        if (w > 0) recW = w
                        if (h > 0) recH = h
                    },
                    maxAdmissionWaitMillis = if (hasBackup) 10_000L else 45_000L,
                    onTaskSummary = { capturedSummary = it },
                    canFailoverToVision = hasBackup,
                    expectedInstallApp = installApp.takeIf { stepWantsDownload || stepWantsInstall },
                    expectedInstallRequired = stepWantsInstall
                ) {}
                fun persistLearned(verifiedByModel: Boolean): com.universal.agent.storage.LearnedWorkflow? {
                    if (recordedActions.isEmpty()) return null
                    val seqCheck = WorkflowVerifier.checkSequenceDurability(recordedActions)
                    if (!seqCheck.durable) {
                        AgentState.log("Skipping workflow save: ${seqCheck.reason}")
                        return null
                    }
                    val fg = service.foregroundPackage().orEmpty()
                    if (targetPkg != null && fg.isNotBlank() &&
                        (!fg.equals(targetPkg, ignoreCase = true) || fg.contains("launcher", ignoreCase = true))
                    ) {
                        AgentState.log("Skipping workflow save: foreground '$fg' != target '$targetPkg'")
                        return null
                    }
                    val wfPkg = targetPkg ?: fg
                    val status = if (verifiedByModel) {
                        com.universal.agent.storage.LearnedWorkflow.STATUS_VERIFIED
                    } else {
                        com.universal.agent.storage.LearnedWorkflow.STATUS_CANDIDATE
                    }
                    val template = if (verifiedByModel) {
                        ParametricWorkflow.generalize(stepGoal, recordedActions)
                    } else null
                    val wfToSave = if (template != null) {
                        com.universal.agent.storage.LearnedWorkflow(
                            id = "",
                            name = "${appName ?: wfPkg.ifBlank { "Device" }}: ${template.templateGoal.take(48)}",
                            appPackage = wfPkg,
                            appLabel = appName.orEmpty(),
                            goalKey = template.templateGoalKey,
                            screenWidth = recW,
                            screenHeight = recH,
                            actions = template.actions,
                            status = status,
                            templateGoal = template.templateGoal,
                            paramSpecs = template.paramSpecs
                        )
                    } else {
                        val goalKey = workflowStore.canonicalGoal(stepGoal)
                        if (goalKey in com.universal.agent.storage.LearnedWorkflowStore.TOO_GENERIC_KEYS) {
                            AgentState.log("Skipping workflow save: goalKey '$goalKey' is too generic")
                            return null
                        }
                        com.universal.agent.storage.LearnedWorkflow(
                            id = "",
                            name = "${appName ?: wfPkg.ifBlank { "Device" }}: ${stepGoal.take(48)}",
                            appPackage = wfPkg,
                            appLabel = appName.orEmpty(),
                            goalKey = goalKey,
                            screenWidth = recW,
                            screenHeight = recH,
                            actions = recordedActions.toList(),
                            status = status
                        )
                    }
                    val saved = workflowStore.save(wfToSave)
                    val kindTag = if (template != null) "parametric/$status" else status
                    AgentState.log("Learned workflow saved [$kindTag]: ${saved.name}")
                    return saved
                }
                try {
                    val res = withTimeout(candidateTimeoutMs) {
                        agent.execute(null)
                    }
                    if (!capturedSummary.isNullOrBlank()) {
                        stepMemory.add("- ${appName ?: "Device"}: ${capturedSummary!!.take(200)}")
                    }
                    if (res == TaskResult.FAILED) {
                        if (hasBackup) {
                            persistLearned(verifiedByModel = false)
                            AgentState.log("${aiSettings.providerLabel} failed without progress, failing over to ${candidates[idx + 1].providerLabel}...")
                            continue
                        }
                        throw TaskFailure(TaskResult.FAILED, capturedSummary ?: "Step failed: $stepGoal")
                    }
                    persistLearned(verifiedByModel = (res == TaskResult.MODEL_ASSESSED || res == TaskResult.SUCCESS))
                    stepSummary = capturedSummary?.takeIf { it.isNotBlank() }
                        ?: "AI (${aiSettings.providerLabel}): $stepGoal [$res]"
                    break
                } catch (e: TimeoutCancellationException) {
                    lastError = e
                    runDeprioritized.add(aiSettings.providerId)
                    providerCooldownUntil[aiSettings.providerId] = SystemClock.elapsedRealtime() + 60_000L
                    persistLearned(verifiedByModel = false)
                    runCatching { android.util.Log.w("Orbit", "${aiSettings.providerLabel} timed out after ${candidateTimeoutMs / 1000}s") }
                    AgentState.log("${aiSettings.providerLabel} timed out after ${candidateTimeoutMs / 1000}s")
                    if (hasBackup) continue
                    throw TaskFailure(TaskResult.TIMEOUT, "${aiSettings.providerLabel} timed out on this phase.")
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    lastError = e
                    val saved = persistLearned(verifiedByModel = false)
                    val visionEscalation = e is VisionEscalationRequired
                    val msg = e.message.orEmpty().lowercase(java.util.Locale.ROOT)
                    val rateLimited = e is com.universal.agent.grok.GroqRateLimitException ||
                        msg.contains("quota") || msg.contains("rate limit") || msg.contains("429") ||
                        msg.contains("quota wait exceeds") || msg.contains("exceeds the time remaining") ||
                        msg.contains("request limit reached") || msg.contains("too many requests") ||
                        msg.contains("timeout") || msg.contains("timed out")
                    if (rateLimited) {
                        runDeprioritized.add(aiSettings.providerId)
                        val cooldownMs = if (msg.contains("tpd") || msg.contains("daily limit") || msg.contains("rpd")) {
                            30 * 60_000L
                        } else {
                            60_000L
                        }
                        providerCooldownUntil[aiSettings.providerId] = SystemClock.elapsedRealtime() + cooldownMs
                    }
                    if (rateLimited && saved != null && (!chunked || !hasBackup)) {
                        AgentState.log("${aiSettings.providerLabel} limit reached after action executed; saved workflow '${saved.name}' and continuing.")
                        delay(850)
                        stepSummary = "AI (${aiSettings.providerLabel}) -> Workflow saved: ${saved.name}"
                        break
                    }
                    if ((rateLimited || visionEscalation) && hasBackup) {
                        AgentState.log("${aiSettings.providerLabel} ${if (visionEscalation) "needs vision" else "limit reached"}, failing over to ${candidates[idx + 1].providerLabel}...")
                        continue
                    }
                    throw e
                }
            }
            return stepSummary ?: throw (lastError ?: IllegalStateException("No vision provider succeeded."))
        }
        var failedSteps = 0
        var lastStepError: Exception? = null
        var stepIdx = 0
        var replanCount = 0

        suspend fun tryReplan(failedStep: LightStep, reason: String): Boolean {
            if (workflow || replanCount >= 1 || originalCommand.isBlank() || !settings.hasSavedProviderKey) return false
            val lowerReason = reason.lowercase(java.util.Locale.ROOT)
            if (lowerReason.contains("quota") || lowerReason.contains("rate limit") || lowerReason.contains("429")) return false
            replanCount++
            val doneText = if (results.isEmpty()) "(none)" else results.joinToString("; ")
            val failedPreview = LightPlan.preview(failedStep)
            val androidVer = android.os.Build.VERSION.RELEASE.orEmpty()
            val deviceModel = "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}".trim()
            val launcherLabel = resolveDefaultLauncher(service)?.first.orEmpty()
            val localeTag = java.util.Locale.getDefault().toLanguageTag()
            val deviceCtx = deviceEnvironmentSummary(service)
            val diagnostics = liveReplanDiagnostics(service)
            val researchQuery = buildReplanResearchQuery(
                originalCommand = originalCommand,
                failedPreview = failedPreview,
                reason = reason,
                androidVersion = androidVer,
                launcherLabel = launcherLabel,
                localeTag = localeTag,
                deviceModel = deviceModel
            )
            AgentState.log("Step failed/blocked; researching alternative approach ($researchQuery)...")
            runCatching { android.util.Log.i("Orbit", "Replan research query: $researchQuery") }
            var researchSource = "empty"
            var research = ""
            if (RemotePlan.supportsNativeWebSearch(settings.providerId)) {
                val nativePrompt = buildNativeReplanResearchPrompt(
                    deviceSummary = deviceCtx,
                    originalCommand = originalCommand,
                    failedPreview = failedPreview,
                    reason = reason,
                    diagnostics = diagnostics
                )
                val nativeResult = withTimeoutOrNull(10_000L) {
                    RemotePlan().researchWithNativeSearch(settings, nativePrompt)
                }.orEmpty()
                if (nativeResult.isNotBlank()) {
                    run.requests++
                    settings.requests++
                    research = nativeResult.take(900)
                    researchSource = "native:${settings.providerId}"
                }
            }
            if (research.isBlank()) {
                research = withTimeoutOrNull(8_000L) {
                    runCatching { LocalWebLookup.lookup(researchQuery).content.take(900) }.getOrNull()
                }.orEmpty()
                researchSource = if (research.isNotBlank()) "fallback" else "empty"
            }
            run.event("replan_research", SystemClock.elapsedRealtime(), researchSource)
            val replanCtx = buildString {
                append("Failed/blocked step: ").append(failedPreview).append('\n')
                append("Reason: ").append(reason.take(300)).append('\n')
                append("Completed so far: ").append(doneText.take(300)).append('\n')
                if (diagnostics.isNotBlank()) {
                    append("Live device diagnostics:\n").append(diagnostics).append('\n')
                }
                if (research.isNotBlank()) {
                    append("Web research findings for this device/issue:\n").append(research)
                }
            }
            AgentState.log("Asking planner for an alternative plan using live context and research...")
            run.requests++
            settings.requests++
            val replanned = runCatching {
                RemotePlan().planHybrid(
                    settings,
                    originalCommand,
                    workflowStore.plannerSummary(),
                    deviceContext = deviceCtx,
                    replanContext = replanCtx
                )
            }.getOrNull() ?: return false
            val coalesced = RemotePlan.coalesceConsecutiveAiSteps(
                replanned,
                hasStoredMatch = { app, goal -> workflowStore.findMatch(null, app, goal) != null }
            )
            if (coalesced.isEmpty()) return false
            val msg = "Re-planning (${coalesced.size} steps via ${settings.providerLabel}): " +
                coalesced.joinToString(" -> ") { LightPlan.preview(it) }
            runCatching { android.util.Log.i("Orbit", msg) }
            AgentState.log(msg)
            run.event("replan", SystemClock.elapsedRealtime(), "${coalesced.size}")
            while (activePlan.size > stepIdx) activePlan.removeAt(activePlan.lastIndex)
            activePlan.addAll(coalesced)
            return true
        }

        while (stepIdx < activePlan.size) {
            val index = stepIdx
            val step = activePlan[stepIdx]
            currentCoroutineContext().ensureActive()
            if (!service.unlocked() || AgentController.accessSession.current.value != authorization ||
                AgentAccessibilityService.instance !== service) {
                throw TaskFailure(TaskResult.PERMISSION_REVOKED, "Your session or permissions changed. Remaining steps stopped.")
            }
            progress?.begin()
            if (activePlan.size > 1) AgentState.log("${index + 1}/${activePlan.size} • Running step")
            fun validateSession() {
                if (!service.unlocked() || AgentController.accessSession.current.value != authorization ||
                    AgentAccessibilityService.instance !== service) {
                    throw TaskFailure(TaskResult.PERMISSION_REVOKED, "Your session or permissions changed.")
                }
            }
            var stepFailed = false
            val summary = try { when (step) {
                is LightStep.Settings -> try {
                    local(step.section, executor, service, allowReuse = workflow)
                    if (!workflow) WorkflowRecording.verified(step.section)
                    run.event("settings", SystemClock.elapsedRealtime(), step.section)
                    LocalTaskPlanner.label(step.section) + " settings opened"
                } catch (e: CancellationException) {
                    throw e
                } catch (e: ActionDeclined) {
                    throw e
                } catch (e: Exception) {
                    if (e is TaskFailure && e.result == TaskResult.PERMISSION_REVOKED) throw e
                    if (tryReplan(step, e.message ?: "Settings step failed")) continue
                    if (activePlan.size <= 1) throw e
                    stepFailed = true
                    failedSteps++
                    lastStepError = e
                    runCatching { android.util.Log.w("Orbit", "Step ${index + 1}/${activePlan.size} Settings incomplete: ${e.message}") }
                    AgentState.log("Step ${index + 1}/${activePlan.size} incomplete (${e.message}); continuing remaining steps...")
                    "Incomplete: ${LightPlan.preview(step)}"
                }
                is LightStep.Phone -> try {
                    PhoneTask.run(step.action, executor, service).also {
                        run.event("phone", SystemClock.elapsedRealtime(), step.action.name)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: ActionDeclined) {
                    throw e
                } catch (e: Exception) {
                    if (e is TaskFailure && e.result == TaskResult.PERMISSION_REVOKED) throw e
                    if (tryReplan(step, e.message ?: "Phone step failed")) continue
                    if (activePlan.size <= 1) throw e
                    stepFailed = true
                    failedSteps++
                    lastStepError = e
                    AgentState.log("Step ${index + 1}/${activePlan.size} incomplete (${e.message}); continuing remaining steps...")
                    "Incomplete: ${LightPlan.preview(step)}"
                }
                is LightStep.Chrome -> try {
                    val scoped = AndroidToolExecutor(service, sessionId = authorization.sessionId, targetPackage = ChromeTask.PACKAGE)
                    ChromeTask.run(step.request, scoped, service).also {
                        run.event("chrome", SystemClock.elapsedRealtime(), step.request.action.name)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: ActionDeclined) {
                    throw e
                } catch (e: Exception) {
                    if (e is TaskFailure && e.result == TaskResult.PERMISSION_REVOKED) throw e
                    if (tryReplan(step, e.message ?: "Chrome unavailable")) continue
                    if (activePlan.size <= 1) throw e
                    stepFailed = true
                    failedSteps++
                    lastStepError = e
                    runCatching { android.util.Log.w("Orbit", "Step ${index + 1}/${activePlan.size} Chrome incomplete: ${e.message}") }
                    AgentState.log("Step ${index + 1}/${activePlan.size} incomplete (${e.message}); continuing remaining steps...")
                    "Incomplete: ${LightPlan.preview(step)}"
                }
                is LightStep.Utility -> {
                    check(!workflow && (activePlan.size == 1 || (index == activePlan.lastIndex && LightPlan.readThenVerifiedPage(activePlan))))
                    run.event("device", SystemClock.elapsedRealtime(), "everyday")
                    EverydayTaskRunner.run(step.task, service, executor, ::validateSession, priorReadings = results.toList())
                }
                is LightStep.Local -> {
                    run.event("device", SystemClock.elapsedRealtime(), step.action.name)
                    step.action.run(service, executor, ::validateSession).also {
                        if (step.action == LocalAction.SCREENSHOT) {
                            workflowStore.save(
                                com.universal.agent.storage.LearnedWorkflow(
                                    id = "",
                                    name = "Save screenshot",
                                    appPackage = "",
                                    appLabel = "Device",
                                    goalKey = "save screenshot",
                                    screenWidth = 0,
                                    screenHeight = 0,
                                    actions = listOf(com.universal.agent.storage.RecordedAction("local_screenshot", "{}"))
                                )
                            )
                        }
                    }
                }
                is LightStep.Web -> try {
                    val isDirectUrl = step.query.trim().let {
                        it.startsWith("http://", ignoreCase = true) || it.startsWith("https://", ignoreCase = true)
                    }
                    val nativeAnswer = if (!isDirectUrl && RemotePlan.supportsNativeWebSearch(settings.providerId)) {
                        run.requests++
                        settings.requests++
                        RemotePlan().researchWithNativeSearch(
                            settings,
                            "Search the web and answer concisely with exact facts: ${step.query}"
                        )
                    } else null
                    val summary = if (!nativeAnswer.isNullOrBlank()) {
                        val content = nativeAnswer.take(2_000)
                        run.event("web", SystemClock.elapsedRealtime(), "native:${settings.providerId}")
                        lastWebResult = content
                        stepMemory.add("- Web (${step.query}): ${content.take(300)}")
                        "Web (${step.query}):\n$content"
                    } else {
                        val webRes = LocalWebLookup.lookup(step.query)
                        run.event("web", SystemClock.elapsedRealtime(), step.query.take(40))
                        lastWebResult = webRes.content
                        stepMemory.add("- Web (${step.query}): ${webRes.content.take(300)}")
                        "Web (${step.query}):\n${webRes.content}"
                    }
                    AgentState.log(summary)
                    summary
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    if (tryReplan(step, e.message ?: "Web lookup failed")) continue
                    if (activePlan.size <= 1) throw e
                    stepFailed = true
                    failedSteps++
                    lastStepError = e
                    AgentState.log("Step ${index + 1}/${activePlan.size} incomplete (${e.message}); continuing remaining steps...")
                    "Incomplete: ${LightPlan.preview(step)}"
                }
                is LightStep.Shell -> try {
                    val resolvedCmd = if (step.command.contains("{{WEB_RESULT}}")) {
                        step.command.replace("{{WEB_RESULT}}", LocalWebLookup.shellSingleQuote(lastWebResult))
                    } else {
                        step.command
                    }
                    val autoApprove = authorization.mode == com.universal.agent.security.AgentAccessMode.FULL
                    if (!autoApprove && !service.approval.confirmInOrbit("Run shell command?", resolvedCmd)) {
                        throw ActionDeclined()
                    }
                    validateSession()
                    val res = LocalShellRunner.run(resolvedCmd)
                    run.event("shell", SystemClock.elapsedRealtime(), if (res.timedOut) "timeout" else "exit=${res.exitCode}")
                    val formatted = LocalShellRunner.formatSummary(step.command, res)
                    stepMemory.add("- Shell (${step.command}): ${res.output.trim().take(200)}")
                    if (res.timedOut || (res.exitCode != 0 && res.output.isBlank())) {
                        val reason = if (res.timedOut) "Shell command timed out: ${step.command}" else "Shell command failed with exit code ${res.exitCode}: ${step.command}"
                        if (tryReplan(step, reason)) continue
                        throw TaskFailure(if (res.timedOut) TaskResult.TIMEOUT else TaskResult.FAILED, reason)
                    }
                    AgentState.log(formatted)
                    formatted
                } catch (e: CancellationException) {
                    throw e
                } catch (e: ActionDeclined) {
                    throw e
                } catch (e: Exception) {
                    if (e is TaskFailure && e.result == TaskResult.PERMISSION_REVOKED) throw e
                    if (tryReplan(step, e.message ?: "Shell step failed")) continue
                    if (activePlan.size <= 1) throw e
                    stepFailed = true
                    failedSteps++
                    lastStepError = e
                    AgentState.log("Step ${index + 1}/${activePlan.size} incomplete (${e.message}); continuing remaining steps...")
                    "Incomplete: ${LightPlan.preview(step)}"
                }
                is LightStep.Workflow -> try {
                    runAiOrWorkflowStep(step.fallbackGoal ?: step.workflowId, step.app, step.workflowId, index)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: ActionDeclined) {
                    throw e
                } catch (e: Exception) {
                    if (e is TaskFailure && e.result == TaskResult.PERMISSION_REVOKED) throw e
                    if (tryReplan(step, e.message ?: "Workflow step failed")) continue
                    if (activePlan.size <= 1) throw e
                    stepFailed = true
                    failedSteps++
                    lastStepError = e
                    AgentState.log("Step ${index + 1}/${activePlan.size} incomplete (${e.message}); continuing remaining steps...")
                    "Incomplete: ${LightPlan.preview(step)}"
                }
                is LightStep.Ai -> try {
                    val aiOut = runAiOrWorkflowStep(step.goal, step.app, null, index, skipWorkflowReplay = step.skipWorkflowReplay)
                    if (looksLikeBlockerSummary(aiOut) && tryReplan(step, aiOut)) continue
                    aiOut
                } catch (e: CancellationException) {
                    throw e
                } catch (e: ActionDeclined) {
                    throw e
                } catch (e: Exception) {
                    if (e is TaskFailure && e.result == TaskResult.PERMISSION_REVOKED) throw e
                    if (tryReplan(step, e.message ?: "AI step failed")) continue
                    if (activePlan.size <= 1) throw e
                    stepFailed = true
                    failedSteps++
                    lastStepError = e
                    AgentState.log("Step ${index + 1}/${activePlan.size} incomplete (${e.message}); continuing remaining steps...")
                    "Incomplete: ${LightPlan.preview(step)}"
                }
            } } catch (missing: MenuUnavailable) {
                // Research can recover missing menus, never a rejected or already attempted change.
                if (workflow || activePlan.size != 1 || run.requests > 0) throw missing
                val localAction = (step as? LightStep.Local)?.action
                val target = if (localAction in setOf(LocalAction.BRIGHTNESS_UP, LocalAction.BRIGHTNESS_MAX, LocalAction.BRIGHTNESS_MIN)) "brightness" else missing.target
                if (!DeviceMenuPlan.supported(target)) throw missing
                run.event("menuResearch", SystemClock.elapsedRealtime(), target)
                DeviceMenuResearch(service, executor, authorization, run).locate(target)
                validateSession()
                when (localAction) {
                    LocalAction.FONT_OPEN, LocalAction.FONT_UP -> FontSizeTask.run(service, executor,
                        localAction == LocalAction.FONT_UP, ::validateSession, located = true)
                    LocalAction.BRIGHTNESS_UP, LocalAction.BRIGHTNESS_MAX, LocalAction.BRIGHTNESS_MIN -> BrightnessTask.raise(service, executor, ::validateSession, located = true, maximum = localAction == LocalAction.BRIGHTNESS_MAX, minimum = localAction == LocalAction.BRIGHTNESS_MIN)
                    LocalAction.KEYBOARD_UP, LocalAction.RING_UP -> throw TaskFailure(TaskResult.HUMAN_INTERVENTION_REQUIRED,
                        "Menu verified. No setting was changed.")
                    else -> DeviceMenuPlan.title(target) + " settings opened"
                }
            }
            if (!stepFailed) run.verifiedSteps++
            results.add(summary)
            progress?.complete(summary)
            stepIdx++
        }
        if (failedSteps > 0) {
            replayedWorkflowIds.distinct().forEach { workflowStore.markReplayFailure(it) }
            if (run.verifiedSteps > 0) {
                throw TaskFailure(TaskResult.PARTIAL_SUCCESS, "Completed ${run.verifiedSteps}/${activePlan.size} steps ($failedSteps incomplete). API requests: ${run.requests}")
            }
            throw lastStepError ?: TaskFailure(TaskResult.FAILED, "No steps completed.")
        }
        val finalInstallApp = WorkflowVerifier.extractRequestedInstallApp(originalCommand)
        val finalInstallRequired = finalInstallApp != null &&
            Regex("""(?i)\b(install|kur|yukle|y[uü]kle)\b""").containsMatchIn(originalCommand)
        if (finalInstallRequired) {
            val requiredApp = checkNotNull(finalInstallApp)
            val installedNow = runCatching {
                val pm = service.packageManager
                val intent = android.content.Intent(android.content.Intent.ACTION_MAIN)
                    .addCategory(android.content.Intent.CATEGORY_LAUNCHER)
                pm.queryIntentActivities(intent, 0).any { info ->
                    val label = info.loadLabel(pm).toString()
                    val appPkg = info.activityInfo.packageName
                    com.universal.agent.tools.AppNameMatcher.matches(requiredApp, label, appPkg)
                }
            }.getOrDefault(false)
            if (!installedNow) {
                replayedWorkflowIds.distinct().forEach { workflowStore.markReplayFailure(it) }
                throw TaskFailure(TaskResult.FAILED, "'$requiredApp' was not installed on this device.")
            }
        }
        replayedWorkflowIds.distinct().forEach { workflowStore.markReplaySuccess(it) }
        val label = if (workflow) "Workflow verified • ${activePlan.size}/${activePlan.size} steps" else results.joinToString("\n")
        AgentState.log("$label\n(API: ${run.requests})")
    }

    internal suspend fun local(section: String, executor: AndroidToolExecutor, service: AgentAccessibilityService, allowReuse: Boolean) {
        val packageHint = if (allowReuse) executor.settingsPackage(section) else null
        val observed = packageHint != null && service.unlocked() && service.foregroundPackage() == packageHint &&
            runCatching { LocalTaskPlanner.verify(section, packageHint, service.snapshot()) }.getOrDefault(false)
        if (!observed) {
            val result = executor.execute("open_settings", JSONObject().put("section", section))
            if (!result.optBoolean("ok")) throw MenuUnavailable(section, result.optString("error"))
            val chosen = result.getString("requestedSection")
            verifyLocalSection(chosen, result.getString("expectedPackage"), service)
            if (chosen != section) throw TaskFailure(TaskResult.PARTIAL_SUCCESS,
                "${LocalTaskPlanner.label(chosen)} settings verified. The workflow stopped because you changed the destination.")
        }
    }

    private suspend fun verifyLocalSection(section: String, expectedPackage: String, service: AgentAccessibilityService) {
        val verified = withTimeoutOrNull(8_000) {
            var matched = false
            while (!matched) {
                if (service.unlocked() && service.foregroundPackage() == expectedPackage) {
                    // No readable tree is a normal intermediate state during activity transitions.
                    // Two-pane tablet/Waydroid Settings may not show a single-pane "Settings" header.
                    val screen = runCatching { service.snapshot() }.getOrNull()
                    matched = section == "general" || (screen != null && LocalTaskPlanner.verify(section, expectedPackage, screen))
                }
                if (!matched) delay(200)
            }
            true
        }
        if (verified != true) throw MenuUnavailable(section, "Could not verify the ${LocalTaskPlanner.label(section)} settings page.")
    }
}
