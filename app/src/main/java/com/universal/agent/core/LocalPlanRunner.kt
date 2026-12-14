package com.universal.agent.core

import android.os.SystemClock
import com.universal.agent.control.AgentAccessibilityService
import com.universal.agent.storage.SecureSettings
import com.universal.agent.storage.WorkflowRecording
import com.universal.agent.tools.AndroidToolExecutor
import kotlinx.coroutines.*
import org.json.JSONObject

internal class ScopedGroqHandoff : Exception()

internal object LocalPlanRunner {
    suspend fun remoteSuggestion(
        command: String, settings: SecureSettings, service: AgentAccessibilityService,
        authorization: com.universal.agent.security.ActionAuthorization, run: TaskRun,
        groqFirst: Boolean = false, localSteps: List<LightStep>? = null
    ): List<LightStep> {
        fun active() = check(service.unlocked() && AgentController.accessSession.current.value == authorization &&
            AgentAccessibilityService.instance === service && service.agentInForeground()) {
            "Orbit ekranı veya oturum değişti. İstek durduruldu."
        }
        active()
        val link = if (groqFirst || settings.directGroqPlanner) null else settings.plannerLink()
        val route = if (link == null) "doğrudan" else "${link.url.host} üzerinden"
        val disclosure = "Komut $route Groq API’ye (${RemotePlan.GROQ_MODEL}) gönderilecek.\n" +
            "Kotan kullanılır. Ekran paylaşılmaz. Kişisel veya gizli bilgi gönderme.\n\n$command"
        if (!service.approval.confirm(disclosure)) throw ActionDeclined()
        active()
        if (link == null) check(if (groqFirst) settings.directGroqAvailableForResearch else settings.directGroqPlanner)
        else check(!settings.directGroqPlanner && settings.plannerLink() == link)
        AgentState.log("Komut için adımlar isteniyor")
        run.requests++
        settings.requests++
        var exactLocal = false
        val plan = if (link == null) {
            val modelIntent = RemotePlan().groq(settings.readKey(), command, groqFirst && !localSteps.isNullOrEmpty())
            active()
            check(settings.directGroqAvailableForResearch)
            val intent = if (LocalAction.asksFontHelp(command)) GroqIntent.HELP_FONT else modelIntent
            when (val decision = intent.resolve(localSteps, groqFirst, command)) {
                is GroqDecision.Stop -> throw TaskFailure(TaskResult.HUMAN_INTERVENTION_REQUIRED,
                    "${decision.message} Telefonda bir işlem yapılmadı.")
                GroqDecision.Scope -> throw ScopedGroqHandoff()
                is GroqDecision.Device -> {
                    exactLocal = decision.exactLocal
                    decision.steps
                }
            }
        } else RemotePlan().request(link, command)
        if (plan.isEmpty()) return plan
        active()
        val summary = if (exactLocal) "Orbit bu komutu yalnızca telefonda uygulayacak:\n$command"
            else plan.mapIndexed { i, step -> "${i+1}. ${LightPlan.preview(step)}" }.joinToString("\n")
        if (!service.approval.confirm("Bu adımlar uygulansın mı?\n$summary")) throw ActionDeclined()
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
                throw TaskFailure(TaskResult.PERMISSION_REVOKED, "Oturum veya erişim değişti. Kalan adımlar durduruldu.")
            }
            progress?.begin()
            if (plan.size > 1) AgentState.log("${index + 1}/${plan.size} • Adım uygulanıyor")
            fun validateSession() {
                if (!service.unlocked() || AgentController.accessSession.current.value != authorization ||
                    AgentAccessibilityService.instance !== service) {
                    throw TaskFailure(TaskResult.PERMISSION_REVOKED, "Oturum veya erişim değişti.")
                }
            }
            val summary = try { when (step) {
                is LightStep.Settings -> {
                    local(step.section, executor, service, allowReuse = workflow)
                    if (!workflow) WorkflowRecording.verified(step.section)
                    run.event("settings", SystemClock.elapsedRealtime(), step.section)
                    LocalTaskPlanner.label(step.section) + " ayarları açıldı"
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
                is LightStep.Local -> {
                    check(plan.size == 1)
                    run.event("device", SystemClock.elapsedRealtime(), step.action.name)
                    step.action.run(service, executor, ::validateSession)
                }
            } } catch (missing: MenuUnavailable) {
                // Research can recover missing menus, never a rejected or already attempted change.
                if (workflow || plan.size != 1 || run.requests > 0) throw missing
                val localAction = (step as? LightStep.Local)?.action
                val target = if (localAction == LocalAction.BRIGHTNESS_UP) "brightness" else missing.target
                if (!DeviceMenuPlan.supported(target)) throw missing
                run.event("menuResearch", SystemClock.elapsedRealtime(), target)
                DeviceMenuResearch(service, executor, authorization, run).locate(target)
                validateSession()
                when (localAction) {
                    LocalAction.FONT_OPEN, LocalAction.FONT_UP -> FontSizeTask.run(service, executor,
                        localAction == LocalAction.FONT_UP, ::validateSession, located = true)
                    LocalAction.BRIGHTNESS_UP -> BrightnessTask.raise(service, executor, ::validateSession, located = true)
                    LocalAction.KEYBOARD_UP, LocalAction.RING_UP -> throw TaskFailure(TaskResult.HUMAN_INTERVENTION_REQUIRED,
                        "Menü doğrulandı. Değer değişikliği yapılmadı.")
                    else -> DeviceMenuPlan.title(target) + " ayarları açıldı"
                }
            }
            run.verifiedSteps++
            results.add(summary)
            progress?.complete(summary)
        }
        val label = if (workflow) "Akış doğrulandı • ${plan.size}/${plan.size} adım" else results.joinToString(" • ")
        AgentState.log("$label • API isteği: ${run.requests}")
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
                "${LocalTaskPlanner.label(chosen)} ayarları doğrulandı. Kullanıcı hedefi değiştirdiği için akış durdu.")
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
        if (verified != true) throw MenuUnavailable(section, "${LocalTaskPlanner.label(section)} ayarlar ekranı doğrulanamadı")
    }
}
