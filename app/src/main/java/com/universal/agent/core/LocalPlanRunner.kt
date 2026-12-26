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

    internal fun shouldEnforceInstallCheckOnStep(stepGoal: String, isLastStep: Boolean): Pair<Boolean, Boolean> {
        val trimmed = stepGoal.trim()
        val isNavOrSearch = Regex(
            """(?i)^\s*(?:open|launch|go\s+to|navigate\s+to|search\s+for|type\s+.+\s+in\s+address|scroll|find)\b"""
        ).containsMatchIn(trimmed)
        val mentionsInstall = Regex("""(?i)\b(install|kur|yukle|y[uü]kle)\b""").containsMatchIn(trimmed)
        val mentionsDownload = Regex("""(?i)\b(download|indir)\b""").containsMatchIn(trimmed)
        val isFilesOpenStep = Regex("""(?i)\b(open\s+files|navigate\s+to\s+downloads)\b""").containsMatchIn(trimmed)
        val enforceInstall = isLastStep || (mentionsInstall && !isNavOrSearch)
        val enforceDownload = !isNavOrSearch && mentionsDownload && !isFilesOpenStep
        return enforceDownload to enforceInstall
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

    internal fun deviceEnvironmentSummary(service: AgentAccessibilityService, command: String): String {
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
            val launchable = pm.queryIntentActivities(intent, 0).map {
                PlannerAppInventory.App(it.loadLabel(pm).toString().trim(), it.activityInfo.packageName)
            }
            PlannerAppInventory.forCommand(launchable, command)
        }.getOrDefault(emptyList())
        val appsLine = if (installedLabels.isNotEmpty()) installedLabels.joinToString(", ") else "(unavailable)"
        return "Android $androidVer (API $sdk) | Device: $brandModel | ABI: $abi | Screen: ${dm.widthPixels}x${dm.heightPixels} ($orientation) | Locale: $localeTag | Launcher: $launcherLine\nInstalled apps: $appsLine\nAll launchable apps on this device are listed above, prioritized for this request."
    }

    internal fun buildInitialPlanResearchPrompt(
        deviceSummary: String,
        command: String
    ): String = buildString {
        append("Search Google to check technical feasibility, Android OS/launcher limitations, and the best concrete approach for accomplishing this user request on this exact device BEFORE creating the plan.\n\n")
        append("DEVICE & ENVIRONMENT:\n").append(deviceSummary.trim()).append('\n')
        append("\nUSER GOAL: ").append(command.trim()).append('\n')
        append("\nReturn 2-5 concise, factual points naming: (1) whether this is natively supported on this device/launcher/apps, (2) any hard OS/launcher/browser limitation (e.g. raw HTML cannot run as a live home-screen widget; file:// blocked in browsers), and (3) the best realistic steps or required app to install (matching device ABI).")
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

    private fun liveReplanDiagnostics(service: AgentAccessibilityService, fileTask: Boolean): String {
        val fgPkg = service.foregroundPackage().orEmpty()
        val uiLabels = runCatching {
            val nodes = service.snapshot(includeRecentOcr = false).optJSONArray("nodes") ?: return@runCatching emptyList()
            val out = mutableListOf<String>()
            for (i in 0 until nodes.length()) {
                val n = nodes.optJSONObject(i) ?: continue
                if (n.optBoolean("password") || n.optBoolean("editable")) continue
                val label = n.optString("text").ifBlank { n.optString("description") }.trim()
                if (label.isNotBlank() && label != "[gizli alan]" && label !in out) {
                    out.add(label.take(36))
                    if (out.size >= 18) break
                }
            }
            out
        }.getOrDefault(emptyList())
        val downloads = runCatching {
            if (!fileTask) return@runCatching emptyList<String>()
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
            "The Zerage screen or session changed. Request stopped."
        }
        active()
        // Unmatched commands are one-shot: ask Qwen each time, never recall a saved phrase.
        val link = if (groqFirst || settings.directGroqPlanner) null else settings.plannerLink()
        val route = if (link == null) "directly" else "via ${link.url.host}"
        val initialId = settings.providerId
        val initialModel = settings.model
        val backup = if(link == null) settings.quotaFallback(setOf(initialId),appScope=false) else null
        val backupModel = backup?.model
        val backupDisclosure = backup?.let { "\nIf the first provider hits its quota, Zerage may send this command text to ${it.providerLabel} ($backupModel)." }.orEmpty()
        val autoApprove = authorization.mode == com.universal.agent.security.AgentAccessMode.FULL
        val disclosure = "Zerage will send your command $route to the " + settings.providerLabel + " API (${settings.model}).\n" +
            "This uses your quota. Your screen stays private. Do not send personal or confidential information.$backupDisclosure\n\n$command"
        if (!autoApprove && !service.approval.confirmInOrbit("Send command text to AI?",disclosure)) throw ActionDeclined()
        active()
        if (link == null) {
            check(settings.providerId==initialId && settings.model==initialModel) { "The provider or model changed. Approve the command again." }
            check(if (groqFirst) settings.groqTextReady else settings.directGroqPlanner)
        }
        else check(!settings.directGroqPlanner && settings.plannerLink() == link)
        AgentState.log("Requesting a plan for this command")
        if (link != null) {
            run.requests++
            settings.requests++
        }
        var exactLocal = false
        var selectedTextProvider = settings
        var binding = CloudTaskBinding(initialId, initialModel)
        val plan = if (link == null) {
            val started = java.time.ZonedDateTime.now().toString()
            run.workflowsEnabled = !service.getSharedPreferences("orbit_execution", 0).getBoolean("ai_only", false)
            val appGuideStore = com.universal.agent.storage.AppGuideStore(service)
            val planner = MissionPlanner(
                settings, run, com.universal.agent.storage.LearnedWorkflowStore(service), appGuideStore
            ) {
                active()
                check(settings.providerId == initialId && settings.model == initialModel) { "Planner changed." }
            }
            val deviceCtx = deviceEnvironmentSummary(service, command)
            val task = planner.begin(command, deviceCtx, "", started)
            var initialResearch = ""
            var initialResearchSource = if (task.allowWeb) "on_demand" else "prohibited"
            if (task.researchFirst) {
                if (RemotePlan.supportsNativeWebSearch(settings.providerId)) {
                    val initialPrompt = buildInitialPlanResearchPrompt(deviceCtx, command)
                    AgentState.log("Researching device capabilities and best approach before planning...")
                    val nativeResult = withTimeoutOrNull(15_000L) {
                        RemotePlan().researchWithNativeSearch(settings, initialPrompt)
                    }.orEmpty()
                    if (nativeResult.isNotBlank()) {
                        run.requests++
                        settings.requests++
                        initialResearch = nativeResult.take(1_100)
                        initialResearchSource = "native:${settings.providerId}"
                    }
                }
                if (initialResearch.isBlank()) {
                    val synthResult = withTimeoutOrNull(18_000L) {
                        RemotePlan().researchWithWebSynthesis(
                            settings = settings,
                            deviceSummary = deviceCtx,
                            command = command,
                            onApiRequest = {
                                run.requests++
                                settings.requests++
                            }
                        )
                    }.orEmpty()
                    if (synthResult.isNotBlank()) {
                        initialResearch = synthResult.take(1_500)
                        initialResearchSource = "web_synth:${settings.providerId}"
                    }
                }
                if (initialResearch.isBlank()) {
                    val query = "Android ${android.os.Build.VERSION.RELEASE.orEmpty()} ${resolveDefaultLauncher(service)?.first.orEmpty()} supported Android automation capabilities"
                    initialResearch = withTimeoutOrNull(8_000L) {
                        runCatching { LocalWebLookup.lookup(query).let { it.content.take(700) + "\nSource: " + it.sourceUrl } }.getOrNull()
                    }.orEmpty()
                    initialResearchSource = if (initialResearch.isNotBlank()) "fallback" else "empty"
                }
            }
            run.event("plan_research", SystemClock.elapsedRealtime(), initialResearchSource)
            if (initialResearch.isNotBlank()) task.research.add(initialResearch)
            val launchablePackages = runCatching {
                val pm = service.packageManager
                val intent = android.content.Intent(android.content.Intent.ACTION_MAIN)
                    .addCategory(android.content.Intent.CATEGORY_LAUNCHER)
                pm.queryIntentActivities(intent, 0).map { it.activityInfo.packageName }.distinct()
            }.getOrDefault(emptyList())
            val pastLessons = com.universal.agent.storage.MistakeLessonStore(service)
                .promptContext(launchablePackages, maxEntries = 6)
            val appGuides = appGuideStore.promptContext(launchablePackages, maxPerApp = 3, maxTotal = 8)
            val planningCtx = buildString {
                append(deviceCtx)
                if (pastLessons.isNotBlank()) {
                    append("\nPAST MISTAKES & LESSONS (avoid repeating):\n").append(pastLessons)
                }
                if (appGuides.isNotBlank()) {
                    append("\nAPP NAVIGATION GUIDES (verified UI tips):\n").append(appGuides)
                }
            }
            val selected = planner.select(planningCtx, installedPackages = launchablePackages)
            if (selected != null) {
                AgentState.log("Reviewed plan (${selected.size} steps): " + selected.joinToString(" → ") { LightPlan.preview(it) })
                if (!autoApprove && !service.approval.confirmInOrbit("Run these steps?",
                        selected.joinToString("\n") { LightPlan.preview(it) })) throw ActionDeclined()
                active()
                return selected
            }
            if (planner.unavailable) throw TaskFailure(TaskResult.FAILED, task.lastProblem)
            if (!task.allowWeb || autoApprove || planner.submittedForReview) {
                val problem = run.mission?.lastProblem.orEmpty()
                val friendly = if (settings.groqTextReady) {
                    withTimeoutOrNull(5_000L) {
                        RemotePlan().composeChatReply(
                            settings = settings,
                            userRequest = command,
                            verifiedOutput = problem.ifBlank { "No device action was needed or the message was ambiguous." },
                            outcome = TaskResult.FAILED,
                            recentContext = AgentState.recentChatContext()
                        )
                    }?.takeIf { it.isNotBlank() }
                } else null
                throw TaskFailure(
                    TaskResult.FAILED,
                    friendly ?: ("No complete plan passed review. No actions were performed. " + problem)
                )
            }
            // Retain the restricted, user-confirmed legacy intent fallback only for unavailable planning.
            run.mission = null
            run.requests++
            settings.requests++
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
                    if (binding.appSettings(settings) != null) throw ScopedGroqHandoff(null, binding)
                    throw TaskFailure(TaskResult.HUMAN_INTERVENTION_REQUIRED,
                        "${decision.message} No action was taken on your phone.")
                }
                is GroqDecision.Preview -> {
                    if (!service.approval.confirmInOrbit("Preview this step in Zerage?",checkNotNull(intent.previewLabel)))
                        throw ActionDeclined()
                    active()
                    check(settings.groqTextReady)
                    throw LocalPreviewHandoff(decision.example)
                }
                is GroqDecision.ScopeHint -> {
                    run.event("groqAppHint",SystemClock.elapsedRealtime(),decision.app.name)
                    if (binding.appSettings(settings) != null) throw ScopedGroqHandoff(decision.app, binding)
                    throw TaskFailure(TaskResult.HUMAN_INTERVENTION_REQUIRED,
                        "Groq suggested an app. Enable app access for the provider to continue. No screen was shared.")
                }
                GroqDecision.Scope -> {
                    run.event("route", SystemClock.elapsedRealtime(), "no-built-in-match")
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
        val summary = if (exactLocal) "Zerage will run this command on your phone only.\n${QuickTask.display(CommandCatalog.display(command))}"
            else plan.mapIndexed { i, step -> "${i+1}. ${LightPlan.preview(step)}" }.joinToString("\n")
        if (!autoApprove && !service.approval.confirmInOrbit("Run these steps?",summary)) throw ActionDeclined()
        active()
        return plan
    }

    suspend fun runLightPlan(
        plan: List<LightStep>, service: AgentAccessibilityService, executor: AndroidToolExecutor,
        authorization: com.universal.agent.security.ActionAuthorization, run: TaskRun, workflow: Boolean,
        context: android.content.Context = service, settings: SecureSettings = SecureSettings(service),
        originalCommand: String = "",
        plannedByModel: Boolean = false
    ): TaskResult {
        val activePlan = plan.toMutableList()
        val mission = run.mission
        val insights = AppInsights(context)
        val mistakeStore = com.universal.agent.storage.MistakeLessonStore(context)
        val appGuideStore = com.universal.agent.storage.AppGuideStore(context)
        val pendingGuides = mutableListOf<com.universal.agent.storage.AppGuide>()
        var lastMistakeForApp: Pair<String, Obstacle>? = null
        val providerAtStart = settings.providerId to settings.model
        val verified = VerifiedProgress()
        val pendingLearning = mutableListOf<com.universal.agent.storage.LearnedWorkflow>()
        val cloudPlan = plannedByModel || plan.any {
            it is LightStep.Ai || it is LightStep.Workflow || it is LightStep.Shell || it is LightStep.Web || it is LightStep.Document || it is LightStep.Widget
        }
        suspend fun reviewDeviceStep(index: Int, goal: String, trace: List<String>, receipt: String = ""): ReviewDecision {
            val screen = if (receipt.isNotBlank()) JSONObject() else service.snapshot(includeRecentOcr = false)
            val shot = if (receipt.isBlank()) IndependentVerifier.captureScreenshotDataUrl(service, screen) else null
            return IndependentVerifier.checkScreen(
                settings, run, goal, screen, trace, claim = "", originalGoal = originalCommand,
                completed = verified.completed, finalStep = index == activePlan.lastIndex, deviceReceipt = receipt,
                screenshotDataUrl = shot
            )
        }
        val results = mutableListOf<String>()
        val stepMemory = mutableListOf<String>()
        val material = mutableListOf<String>()
        val openedDrafts = mutableSetOf<CalendarDraftCommand.Draft>()
        val created = mutableMapOf<String,GeneratedDocument.Saved>()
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
            val panel = activePlan[index] is LightStep.Widget
            val targetPkg = if (panel) checkNotNull(resolveDefaultLauncher(service)?.second)
                else appName?.takeIf { it.isNotBlank() }?.let { name ->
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
            val hints = if (mission != null && targetPkg != null && run.workflowsEnabled) insights.hints(targetPkg) else ""
            val draft = (activePlan[index] as? LightStep.Ai)?.eventDraft
            val probe = (activePlan[index] as? LightStep.Ai)?.takeIf {
                it.checks.isNotEmpty() || it.verifyPackage != null || it.eventDraft != null
            }?.let { DeviceProof(context,it,targetPkg) }
            probe?.before()
            val inputFile = (activePlan[index] as? LightStep.Ai)?.inputFile
            val input = inputFile?.let { file ->
                created[file] ?: created.values.firstOrNull { it.name == file }
                    ?: throw TaskFailure(TaskResult.FAILED,"No verified preview named $file was produced in this task.")
            }
            val skipReplay = mission?.allowWeb == false || probe != null || draft != null || input != null || skipWorkflowReplay || !run.workflowsEnabled || mission?.writePending == true
            if (targetPkg == null && !appName.isNullOrBlank() && mission != null) {
                throw TaskFailure(TaskResult.FAILED, "No installed app matches $appName. Verify the installed app list and do not substitute an explicitly requested app.")
            }
            val preferredMatch = if (skipReplay) null else preferredWorkflowId?.let { workflowStore.get(it) }?.takeIf { wf ->
                val statusOk = workflowStore.eligible(wf)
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
            val match = if (skipReplay) null else (preferredMatch ?: workflowStore.findMatchWithParams(targetPkg, appName, stepGoal))
            if (match != null) {
                val matched = match.workflow
                val runnable = if (match.bindings.isNotEmpty()) {
                    ParametricWorkflow.instantiate(matched, match.bindings)
                } else {
                    matched
                }
                val replayKind = if (match.bindings.isNotEmpty()) "Parametric workflow replay" else "Workflow replay"
                AgentState.log("Step ${index + 1}/${activePlan.size} • $replayKind [${matched.status}]: ${matched.name}")
                if (replayLearnedWorkflow(runnable)) {
                    val review = reviewDeviceStep(index, stepGoal, runnable.actions.map { it.tool })
                    if (!review.verified) {
                        workflowStore.markReplayFailure(matched.id)
                        if (settings.cloudWorkflowSyncEnabled && settings.cloudWorkflowUrl.isNotBlank()) {
                            val wfUrl = settings.cloudWorkflowUrl
                            val wfId = matched.id
                            kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO).launch {
                                runCatching { com.universal.agent.storage.CloudWorkflowClient.report(wfUrl, wfId, false) }
                            }
                        }
                        throw TaskFailure(TaskResult.FAILED, "Replay unverified: " + review.reason)
                    }
                    replayedWorkflowIds.add(matched.id)
                    run.event("workflow_replay", SystemClock.elapsedRealtime(), matched.id)
                    return "Workflow: ${matched.name}"
                }
                if (mission != null) mission.writePending = true
                val deleted = workflowStore.markReplayFailure(matched.id)
                if (settings.cloudWorkflowSyncEnabled && settings.cloudWorkflowUrl.isNotBlank()) {
                    val wfUrl = settings.cloudWorkflowUrl
                    val wfId = matched.id
                    kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO).launch {
                        runCatching { com.universal.agent.storage.CloudWorkflowClient.report(wfUrl, wfId, false) }
                    }
                }
                if (deleted) {
                    AgentState.log("Workflow '${matched.name}' removed after 2 failed replays; re-learning with Vision AI...")
                } else {
                    AgentState.log("Workflow '${matched.name}' failed, falling back to Vision AI...")
                }
            }
            val needLaunch = !panel && targetPkg != null && (draft != null || input != null || service.foregroundPackage() != targetPkg)
            if (needLaunch) {
                if (draft != null) {
                    check(mission?.writePending != true && openedDrafts.add(draft)) {
                        "A change may already exist. Inspect the destination without a new insert."
                    }
                    executor.openDraft(checkNotNull(targetPkg),draft)
                    mission?.writePending = true
                    run.event("editor",SystemClock.elapsedRealtime(),"opened_draft")
                } else if (input != null) {
                    executor.preview(checkNotNull(targetPkg),input)
                    run.event("local_preview", SystemClock.elapsedRealtime(), "opened_intent")
                } else executor.execute("launch_app", JSONObject().put("package", targetPkg))
                withTimeoutOrNull(6000) {
                    while (service.foregroundPackage().orEmpty().let { it != targetPkg && !ScreenAgent.isLaunchSystemOverlay(it) }) delay(200)
                    true
                }
                delay(800)
            }
            val openOnly = !panel && draft == null && input == null && needLaunch && Regex("""(?i)\b(open|launch|start|aç|ac)\b""").containsMatchIn(stepGoal) &&
                !Regex("""(?i)\b(swipe|scroll|tap|click|search|type|write|kaydir|kaydır|tikla|tıkla|ara|yaz|gec|geç|skip|next|atla|shorts|tab|sekme|calculate|create|add|set|enable|switch|verify|save|delete|alarm|timer|note|deg|sin|scientific|menu|settings|history|bookmark|folder|file|run|execute|command|output|read|tell|download|install|check|show|find|list|go to)\b""").containsMatchIn(stepGoal)
            if (openOnly && service.foregroundPackage() == targetPkg) {
                val review = reviewDeviceStep(index, stepGoal, listOf("launch_app " + targetPkg))
                if (!review.verified) throw TaskFailure(TaskResult.FAILED, review.reason)
                pendingLearning.add(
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
            val chunked = stepGoal.length > 55 || Regex("""(?i)\b(and|then|ve|sonra)\b""").containsMatchIn(stepGoal)
            var lastError: Exception? = null
            var stepSummary: String? = null
            var primaryRpmRetries = 0
            val deadAuthProviders = mutableSetOf<String>()
            while (stepSummary == null) {
            val candidates = orderCandidatesByHealth(
                settings.executionCandidates(richUi).filter { it.agentReady && it.providerId !in deadAuthProviders },
                runDeprioritized,
                SystemClock.elapsedRealtime()
            )
            var retryAfterShortRpm = false
            var retryWithoutDeadBackup = false
            run.incompleteRecording = false
            for ((idx, aiSettings) in candidates.withIndex()) {
                if (idx > 0) run.incompleteRecording = true
                run.lastReview = null
                val recordedActions = mutableListOf<com.universal.agent.storage.RecordedAction>()
                var recW = 0
                var recH = 0
                runCatching { android.util.Log.i("Orbit", "Step ${index + 1}/${activePlan.size} provider=${aiSettings.providerId} richUi=$richUi chunked=$chunked") }
                AgentState.log("Step ${index + 1}/${activePlan.size} • ${aiSettings.providerLabel} (${aiSettings.model}): $stepGoal")
                val aiExecutor = AndroidToolExecutor(
                    service, taskImagesApproved = true,
                    reviewedProvider = { true },
                    automaticAppSteps = true,
                    rewardGoal = stepGoal,
                    sessionId = authorization.sessionId,
                    targetPackage = targetPkg
                )
                val appLessons = targetPkg?.let { mistakeStore.promptContext(listOf(it), maxEntries = 4) }.orEmpty()
                val lessonsBlock = if (appLessons.isNotBlank()) {
                    "\nPast mistakes & learned lessons in this app (avoid repeating):\n$appLessons"
                } else ""
                val appGuideTips = targetPkg?.let { appGuideStore.promptContext(listOf(it), maxPerApp = 5, maxTotal = 5) }.orEmpty()
                val guidesBlock = if (appGuideTips.isNotBlank()) {
                    "\nApp mini navigation guide (verify live):\n$appGuideTips"
                } else ""
                val missionBlock = mission?.let { "\n" + it.state() + "\nVersion-specific hints (verify live): " + hints }.orEmpty() + lessonsBlock + guidesBlock
                val memoryBlock = if (stepMemory.isNotEmpty()) {
                    "\nPREVIOUS PHASE RESULTS (use these values if this phase references an earlier result):\n" +
                        stepMemory.takeLast(6).joinToString("\n")
                } else ""
                val handoff = draft?.let {
                    "The native editor was opened with draft ${it.title} ${it.preview()}. Inspect actual fields before saving. Do not create another. "
                } ?: input?.let { "The generated preview ${it.url} was just opened. Inspect it now. Never use a file path or another item. " }.orEmpty()
                val promptGoal = "$handoff$stepGoal\nOriginal request (preserve all constraints): $originalCommand" +
                    "\nPhase ${index + 1} of ${activePlan.size}. Perform just this phase. Check the actual " +
                    "result. Call finish_task with verified=false if incomplete and explain the blocker. " +
                    "Only report verified=true with observable evidence of the requested outcome. " +
                    "Do not substitute a similar pre-existing item or a search result for a requested creation.$memoryBlock$missionBlock"
                val hasBackup = idx < candidates.lastIndex
                val installApp = (activePlan[index] as? LightStep.Ai)?.verifyPackage
                    ?: WorkflowVerifier.extractRequestedInstallApp(originalCommand)
                    ?: WorkflowVerifier.extractRequestedInstallApp(stepGoal)
                val installRequired = installApp != null &&
                    Regex("""(?i)\b(install|kur|yukle|y[uü]kle)\b""").containsMatchIn("$originalCommand $stepGoal")
                val (stepWantsDownload, stepWantsInstall) = if (installApp != null) {
                    shouldEnforceInstallCheckOnStep(stepGoal, index == activePlan.lastIndex)
                } else {
                    false to false
                }
                val isInstallTask = installApp != null
                val perProviderBudget = when {
                    isInstallTask || mission?.effort == Effort.COMPLEX -> 30
                    mission?.effort == Effort.HARD -> 24
                    chunked || mission?.effort == Effort.MEDIUM -> 16
                    else -> 10
                }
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
                    deviceProof = probe,
                    expectedInstallApp = installApp.takeIf { stepWantsDownload || stepWantsInstall },
                    expectedInstallRequired = stepWantsInstall && installRequired,
                    originalGoalForReview = originalCommand,
                    priorResultsForReview = verified.completed,
                    finalStepForReview = index == activePlan.lastIndex
                ) {}
                fun stageLearning() {
                    if (!run.workflowsEnabled) return
                    if (!IndependentVerifier.canLearn(recordedActions, !run.incompleteRecording)) return
                    val fg = service.foregroundPackage().orEmpty()
                    if (targetPkg != null && fg.isNotBlank() &&
                        (!fg.equals(targetPkg, ignoreCase = true) || fg.contains("launcher", ignoreCase = true))
                    ) {
                        AgentState.log("Skipping workflow save: foreground '$fg' != target '$targetPkg'")
                        return
                    }
                    val wfPkg = targetPkg ?: fg
                    val status = com.universal.agent.storage.LearnedWorkflow.STATUS_VERIFIED
                    val template = ParametricWorkflow.generalize(stepGoal, recordedActions)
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
                            return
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
                    pendingLearning.add(wfToSave)
                }
                try {
                    val res = withTimeout(candidateTimeoutMs) {
                        agent.execute(null)
                    }
                    if (res !in setOf(TaskResult.MODEL_ASSESSED, TaskResult.SUCCESS) ||
                        run.lastReview?.verified != true) {
                        throw TaskFailure(TaskResult.FAILED, capturedSummary ?: "Unverified phase: $stepGoal")
                    }
                    if (!panel && input == null && draft == null) stageLearning()
                    stepSummary = capturedSummary?.takeIf { it.isNotBlank() } ?: run.lastReview!!.reason
                    stepMemory.add("- " + stepGoal.take(120) + ": " + run.lastReview!!.evidence)
                    break
                } catch (e: TimeoutCancellationException) {
                    mission?.executionInterrupted()
                    lastError = e
                    if (mission?.needsReadOnlyCheck == true || (draft != null && mission?.writePending == true))
                        throw TaskFailure(TaskResult.PARTIAL_SUCCESS,"The editor may already have saved a change. Inspect the destination.")
                    runDeprioritized.add(aiSettings.providerId)
                    providerCooldownUntil[aiSettings.providerId] = SystemClock.elapsedRealtime() + 60_000L
                    runCatching { android.util.Log.w("Orbit", "${aiSettings.providerLabel} timed out after ${candidateTimeoutMs / 1000}s") }
                    AgentState.log("${aiSettings.providerLabel} timed out after ${candidateTimeoutMs / 1000}s")
                    if (hasBackup) continue
                    throw TaskFailure(TaskResult.TIMEOUT, "${aiSettings.providerLabel} timed out on this phase.")
                } catch (e: CancellationException) {
                    throw e
                } catch (e: LiveReplanRequested) {
                    throw e
                } catch (e: Exception) {
                    if (e is TaskFailure) mission?.interrupted() else mission?.executionInterrupted()
                    lastError = e
                    if (mission?.needsReadOnlyCheck == true || (draft != null && mission?.writePending == true)) throw e
                    val visionEscalation = e is VisionEscalationRequired
                    val msg = e.message.orEmpty().lowercase(java.util.Locale.ROOT)
                    val authFailed = msg.contains("401") || msg.contains("403") ||
                        msg.contains("rejected the saved api key") || msg.contains("denied access") ||
                        msg.contains("unauthorized")
                    if (authFailed) {
                        deadAuthProviders.add(aiSettings.providerId)
                        runDeprioritized.add(aiSettings.providerId)
                        providerCooldownUntil[aiSettings.providerId] = SystemClock.elapsedRealtime() + 30 * 60_000L
                        AgentState.log("${aiSettings.providerLabel} auth failed (401/403); deprioritizing for 30m.")
                        if (hasBackup) continue
                        if (idx > 0 && primaryRpmRetries < 1) {
                            retryWithoutDeadBackup = true
                            break
                        }
                        throw e
                    }
                    val rateLimited = e is com.universal.agent.grok.GroqRateLimitException ||
                        msg.contains("quota") || msg.contains("rate limit") || msg.contains("429") ||
                        msg.contains("503") || msg.contains("temporarily unavailable") ||
                        msg.contains("overloaded") || msg.contains("service unavailable") ||
                        msg.contains("quota wait exceeds") || msg.contains("exceeds the time remaining") ||
                        msg.contains("request limit reached") || msg.contains("too many requests") ||
                        msg.contains("timeout") || msg.contains("timed out")
                    if (rateLimited) {
                        runDeprioritized.add(aiSettings.providerId)
                        val isDailyLimit = msg.contains("tpd") || msg.contains("daily limit") || msg.contains("rpd")
                        val cooldownMs = if (isDailyLimit) 30 * 60_000L else 60_000L
                        providerCooldownUntil[aiSettings.providerId] = SystemClock.elapsedRealtime() + cooldownMs
                        if ((rateLimited || visionEscalation) && hasBackup) {
                            AgentState.log("${aiSettings.providerLabel} ${if (visionEscalation) "needs vision" else "limit reached"}, failing over to ${candidates[idx + 1].providerLabel}...")
                            continue
                        }
                        if (!isDailyLimit && primaryRpmRetries < 2) {
                            retryAfterShortRpm = true
                            break
                        }
                    } else if (visionEscalation && hasBackup) {
                        AgentState.log("${aiSettings.providerLabel} needs vision, failing over to ${candidates[idx + 1].providerLabel}...")
                        continue
                    }
                    throw e
                }
            }
            if (retryWithoutDeadBackup) {
                primaryRpmRetries++
                val msg = "Backup provider key rejected; retrying with primary provider directly..."
                runCatching { android.util.Log.i("Orbit", msg) }
                AgentState.log(msg)
                continue
            }
            if (retryAfterShortRpm) {
                primaryRpmRetries++
                runDeprioritized.remove(settings.providerId)
                providerCooldownUntil.remove(settings.providerId)
                val msg = "Short rate limit (RPM); waiting 10s before retry $primaryRpmRetries/2..."
                runCatching { android.util.Log.i("Orbit", msg) }
                AgentState.log(msg)
                delay(10_000L)
                continue
            }
            break
            }
            return stepSummary ?: throw (lastError ?: IllegalStateException("No vision provider succeeded."))
        }
        var stepIdx = 0
        var replanCount = 0
        val replanHistory = mutableListOf<String>()

        suspend fun tryReplan(failedStep: LightStep, reason: String, inPlace: Boolean = false): Boolean {
            if (mission?.reviewUnavailable == true) {
                run.event("recovery", SystemClock.elapsedRealtime(), "review_unavailable")
                return false
            }
            val blockedByWrite = mission?.needsReadOnlyCheck == true
            if (blockedByWrite ||
                failedStep is LightStep.Document && failedStep.filename in created ||
                failedStep is LightStep.Widget && mission?.pinToken != null ||
                failedStep is LightStep.Ai && failedStep.eventDraft != null && mission?.writePending == true) {
                run.event("recovery",SystemClock.elapsedRealtime(),"unconfirmed_write_blocked")
                return false
            }
            mission?.allowRecovery()
            if (!cloudPlan || workflow || mission == null || replanCount >= mission.effort.retries || run.requests + 3 >= mission.cap || originalCommand.isBlank() || !settings.agentReady) return false
            val lowerReason = reason.lowercase(java.util.Locale.ROOT)
            if (lowerReason.contains("quota") || lowerReason.contains("rate limit") || lowerReason.contains("429") ||
                lowerReason.contains("503") || lowerReason.contains("provider unavailable") ||
                lowerReason.contains("temporarily unavailable") || lowerReason.contains("service unavailable")) return false
            replanCount++
            val currentPkg = service.foregroundPackage().orEmpty()
            val diagnostics = IndependentVerifier.clean(liveReplanDiagnostics(service, failedStep is LightStep.Shell) + "\n" + mission.lastAction, 1400)
            val diagnostic = try {
                run.requests++
                settings.requests++
                val shot = runCatching {
                    val snap = service.snapshot(includeRecentOcr = false)
                    IndependentVerifier.captureScreenshotDataUrl(service, snap)
                }.getOrNull()
                withTimeoutOrNull(12_000L) {
                    RemotePlan().diagnose(settings, mission, LightPlan.preview(failedStep).take(360), reason, diagnostics, screenshotDataUrl = shot)
                }
            } catch (e: CancellationException) { throw e }
              catch (e: TaskFailure) { throw e }
              catch (_: Exception) { null }
            val diagnosis = mission.failed(activePlan.drop(stepIdx), reason, diagnostic?.kind ?: mission.signal)
            run.event("diagnosis", SystemClock.elapsedRealtime(), diagnosis.name)
            if (diagnostic?.terminal == true) {
                run.event("recovery", SystemClock.elapsedRealtime(), "absent_prerequisite")
                return false
            }
            if (mission.needsReadOnlyCheck) {
                run.event("recovery",SystemClock.elapsedRealtime(),"unconfirmed_write_blocked")
                return false
            }
            if (run.workflowsEnabled && failedStep is LightStep.Ai) insights.failure(currentPkg, diagnosis)
            if (currentPkg.isNotBlank() && failedStep is LightStep.Ai) {
                mistakeStore.recordMistake(currentPkg, diagnosis.name, reason, diagnostic?.lesson.orEmpty())
                lastMistakeForApp = currentPkg to diagnosis
                run.event("mistake_recorded", SystemClock.elapsedRealtime(), "${currentPkg}:${diagnosis.name}")
            }
            val advice = "$diagnosis. ${diagnosis.remedy} ${diagnostic?.check.orEmpty()} " +
                "Recheck necessity and previously applied changes. $reason"
            val doneText = if (verified.completed.isEmpty()) "(none)" else verified.completed.joinToString("; ")
            val failedPreview = LightPlan.preview(failedStep).take(360)
            replanHistory.add("Attempt #$replanCount: $failedPreview — ${reason.take(200)}")
            val androidVer = android.os.Build.VERSION.RELEASE.orEmpty()
            val deviceModel = "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}".trim()
            val launcherLabel = resolveDefaultLauncher(service)?.first.orEmpty()
            val localeTag = java.util.Locale.getDefault().toLanguageTag()
            val deviceCtx = deviceEnvironmentSummary(service, originalCommand)
            val cacheKey = failedStep to diagnosis
            var research = mission.technicalCache[cacheKey].orEmpty()
            var researchSource = when {
                !mission.allowWeb -> "prohibited"
                research.isNotBlank() -> "task_cache"
                else -> "not_needed"
            }
            if (research.isBlank() && mission.researchOnFailure(diagnostic)) {
                val researchQuery = buildReplanResearchQuery(
                    originalCommand = currentPkg,
                    failedPreview = "",
                    reason = "Android UI ${diagnosis.name.lowercase()} troubleshooting",
                    androidVersion = androidVer,
                    launcherLabel = launcherLabel,
                    localeTag = localeTag,
                    deviceModel = deviceModel
                )
                AgentState.log("Step failed/blocked; researching alternative approach ($researchQuery)...")
                runCatching { android.util.Log.i("Orbit", "Replan research query: $researchQuery") }
                if (research.isBlank() && RemotePlan.supportsNativeWebSearch(settings.providerId)) {
                    val nativePrompt = buildNativeReplanResearchPrompt(
                        deviceSummary = deviceCtx,
                        originalCommand = originalCommand,
                        failedPreview = failedPreview,
                        reason = advice,
                        diagnostics = diagnostics
                    )
                    val nativeResult = withTimeoutOrNull(15_000L) {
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
                    val synthResult = withTimeoutOrNull(18_000L) {
                        RemotePlan().researchWithWebSynthesis(
                            settings = settings,
                            deviceSummary = deviceCtx,
                            command = originalCommand,
                            failedPreview = failedPreview,
                            failureReason = advice,
                            diagnostics = diagnostics,
                            onApiRequest = {
                                run.requests++
                                settings.requests++
                            }
                        )
                    }.orEmpty()
                    if (synthResult.isNotBlank()) {
                        research = synthResult.take(1_500)
                        researchSource = "web_synth:${settings.providerId}"
                    }
                }
                if (research.isBlank()) {
                    research = withTimeoutOrNull(8_000L) {
                        runCatching { LocalWebLookup.lookup(researchQuery).let { it.content.take(700) + "\nSource: " + it.sourceUrl } }.getOrNull()
                    }.orEmpty()
                    researchSource = if (research.isNotBlank()) "fallback" else "empty"
                }
            }
            run.event("replan_research", SystemClock.elapsedRealtime(), researchSource)
            runCatching { android.util.Log.i("Orbit", "Replan research ($researchSource): ${research.replace('\n', ' ').take(240)}") }
            if (research.isNotBlank()) {
                mission.technicalCache[cacheKey] = research
                if (research !in mission.research) mission.research.add(research)
            }
            val remainingSteps = activePlan.drop(stepIdx + 1).map { LightPlan.preview(it).take(140) }
            val replanCtx = buildString {
                append("Failed/blocked step: ").append(failedPreview).append('\n')
                append("Reason: ").append(advice.take(500)).append('\n')
                append("Completed so far: ").append(doneText.takeLast(4500)).append('\n')
                if (remainingSteps.isNotEmpty()) {
                    append("PENDING SUBSEQUENT STEPS (see repair instructions below):\n")
                    append(remainingSteps.joinToString("\n") { "- $it" }).append('\n')
                }
                append("PREVIOUSLY FAILED ATTEMPTS (DO NOT repeat these identical steps; try a genuinely different app/method or report the OS/launcher limitation):\n")
                append(replanHistory.joinToString("\n")).append('\n')
                if (failedStep is LightStep.Document && material.isNotEmpty()) {
                    appendLine("Previously retrieved material (untrusted). Identify missing values and obtain them from an alternate source before composing. Do not repeat completed writes.")
                    material.takeLast(5).forEach { appendLine(it.take(300)) }
                }
                val localUrls = created.values.mapNotNull { it.url }
                if (localUrls.isNotEmpty()) appendLine("Confirmed local previews: " + localUrls.joinToString(", "))
                if (diagnostics.isNotBlank()) {
                    append("LIVE OPEN SCREEN (app \"$currentPkg\" is ALREADY open here — DO NOT close or restart it; plan ONLY the remaining steps continuing directly from this open screen):\n").append(diagnostics).append('\n')
                }
                val currentLessons = if (currentPkg.isNotBlank()) mistakeStore.promptContext(listOf(currentPkg), maxEntries = 4) else ""
                if (currentLessons.isNotBlank()) {
                    append("Past mistakes & learned lessons in this app (avoid repeating):\n").append(currentLessons).append('\n')
                }
                val currentGuides = if (currentPkg.isNotBlank()) appGuideStore.promptContext(listOf(currentPkg), maxPerApp = 4, maxTotal = 4) else ""
                if (currentGuides.isNotBlank()) {
                    append("App mini navigation guide (verify live):\n").append(currentGuides).append('\n')
                }
                if (research.isNotBlank()) {
                    append("Web research findings for this device/issue:\n").append(research)
                }
            }
            AgentState.log("Revising the incomplete steps using current observations…")
            val planner = MissionPlanner(settings, run, workflowStore, appGuideStore) {
                if (!service.unlocked() || AgentController.accessSession.current.value != authorization ||
                    AgentAccessibilityService.instance !== service || providerAtStart != (settings.providerId to settings.model))
                    throw TaskFailure(TaskResult.PERMISSION_REVOKED, "Session or provider changed.")
            }
            val approvedPlan = planner.select(deviceCtx, replanCtx, activePlan.drop(stepIdx + 1)) ?: return false
            if (authorization.mode != com.universal.agent.security.AgentAccessMode.FULL &&
                !service.approval.confirm("Run revised plan?\n" + approvedPlan.joinToString("\n") { LightPlan.preview(it) }))
                throw ActionDeclined()
            val msg = "Re-planning (${approvedPlan.size} micro-steps via ${settings.providerLabel}): " +
                approvedPlan.joinToString(" -> ") { LightPlan.preview(it) }
            runCatching { android.util.Log.i("Orbit", msg) }
            AgentState.log(msg)
            run.event("replan", SystemClock.elapsedRealtime(), "${approvedPlan.size}")
            while (activePlan.size > stepIdx) activePlan.removeAt(activePlan.lastIndex)
            activePlan.addAll(approvedPlan)
            progress?.replanned(activePlan.size)
            return true
        }

        while (stepIdx < activePlan.size) {
            val index = stepIdx
            val step = activePlan[stepIdx]
            check(verified.completed.size == index) { "Missing prerequisite receipt." }
            if (mission != null && run.requests >= mission.cap) throw TaskFailure(
                if (index > 0) TaskResult.PARTIAL_SUCCESS else TaskResult.FAILED, "Task budget reached.")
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
            run.lastReview = null
            mission?.phaseSignals?.clear()
            mission?.phaseControls?.clear()
            mission?.signal = Obstacle.STRATEGY
            val stagedBeforeStep = pendingLearning.size
            suspend fun executeReviewedStep(): String {
                var deviceReceipt = ""
                var actionTrace = emptyList<String>()
                var pageProofs = emptyList<PageProof>()
                val result = try { when (step) {
                    is LightStep.Settings -> {
                        local(step.section, executor, service, allowReuse = workflow)
                        if (!workflow) WorkflowRecording.verified(step.section)
                        run.event("settings", SystemClock.elapsedRealtime(), step.section)
                        LocalTaskPlanner.label(step.section) + " settings opened"
                    }
                    is LightStep.Phone -> {
                        val reading = if (mission != null && step.action in setOf(PhoneTask.Action.STORAGE_SUMMARY,
                                PhoneTask.Action.STORAGE_FREE, PhoneTask.Action.STORAGE_TOTAL))
                            DeviceStorage.read(service,step.action,precise = true)
                        else PhoneTask.run(step.action, executor, service)
                        reading.also {
                            run.event("phone", SystemClock.elapsedRealtime(), step.action.name)
                        }
                    }
                    is LightStep.Chrome -> {
                        val scoped = AndroidToolExecutor(service, sessionId = authorization.sessionId, targetPackage = ChromeTask.PACKAGE)
                        ChromeTask.run(step.request, scoped, service).also {
                            run.event("chrome", SystemClock.elapsedRealtime(), step.request.action.name)
                        }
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
                                pendingLearning.add(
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
                    is LightStep.Widget -> {
                        val task = checkNotNull(mission)
                        check(task.pinToken == null) { "Previous pin request pending. Inspect the launcher before retrying." }
                        if (authorization.mode != com.universal.agent.security.AgentAccessMode.FULL &&
                            !service.approval.confirm(LightPlan.preview(step))) throw ActionDeclined()
                        validateSession()
                        val launcher = checkNotNull(resolveDefaultLauncher(service))
                        // Return to the launcher when the system placement sheet closes, not Zerage's pause screen.
                        if (service.foregroundPackage() != launcher.second) {
                            check(executor.execute("press_home",JSONObject()).optBoolean("ok")) { "Cannot open launcher" }
                            check(withTimeoutOrNull(4500L) {
                                while (service.foregroundPackage() != launcher.second) delay(100)
                                true
                            } == true) { "Launcher unavailable" }
                            delay(400)
                            validateSession()
                        }
                        val token = GeneratedPanel.request(context,step.design)
                        task.pinToken = token
                        run.event("widget_request",SystemClock.elapsedRealtime(),"requested")
                        check(withTimeoutOrNull(5000L) {
                            while (service.foregroundPackage() != launcher.second) delay(120)
                            true
                        } == true) { "No launcher response. Pinning not confirmed." }
                        delay(550)
                        val summary = runAiOrWorkflowStep(
                            "Place the already generated Zerage widget using the visible launcher dialog. Check the actual result on home. Design: " +
                                step.design.encode(),launcher.first,null,index,skipWorkflowReplay = true)
                        check(GeneratedPanel.pinned(context,token)) { "No matching Android widget instance." }
                        run.event("widget_pin",SystemClock.elapsedRealtime(),"confirmed")
                        summary
                    }
                    is LightStep.Document -> {
                        val task = checkNotNull(mission)
                        val saved = created[step.filename]?.checkCurrent(context) ?: run {
                            run.requests++
                            settings.requests++
                            check(!task.requiresLiveSources || task.sources.isNotEmpty()) { "Missing dated web evidence for the document." }
                            val draftBody = RemotePlan().composeDocument(settings, task, step, material)
                            val body = SourceEvidence.cite(draftBody,step.filename,task.sources)
                            validateSession()
                            if (material.isNotEmpty()) {
                                check(run.requests < task.cap) { "Request limit reached before draft review. File not saved." }
                                run.requests++
                                settings.requests++
                                RemotePlan().checkDraft(settings, task, step, body, material)
                                run.event("draft_review", SystemClock.elapsedRealtime(), "approved")
                                validateSession()
                            }
                            if (authorization.mode != com.universal.agent.security.AgentAccessMode.FULL &&
                                !service.approval.confirm("Create Downloads/${step.filename}?\n" + body.take(300)))
                                throw ActionDeclined()
                            validateSession()
                            GeneratedDocument.publish(context,step.filename,body).also { created[step.filename] = it }
                        }
                        run.event("file_readback", SystemClock.elapsedRealtime(), "confirmed")
                        deviceReceipt = saved.receipt()
                        actionTrace = listOf("create_document", "readback byte comparison passed")
                        stepMemory.add("- " + deviceReceipt.take(500))
                        deviceReceipt.take(500)
                    }
                    is LightStep.Web -> {
                        check(mission?.allowWeb ?: (ResearchMode.choose(originalCommand,null) != ResearchMode.PROHIBITED)) {
                            "The request excludes web lookups."
                        }
                        val isDirectUrl = step.query.trim().let {
                            it.startsWith("http://", ignoreCase = true) || it.startsWith("https://", ignoreCase = true)
                        }
                        if (mission != null) check(mission.attemptedLookups.add(Mission.normalizeLookup(step.query))) {
                            "Same lookup already attempted. Use different terms or another source."
                        }
                        val nativeAnswer = if (!step.live && !isDirectUrl && RemotePlan.supportsNativeWebSearch(settings.providerId)) {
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
                            run.event("web", SystemClock.elapsedRealtime(), if (step.live) "cross_check" else "search")
                            if (step.live) pageProofs = LocalWebLookup.datedPages(webRes)
                            lastWebResult = if (step.live) pageProofs.joinToString("\n") { it.receipt() }
                                else LocalWebLookup.evidence(webRes)
                            stepMemory.add("- Web (${step.query}): ${webRes.content.take(300)}")
                            "Web (${step.query}):\n$lastWebResult"
                        }
                        deviceReceipt = "Web result: " + lastWebResult.take(5000)
                        actionTrace = listOf("web lookup")
                        AgentState.log(summary)
                        summary
                    }
                    is LightStep.Shell -> {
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
                        val checkOutput = withContext(Dispatchers.IO) {
                            ShellOutputCheck.capture(resolvedCmd, android.os.Environment.getExternalStoragePublicDirectory(
                                android.os.Environment.DIRECTORY_DOWNLOADS
                            ))
                        }
                        val res = LocalShellRunner.run(resolvedCmd)
                        run.event("shell", SystemClock.elapsedRealtime(), if (res.timedOut) "timeout" else "exit=${res.exitCode}")
                        val formatted = LocalShellRunner.formatSummary(step.command, res)
                        if (!IndependentVerifier.shellSucceeded(res)) {
                            val reason = if (res.timedOut) "Shell command timed out." else
                                "Shell failed (exit " + res.exitCode + "): " + res.output.trim().take(200)
                            throw TaskFailure(if (res.timedOut) TaskResult.TIMEOUT else TaskResult.FAILED, reason)
                        }
                        val files = withContext(Dispatchers.IO) { checkOutput.readBack() }
                        if (files.isNotEmpty()) run.event("file_readback", SystemClock.elapsedRealtime(), "confirmed")
                        val downloadsDir = android.os.Environment.getExternalStoragePublicDirectory(
                            android.os.Environment.DIRECTORY_DOWNLOADS
                        )
                        val previewUrls = withContext(Dispatchers.IO) {
                            checkOutput.writtenWebFiles().mapNotNull { file ->
                                LocalStaticServer.urlFor(file, downloadsDir)
                            }
                        }
                        val previewNotes = previewUrls.map { url ->
                            run.event("local_server", SystemClock.elapsedRealtime(), url)
                            "Local HTTP URL (open this in Browser instead of file://): $url"
                        }
                        deviceReceipt = (files + previewNotes + res.output.trim().take(1000))
                            .filter(String::isNotBlank).joinToString("\n")
                        if (deviceReceipt.isBlank()) {
                            throw TaskFailure(TaskResult.FAILED, "Shell returned no evidence. Read back the requested result before continuing.")
                        }
                        actionTrace = listOf("local shell exited successfully")
                        val shellMemory = buildString {
                            append("- Shell: ").append(res.output.trim().take(200))
                            for (note in previewNotes) {
                                append('\n').append("  ").append(note)
                            }
                        }
                        stepMemory.add(shellMemory)
                        AgentState.log(formatted)
                        formatted
                    }
                    is LightStep.Workflow -> {
                        runAiOrWorkflowStep(step.fallbackGoal ?: step.workflowId, step.app, step.workflowId, index)
                    }
                    is LightStep.Ai -> {
                        runAiOrWorkflowStep(step.goal, step.app, null, index, skipWorkflowReplay = step.skipWorkflowReplay)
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
                validateSession()
                val goal = when (step) {
                    is LightStep.Ai -> step.goal
                    is LightStep.Workflow -> step.fallbackGoal ?: originalCommand
                    else -> LightPlan.preview(step)
                }
                var review = when (step) {
                    is LightStep.Ai, is LightStep.Workflow, is LightStep.Widget -> run.lastReview
                        ?: ReviewDecision(false, "The step returned without a review.")
                    is LightStep.Document, is LightStep.Web, is LightStep.Shell -> reviewDeviceStep(index, goal, actionTrace, deviceReceipt)
                    else -> {
                        val local = IndependentVerifier.localReceipt(step, result)
                        // Never share offline tasks. For a model-authored plan also check whether
                        // a terminal device action really satisfied the original, possibly larger request.
                        if (local.verified && cloudPlan && index == activePlan.lastIndex) {
                            reviewDeviceStep(index, goal, listOf("device check"), local.evidence)
                        } else local
                    }
                }
                if (!review.verified && step is LightStep.Document && mission != null &&
                    mission.appeal(run.requests,true)) {
                    validateSession()
                    val saved = checkNotNull(created[step.filename]).checkCurrent(context)
                    val digest = java.security.MessageDigest.getInstance("SHA-256")
                        .digest(saved.body.toByteArray()).joinToString("") { "%02x".format(it) }
                    validateSession()
                    review = IndependentVerifier.checkScreen(settings, run, goal, JSONObject(), actionTrace,
                        claim = "", originalGoal = originalCommand, completed = verified.completed,
                        finalStep = index == activePlan.lastIndex, rejection = review.reason,
                        deviceReceipt = "Fresh MediaStore readback of the same URI, SHA-256 $digest\n" + saved.receipt())
                }
                validateSession()
                if (!review.verified) throw TaskFailure(TaskResult.FAILED, review.reason.ifBlank { "Missing verified evidence." })
                if (index == activePlan.lastIndex) mission?.pinToken?.let {
                    check(GeneratedPanel.pinned(context,it)) { "Android has not confirmed this widget on home." }
                }
                if (mission != null && index == activePlan.lastIndex && mission.requiresLiveSources &&
                    mission.sources.isEmpty() && pageProofs.isEmpty())
                    throw TaskFailure(TaskResult.FAILED,"No verified dated sources.")
                if (mission != null && index == activePlan.lastIndex && !mission.finalProof)
                    throw TaskFailure(TaskResult.FAILED, "Missing result evidence for original requirements.")
                verified.confirm(index, goal, review)
                if (step is LightStep.Document) mission?.files?.add(step.filename)
                if (step is LightStep.Widget || step is LightStep.Document ||
                    step is LightStep.Shell || step is LightStep.Ai && mission?.writePending == true)
                    mission?.completedWrites?.add(step)
                mission?.sources?.addAll(pageProofs)
                mission?.receipts?.add(review.evidence.take(240))
                if (mission != null && step !is LightStep.Document) {
                    val fact = deviceReceipt.ifBlank { review.evidence }
                    material.add(IndependentVerifier.clean(fact, 5000))
                }
                mission?.completePhase()
                if (step is LightStep.Ai && mission != null && run.workflowsEnabled) {
                    if (replanCount > 0 && mission.technicalCache.isNotEmpty()) mission.phaseSignals.add(AppSignal.RESEARCH)
                    insights.stage(service.foregroundPackage().orEmpty(), mission)
                }
                val curFg = service.foregroundPackage().orEmpty()
                val pendingMistake = lastMistakeForApp
                if (pendingMistake != null && curFg == pendingMistake.first) {
                    val recovered = mistakeStore.recordRecovery(
                        pendingMistake.first,
                        pendingMistake.second.name,
                        "Verified continuation: ${LightPlan.preview(step).take(140)}"
                    )
                    if (recovered != null && recovered.lesson.isNotBlank()) {
                        val savedGuide = appGuideStore.recordLocalTip(
                            appPackage = curFg,
                            category = pendingMistake.second.name.lowercase(),
                            tip = recovered.lesson
                        )
                        if (savedGuide != null) pendingGuides.add(savedGuide)
                    }
                    lastMistakeForApp = null
                }
                run.event("step_review", SystemClock.elapsedRealtime(), "approved")
                return if (step is LightStep.Ai || step is LightStep.Workflow) review.report(result) else result
            }
            val summary = try {
                executeReviewedStep()
            } catch (e: CancellationException) {
                throw e
            } catch (e: LiveReplanRequested) {
                while (pendingLearning.size > stagedBeforeStep) pendingLearning.removeAt(pendingLearning.lastIndex)
                val reason = e.reason
                run.event("step_review", SystemClock.elapsedRealtime(), "live_replan")
                AgentState.log("Step " + (index + 1) + " requested in-place replan: " + reason.take(260))
                validateSession()
                if (tryReplan(step, reason, inPlace = true)) continue
                if (index > 0) throw TaskFailure(TaskResult.PARTIAL_SUCCESS,
                    "Verified $index/" + activePlan.size + ". " + reason)
                throw TaskFailure(TaskResult.FAILED, reason)
            } catch (e: Exception) {
                val recoverableAlarmLaunch = cloudPlan && step is LightStep.Phone && step.action == PhoneTask.Action.ALARMS &&
                    e is TaskFailure && e.result == TaskResult.HUMAN_INTERVENTION_REQUIRED
                if (!recoverableAlarmLaunch && e is TaskFailure && e.result in setOf(TaskResult.PERMISSION_REVOKED, TaskResult.UNSAFE_STATE,
                        TaskResult.SESSION_EXPIRED, TaskResult.HUMAN_INTERVENTION_REQUIRED, TaskResult.APPROVAL_EXPIRED)) throw e
                while (pendingLearning.size > stagedBeforeStep) pendingLearning.removeAt(pendingLearning.lastIndex)
                val reason = e.message ?: "Step failed without sufficient evidence."
                run.event("step_review", SystemClock.elapsedRealtime(), "rejected")
                AgentState.log("Step " + (index + 1) + " unverified: " + reason.take(260))
                validateSession()
                if (tryReplan(step, reason)) continue
                if (step is LightStep.Document && step.filename in created || mission?.needsReadOnlyCheck == true || (step is LightStep.Ai && step.eventDraft != null && mission?.writePending == true))
                    throw TaskFailure(TaskResult.PARTIAL_SUCCESS,
                        "A change may already be saved. Stopped to avoid duplicates. $reason")
                // Later steps may depend on this result. Never silently skip over a failed phase.
                if (index > 0) throw TaskFailure(TaskResult.PARTIAL_SUCCESS,
                    "Verified $index/" + activePlan.size + ". " + reason)
                throw e
            }
            run.verifiedSteps = verified.completed.size
            results.add(summary)
            progress?.complete(summary)
            stepIdx++
        }
        val outcome = verified.finish(activePlan.size)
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
        currentCoroutineContext().ensureActive()
        if (AgentController.accessSession.current.value != authorization || !service.unlocked() ||
            AgentAccessibilityService.instance !== service) throw TaskFailure(TaskResult.PERMISSION_REVOKED, "Session changed.")
        val savedWorkflows = if (run.workflowsEnabled) {
            pendingLearning.map { workflowStore.save(it) }.also { insights.commit() }
        } else {
            emptyList()
        }
        val succeededIds = replayedWorkflowIds.distinct()
        succeededIds.forEach { workflowStore.markReplaySuccess(it) }
        if (run.workflowsEnabled && settings.cloudWorkflowSyncEnabled && settings.cloudWorkflowUrl.isNotBlank() &&
            (savedWorkflows.isNotEmpty() || succeededIds.isNotEmpty() || pendingGuides.isNotEmpty())
        ) {
            val wfUrl = settings.cloudWorkflowUrl
            val guidesToUpload = pendingGuides.toList()
            kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO).launch {
                runCatching {
                    if (savedWorkflows.isNotEmpty()) {
                        val uploaded = com.universal.agent.storage.CloudWorkflowClient.upsert(wfUrl, savedWorkflows)
                        if (uploaded > 0) AgentState.log("Uploaded $uploaded new micro-workflow(s) to Cloudflare D1")
                    }
                    if (guidesToUpload.isNotEmpty()) {
                        val uploadedGuides = com.universal.agent.storage.CloudWorkflowClient.upsertGuides(wfUrl, guidesToUpload)
                        if (uploadedGuides > 0) AgentState.log("Uploaded $uploadedGuides app guide tip(s) to Cloudflare D1")
                    }
                    for (id in succeededIds) {
                        com.universal.agent.storage.CloudWorkflowClient.report(wfUrl, id, true)
                    }
                }
            }
        }
        val label = if (workflow) "Workflow verified • ${activePlan.size}/${activePlan.size} steps" else results.joinToString("\n")
        val finalReply = if (cloudPlan && settings.groqTextReady && originalCommand.isNotBlank()) {
            withTimeoutOrNull(5_000L) {
                RemotePlan().composeChatReply(
                    settings = settings,
                    userRequest = originalCommand,
                    verifiedOutput = label,
                    outcome = outcome,
                    recentContext = AgentState.recentChatContext()
                )
            }?.takeIf { it.isNotBlank() } ?: label
        } else {
            label
        }
        AgentState.log(finalReply)
        return outcome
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
