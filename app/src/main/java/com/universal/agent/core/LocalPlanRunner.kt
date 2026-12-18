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
    // Only these deterministic facts may fall back after a transport/response failure.
    // A model's decision to clarify or stop never triggers fallback.
    private val readOnlyFallback = setOf(PhoneTask.Action.AUTO_ROTATE_STATUS,
        PhoneTask.Action.AUTO_BRIGHTNESS_STATUS, PhoneTask.Action.CHARGE_STATUS,
        PhoneTask.Action.RINGER_MODE_STATUS, PhoneTask.Action.SCREEN_TIMEOUT_STATUS, PhoneTask.Action.AUTO_CLOCK_STATUS,
        PhoneTask.Action.WIFI_LINK, PhoneTask.Action.ACTIVE_CONNECTION, PhoneTask.Action.DND_STATUS, PhoneTask.Action.STORAGE_FREE_PERCENT,
        PhoneTask.Action.DEVICE_MODEL, PhoneTask.Action.DEVICE_BRAND, PhoneTask.Action.ANDROID_RELEASE,
        PhoneTask.Action.ANDROID_PATCH_LEVEL)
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
        val disclosure = "Orbit will send your command $route to the " + settings.providerLabel + " API (${settings.model}).\n" +
            "This uses your quota. Your screen stays private. Do not send personal or confidential information.$backupDisclosure\n\n$command"
        if (!service.approval.confirmInOrbit("Send command text to AI?",disclosure)) throw ActionDeclined()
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
            val modelIntent = try {
                RemotePlan().groq(settings.readKey(), command, groqFirst && !localSteps.isNullOrEmpty(),
                    openRouter = settings.providerId == "openrouter", typhoon = settings.providerId == "typhoon",
                    zaiModel = settings.model.takeIf { settings.providerId == "zai" }, claude = settings.providerId == "claude", selectedModel = settings.model,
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
                        zaiModel = chosenModel.takeIf { alternate.providerId == "zai" }, selectedModel = chosenModel) {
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
                    zaiModel = selectedTextProvider.model.takeIf { selectedTextProvider.providerId == "zai" }, claude = selectedTextProvider.providerId == "claude", selectedModel = selectedTextProvider.model)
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
                is GroqDecision.Stop -> throw TaskFailure(TaskResult.HUMAN_INTERVENTION_REQUIRED,
                    "${decision.message} No action was taken on your phone.")
                is GroqDecision.Preview -> {
                    if (!service.approval.confirmInOrbit("Preview this step in Orbit?",checkNotNull(intent.previewLabel)))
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
        val summary = if (exactLocal) "Orbit will run this command on your phone only.\n${QuickTask.display(CommandCatalog.display(command))}"
            else plan.mapIndexed { i, step -> "${i+1}. ${LightPlan.preview(step)}" }.joinToString("\n")
        if (!service.approval.confirmInOrbit("Run these steps?",summary)) throw ActionDeclined()
        active()
        return plan
    }

    suspend fun runLightPlan(
        plan: List<LightStep>, service: AgentAccessibilityService, executor: AndroidToolExecutor,
        authorization: com.universal.agent.security.ActionAuthorization, run: TaskRun, workflow: Boolean
    ) {
        val results = mutableListOf<String>()
        val progress = if (plan.size > 1) LocalRunProgress(plan.size) else null
        run.localProgress = progress
        for ((index, step) in plan.withIndex()) {
            currentCoroutineContext().ensureActive()
            if (!service.unlocked() || AgentController.accessSession.current.value != authorization ||
                AgentAccessibilityService.instance !== service) {
                throw TaskFailure(TaskResult.PERMISSION_REVOKED, "Your session or permissions changed. Remaining steps stopped.")
            }
            progress?.begin()
            if (plan.size > 1) AgentState.log("${index + 1}/${plan.size} • Running step")
            fun validateSession() {
                if (!service.unlocked() || AgentController.accessSession.current.value != authorization ||
                    AgentAccessibilityService.instance !== service) {
                    throw TaskFailure(TaskResult.PERMISSION_REVOKED, "Your session or permissions changed.")
                }
            }
            val summary = try { when (step) {
                is LightStep.Settings -> {
                    local(step.section, executor, service, allowReuse = workflow)
                    if (!workflow) WorkflowRecording.verified(step.section)
                    run.event("settings", SystemClock.elapsedRealtime(), step.section)
                    LocalTaskPlanner.label(step.section) + " settings opened"
                }
                is LightStep.Phone -> PhoneTask.run(step.action, executor, service).also {
                    run.event("phone", SystemClock.elapsedRealtime(), step.action.name)
                }
                is LightStep.Chrome -> {
                    val scoped = AndroidToolExecutor(service, sessionId = authorization.sessionId, targetPackage = ChromeTask.PACKAGE)
                    ChromeTask.run(step.request, scoped, service).also {
                        run.event("chrome", SystemClock.elapsedRealtime(), step.request.action.name)
                    }
                }
                is LightStep.Utility -> {
                    check(!workflow && (plan.size == 1 || (index == plan.lastIndex && LightPlan.readThenVerifiedPage(plan))))
                    run.event("device", SystemClock.elapsedRealtime(), "everyday")
                    EverydayTaskRunner.run(step.task, service, executor, ::validateSession, priorReadings = results.toList())
                }
                is LightStep.Local -> {
                    check(plan.size == 1)
                    run.event("device", SystemClock.elapsedRealtime(), step.action.name)
                    step.action.run(service, executor, ::validateSession)
                }
            } } catch (missing: MenuUnavailable) {
                // Research can recover missing menus, never a rejected or already attempted change.
                if (workflow || plan.size != 1 || run.requests > 0) throw missing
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
            run.verifiedSteps++
            results.add(summary)
            progress?.complete(summary)
        }
        val label = if (workflow) "Workflow verified • ${plan.size}/${plan.size} steps" else results.joinToString(" • ")
        AgentState.log("$label • API requests: ${run.requests}")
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
                    val screen = runCatching { service.snapshot() }.getOrNull()
                    matched = screen != null && LocalTaskPlanner.verify(section, expectedPackage, screen)
                }
                if (!matched) delay(200)
            }
            true
        }
        if (verified != true) throw MenuUnavailable(section, "Could not verify the ${LocalTaskPlanner.label(section)} settings page.")
    }
}
