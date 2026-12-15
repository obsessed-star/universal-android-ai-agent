package com.universal.agent.core

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import java.util.UUID
import com.universal.agent.MainActivity
import com.universal.agent.R
import com.universal.agent.routine.DailyGoal
import com.universal.agent.control.AgentAccessibilityService
import com.universal.agent.grok.AiProvider
import com.universal.agent.storage.SecureSettings
import com.universal.agent.storage.WorkflowRecording
import com.universal.agent.storage.TaskRunStore
import com.universal.agent.security.AgentAccessMode
import com.universal.agent.security.CloudPrivacy
import com.universal.agent.security.AgentAccessSession
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import com.universal.agent.tools.AndroidToolExecutor
import kotlinx.coroutines.*

object AgentController {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var job: Job? = null
    private var provider: AiProvider? = null
    private var generation = 0L
    private var activeRun: Pair<TaskRun, TaskRunStore>? = null
    private const val STOP_TASK_ACTION = "com.universal.agent.action.STOP_TASK"
    private fun stopTaskUri(runId: UUID): Uri =
        Uri.Builder().scheme("orbit").authority("task").appendPath(runId.toString()).appendPath("stop").build()

    private const val MLBB_PACKAGE = "com.mobile.legends"
    internal val accessSession = AgentAccessSession()
    val accessMode = accessSession.current.map { it.mode }.stateIn(scope, SharingStarted.Eagerly, AgentAccessMode.DEFAULT)

    fun changeAccessMode(mode: AgentAccessMode) {
        if (accessSession.changeMode(mode)) {
            if (AgentState.running.value) {
                AgentAccessibilityService.instance?.approval?.cancel()
                activeRun?.first?.event("accessMode", SystemClock.elapsedRealtime(), mode.name)
                AgentState.log("Yeni erişim modu: ${mode.label}")
            }
        }
    }

    fun endAccessSession() {
        WorkflowRecording.clear()
        accessSession.end()
        if (AgentState.running.value) stop(TaskResult.SESSION_EXPIRED)
    }

    fun stop() = stop(TaskResult.CANCELLED)

    internal fun stopFromNotification(intent: Intent) {
        val runId = activeRun?.first?.runId ?: return
        if (intent.action != STOP_TASK_ACTION || intent.data != stopTaskUri(runId)) return
        stop()
    }

    private fun stop(result: TaskResult) {
        if (!AgentState.running.value || activeRun == null) return
        generation++
        val reason = if (result == TaskResult.SESSION_EXPIRED) "Oturum kapandı" else "Görev durduruldu"
        val summary = activeRun?.first?.interrupted(reason) ?: reason
        finishRun(result)
        AgentState.complete(result, summary)
        job?.cancel(); job = null; provider?.cancel(); provider = null
        AgentAccessibilityService.instance?.approval?.cancel()
        AgentAccessibilityService.instance?.hideStop()
        AgentState.running.value = false
        TaskExecutionService.stopWhenIdle()
        AgentAccessibilityService.instance?.getSystemService(NotificationManager::class.java)?.cancel(42)
        AgentState.log(summary)
    }
    private fun finishRun(result: TaskResult) {
        val (run, store) = activeRun ?: return
        activeRun = null
        runCatching { store.add(run.report(result, SystemClock.elapsedRealtime())) }
    }

    fun startDailyRewards(context: Context, cloudFallback: Boolean = false) =
        startRewardCollection(context, MLBB_PACKAGE, cloudFallback)

    internal fun startRewardCollection(context: Context, targetPackage: String, cloudFallback: Boolean) {
        val goal = if (targetPackage == MLBB_PACKAGE) DailyGoal.text
            else "Tüm günlük görev ödüllerini topla. Ücretsiz elmaslar dahil kazanılmış ödülleri al. Elmas harcama veya gerçek parayla satın alma."
        start(
            context, goal,
            cloud = cloudFallback, targetPackage = targetPackage, allowLocalRewards = true,
            preferTextObservation = !cloudFallback || !SecureSettings(context).automaticTaskImages
        )
    }

    fun startWorkflow(context: Context, workflow: SettingsWorkflow) {
        start(context, workflow.name, cloud = false, workflow = workflow)
    }

    fun start(context: Context, command: String, cloud: Boolean, providerOverride: AiProvider? = null, taskImagesApproved:Boolean=false,
        requestLimit:Int=AgentLimits.DEFAULT_MODEL_REQUESTS,timeoutMillis:Long=AgentLimits.TIMEOUT_MS,preferTextObservation:Boolean=false,
        targetPackage:String?=null, workflow: SettingsWorkflow? = null, allowLocalRewards: Boolean = false,
        allowTextPlan: Boolean = false, groqFirst: Boolean = false, onLocalPreview: ((String) -> Unit)? = null, onScopedGroqTask: (() -> Unit)? = null) {
        AgentState.attach(context)
        if (AgentState.running.value) return
        val service = AgentAccessibilityService.instance
        if (service == null) { AgentState.log("Önce erişilebilirlik servisini açın"); return }
        require(command.isNotBlank() && command.length <= 3000)
        val settings = SecureSettings(context)
        val (steps,localRewardRun,askPlanner,usesCloud,rejectList) = TaskRouter.resolve(
            command, targetPackage, workflow, allowLocalRewards, allowTextPlan, cloud,
            settings.cloudConsent && settings.billingConfirmed, settings.plannerReady
        )
        if (rejectList) { AgentState.log(LightPlan.rejectedListMessage); return }
        if (groqFirst && (!settings.groqTextReady || !RemotePlan.eligible(command) ||
                cloud || targetPackage != null || workflow != null || allowLocalRewards)) {
            AgentState.log("Groq metin yorumu kullanılamıyor. Görev başlatılmadı.")
            return
        }
        if (usesCloud && providerOverride == null && (targetPackage.isNullOrBlank() || CloudPrivacy.blockedPackage(targetPackage))) {
            AgentState.log("Bulut görevi için izin verilebilir bir uygulama seçin")
            return
        }
        if (usesCloud && (!settings.cloudConsent || !settings.billingConfirmed)) { AgentState.log("Seçilen sağlayıcı için veri aktarımı ve kota koşullarını önce onaylayın"); return }
        AgentState.completion.value = null
        AgentState.running.value = true
        AgentState.lastCommand.value=command
        AgentState.debugSchemaFailure.value="{}"
        AgentState.debugTaskEvidence.value="{}"
        val taskGeneration = ++generation
        val authorization = accessSession.current.value
        val sessionId = authorization.sessionId
        val run = TaskRun(sessionId, workflow?.id, if (askPlanner || groqFirst) "text-planner" else settings.model.takeIf { usesCloud }, SystemClock.elapsedRealtime(), System.currentTimeMillis())
        run.event("accessMode", SystemClock.elapsedRealtime(), authorization.mode.name)
        activeRun = run to TaskRunStore(context.applicationContext)
        val requestBudget = requestLimit.coerceIn(0, AgentLimits.MAX_STEPS * 2)
        service.showStop()
        job = scope.launch {
            val taskDuration=timeoutMillis.coerceIn(1,AgentLimits.TIMEOUT_MS)
            val startedAt=SystemClock.elapsedRealtime()
            var outcome = TaskResult.FAILED
            var screenAgent: ScreenAgent? = null
            var preview: String? = null
            var wantsScopedGroq = false
            try {
                withTimeout(taskDuration) {
                    context.startForegroundService(Intent(context,TaskExecutionService::class.java))
                    val route = when {
                        localRewardRun -> "Yerel ödül kontrolü"
                        groqFirst -> "Komut yorumlama"
                        askPlanner -> "Groq komut önerisi"
                        usesCloud -> settings.providerLabel
                        else -> "Telefonda"
                    }
                    AgentState.log("Görev başlatıldı • $route • ${accessSession.current.value.mode.label}")
                    val executor = AndroidToolExecutor(
                        service, usesCloud && settings.imageConsent && (taskImagesApproved || settings.automaticTaskImages),
                        rewardGoal = command, sessionId = sessionId, targetPackage = targetPackage
                    )
                    if (steps != null || (!localRewardRun && !cloud)) {
                        val plan = if (groqFirst && steps == null) {
                            LocalPlanRunner.remoteSuggestion(command, settings, service, authorization, run, groqFirst = true, localSteps = steps)
                        } else steps ?: if (askPlanner) {
                            LocalPlanRunner.remoteSuggestion(command, settings, service, authorization, run)
                        } else emptyList()
                        if (plan.isEmpty()) {
                            run.event("route", SystemClock.elapsedRealtime(), "unsupported")
                            if (askPlanner) throw TaskFailure(TaskResult.HUMAN_INTERVENTION_REQUIRED,
                                "Ne yapmak istediğinden emin olamadım. Örneğin “Pil yüzdesi kaç?” veya “Erişilebilirlik ayarlarını aç” diye yazabilirsin.")
                            error("Bu isteği anlayamadım. Örneğin “Wi-Fi açık mı?” veya “Ses ayarlarını aç” yazabilirsin.")
                        }
                        if (plan.singleOrNull() == LightStep.Local(LocalAction.SCREENSHOT) && service.agentInForeground()) {
                            LocalScreenshot.requireWindowCapture()
                            check((context as? android.app.Activity)?.moveTaskToBack(true) == true) {
                                "Önceki ekran açılamadı. Görüntü kaydedilmedi."
                            }
                        }
                        LocalPlanRunner.runLightPlan(plan, service, executor, authorization, run, workflow != null)
                        if (groqFirst && steps == null && run.requests == 1 && run.verifiedSteps == 1 &&
                            settings.groqTextReady && taskGeneration == generation && accessSession.current.value == authorization) {
                            currentCoroutineContext().ensureActive()
                            VerifiedPhrases.fact(command, plan)?.let {
                                runCatching { VerifiedPhrases.remember(service, command, it.name) }
                            }
                        }
                        outcome = TaskResult.SUCCESS
                        return@withTimeout
                    }
                    val agent = ScreenAgent(
                        context, service, executor, settings, run, command, targetPackage, localRewardRun, usesCloud,
                        taskImagesApproved, preferTextObservation, requestBudget, startedAt, taskDuration
                    ) { provider = it }
                    screenAgent = agent
                    outcome = agent.execute(providerOverride)
                }
            } catch (handoff: LocalPreviewHandoff) {
                preview = handoff.example
                outcome = TaskResult.HUMAN_INTERVENTION_REQUIRED
                if (taskGeneration == generation) AgentState.log("Önizleme için onay alındı. İşlem kullanıcıda.")
            } catch (_: ScopedGroqHandoff) {
                wantsScopedGroq = true
                outcome = TaskResult.HUMAN_INTERVENTION_REQUIRED
                if (taskGeneration == generation) AgentState.log("Uygulama erişimi için ayrı onay gerekiyor. Ekran paylaşılmadı.")
            } catch (_: TimeoutCancellationException) {
                outcome = TaskResult.TIMEOUT
                if (taskGeneration == generation) AgentState.log(run.interrupted("Görev süresi doldu; güvenli şekilde durduruldu"))
            } catch (e: CancellationException) {
                outcome = if (e is ActionDeclined) TaskResult.HUMAN_INTERVENTION_REQUIRED else TaskResult.CANCELLED
                if (taskGeneration == generation) AgentState.log(run.interrupted(
                    if (e is ActionDeclined) "İşlem onaylanmadı; kalan adımlar çalıştırılmadı."
                    else "Görev kullanıcı tarafından durduruldu"
                ))
            } catch (e: Exception) {
                val explicit = (e as? TaskFailure)?.result
                outcome = resultAfterTaskFailure(explicit, run.verifiedSteps, run.localProgress != null)
                if (explicit == TaskResult.HUMAN_INTERVENTION_REQUIRED && outcome == TaskResult.PARTIAL_SUCCESS) {
                    run.event("localStepBlocked", SystemClock.elapsedRealtime(), explicit.name)
                }
                if (taskGeneration == generation) AgentState.log(run.interrupted(e.message ?: "Görev hatası"))
            } finally {
                screenAgent?.close(outcome)
                if (taskGeneration == generation) {
                    finishRun(outcome)
                    AgentState.complete(outcome)
                    provider?.cancel()
                    provider = null
                    service.approval.cancel()
                    service.hideStop()
                    AgentState.running.value = false
                    TaskExecutionService.stopWhenIdle()
                    AgentState.persist()
                    service.getSystemService(NotificationManager::class.java).cancel(42)
                    preview?.let { example ->
                        if (service.unlocked() && service.agentInForeground() && AgentAccessibilityService.instance === service &&
                            accessSession.current.value == authorization && settings.groqTextReady) onLocalPreview?.invoke(example)
                    }
                    if (wantsScopedGroq && service.agentInForeground() &&
                        accessSession.current.value == authorization && settings.directGroqAvailableForResearch) {
                        onScopedGroqTask?.invoke()
                    }
                }
            }
        }
    }
    internal suspend fun local(section: String, executor: AndroidToolExecutor, service: AgentAccessibilityService, allowReuse: Boolean) =
        LocalPlanRunner.local(section, executor, service, allowReuse)

    fun taskNotification(context: Context): Notification {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("task", "Ajan görev kontrolü", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(context, 2, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(context, "task").setSmallIcon(R.drawable.ic_agent)
            .setContentIntent(open).setOngoing(true).apply {
                val runId = activeRun?.first?.runId
                if (runId != null) {
                    // Intent data, unlike extras, is part of PendingIntent identity.
                    val request = Intent(context, StopReceiver::class.java).setAction(STOP_TASK_ACTION).setData(stopTaskUri(runId))
                    val stop = PendingIntent.getBroadcast(context, 1, request, PendingIntent.FLAG_IMMUTABLE)
                    setContentTitle("Orbit çalışıyor")
                    setContentText("Görevi istediğiniz an durdurun")
                    addAction(Notification.Action.Builder(null, "Durdur", stop).build())
                } else {
                    setContentTitle("Orbit")
                    setContentText("Şu anda çalışan görev yok")
                }
            }.build()
    }
}
class StopReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = AgentController.stopFromNotification(intent)
}
