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
                AgentState.log("Access mode changed to ${mode.label}")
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
        val reason = if (result == TaskResult.SESSION_EXPIRED) "Session ended" else "Task stopped"
        val summary = activeRun?.first?.interrupted(reason) ?: reason
        finishRun(result)
        AgentState.complete(result, summary)
        job?.cancel(); job = null; provider?.cancel(); provider = null
        com.universal.agent.vd.VirtualDisplayController.stopSession()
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
            preferTextObservation = !cloudFallback
        )
    }

    fun startWorkflow(context: Context, workflow: SettingsWorkflow) {
        start(context, workflow.name, cloud = false, workflow = workflow)
    }

    internal fun start(context: Context, command: String, cloud: Boolean, providerOverride: AiProvider? = null, taskImagesApproved:Boolean=false,
        requestLimit:Int=AgentLimits.DEFAULT_MODEL_REQUESTS,timeoutMillis:Long=AgentLimits.TIMEOUT_MS,preferTextObservation:Boolean=false,
        targetPackage:String?=null, workflow: SettingsWorkflow? = null, allowLocalRewards: Boolean = false,
        allowTextPlan: Boolean = false, groqFirst: Boolean = false, groqAppFallback: Boolean = false, onLocalPreview: ((String) -> Unit)? = null, onScopedGroqTask: ((ScopedGroqHandoff) -> Unit)? = null, appProvider: CloudTaskBinding? = null, directReviewedApp: Boolean = false, automaticAppSteps: Boolean = false, reuseTaskImages: Boolean = false, reviewedDeadline: Long? = null, shareLiveLayout: Boolean = false) {
        AgentState.attach(context)
        if (AgentState.running.value) return
        val service = AgentAccessibilityService.instance
        if (service == null) { AgentState.log("Enable the Zerage accessibility service first."); return }
        require(command.isNotBlank() && command.length <= 3000)
        val configuredSettings = SecureSettings(context)
        val settings = if (appProvider == null) configuredSettings else {
            if (!groqAppFallback || !cloud || targetPackage.isNullOrBlank() || providerOverride != null) return
            appProvider.appSettings(configuredSettings, fromPlanner = !directReviewedApp) ?: run {
                AgentState.log("The provider, model or permission changed. No app screen was shared.")
                return
            }
        }
        val (steps,localRewardRun,askPlanner,usesCloud,rejectList) = TaskRouter.resolve(
            command, targetPackage, workflow, allowLocalRewards, allowTextPlan, cloud,
            settings.cloudConsent && settings.billingConfirmed, settings.plannerReady,
            groqFirst = groqFirst
        )
        if (rejectList) { AgentState.log(LightPlan.rejectedListMessage); return }
        if (groqFirst && (!settings.groqTextReady ||
                cloud || targetPackage != null || workflow != null || allowLocalRewards)) {
            AgentState.log("Groq text interpretation is unavailable. The task did not start.")
            return
        }
        if (groqAppFallback && !directReviewedApp && (!usesCloud || !settings.directGroqAvailableForResearch ||
                !settings.groqTextReady || (!RemotePlan.eligible(command) && ScopedSearchCommand.parse(command) == null && ScopedAppChange.parse(command) == null && ScopedReversibleChange.parse(command) == null) || targetPackage.isNullOrBlank() ||
                localRewardRun || providerOverride != null)) {
            AgentState.log("Groq app access is unavailable. No app screen was shared.")
            return
        }
        if (usesCloud && providerOverride == null && (targetPackage.isNullOrBlank() || CloudPrivacy.blockedPackage(targetPackage))) {
            AgentState.log("Choose an eligible app for this cloud task.")
            return
        }
        if (usesCloud && (!settings.cloudConsent || !settings.billingConfirmed)) { AgentState.log("Confirm data sharing and quota use for this provider first."); return }
        val reviewedApp = ReviewedAppControl.admitsApprovedApp(command,targetPackage,appProvider!=null)
        val deadline = if (reviewedApp) reviewedDeadline ?: (SystemClock.elapsedRealtime()+
            timeoutMillis.coerceIn(1,AgentLimits.TIMEOUT_MS)) else null
        if (deadline != null && deadline <= SystemClock.elapsedRealtime()) {
            AgentState.log("The original task deadline passed. No new app was opened.")
            return
        }
        if (directReviewedApp && !reviewedApp) return

        AgentState.completion.value = null
        AgentState.history.value = emptyList()
        AgentState.running.value = true
        AgentState.lastCommand.value = command
        AgentState.recordUserMessage(command)
        AgentState.debugSchemaFailure.value="{}"
        AgentState.debugTaskEvidence.value="{}"
        val taskGeneration = ++generation
        val authorization = accessSession.current.value
        val providerStillApproved: (() -> Boolean)? = if (reviewedApp) ({
            ReviewedAppControl.sameAuthorization(authorization,accessSession.current.value) &&
                appProvider?.appSettings(configuredSettings, fromPlanner = !directReviewedApp) != null
        }) else null
        val sessionId = authorization.sessionId
        val run = TaskRun(sessionId, workflow?.id, if (askPlanner || groqFirst) "text-planner" else settings.model.takeIf { usesCloud }, SystemClock.elapsedRealtime(), System.currentTimeMillis())
        run.event("accessMode", SystemClock.elapsedRealtime(), authorization.mode.name)
        activeRun = run to TaskRunStore(context.applicationContext)
        val requestBudget = requestLimit.coerceIn(0, AgentLimits.MAX_STEPS * 2)
        job = scope.launch(run.network) {
            val taskDuration=minOf(maxOf(timeoutMillis, 300_000L).coerceIn(1,AgentLimits.TIMEOUT_MS),
                deadline?.let { (it-SystemClock.elapsedRealtime()).coerceAtLeast(1) } ?: Long.MAX_VALUE)
            val startedAt=SystemClock.elapsedRealtime()
            var outcome = TaskResult.FAILED
            var screenAgent: ScreenAgent? = null
            var preview: String? = null
            var scopedGroq: ScopedGroqHandoff? = null
            var reviewedSwitch: String? = null
            try {
                withTimeout(taskDuration) {
                    if (!service.showStop()) throw TaskFailure(TaskResult.HUMAN_INTERVENTION_REQUIRED,
                        "Zerage couldn't show the stop control. The task did not start. Try again after phone control reconnects.")
                    context.startForegroundService(Intent(context,TaskExecutionService::class.java))
                    if (configuredSettings.backgroundDisplayEnabled &&
                        com.universal.agent.vd.ShizukuBridge.state(context) == com.universal.agent.vd.ShizukuBridge.State.READY
                    ) {
                        val vdId = com.universal.agent.vd.VirtualDisplayController.startSession(context)
                        if (vdId > 0) AgentState.log("Background virtual display #$vdId active")
                    }
                    val route = when {
                        reviewedApp -> "Reviewed app control"
                        groqAppFallback -> "Groq app fallback"
                        localRewardRun -> "Local reward check"
                        groqFirst -> "Interpreting request"
                        askPlanner -> "Groq suggestion"
                        usesCloud -> settings.providerLabel
                        else -> "On device"
                    }
                    AgentState.log("Task started • $route • ${accessSession.current.value.mode.label}")
                    val executor = AndroidToolExecutor(
                        service, usesCloud,
                        reviewedProvider = providerStillApproved,
                        automaticAppSteps = reviewedApp && automaticAppSteps &&
                            authorization.mode != com.universal.agent.security.AgentAccessMode.HUMAN,
                        rewardGoal = command, sessionId = sessionId, targetPackage = targetPackage,
                        allowScopedSettingsNavigation = groqAppFallback && targetPackage == "com.android.settings",
                        approvedSearchText = (ScopedSearchCommand.parse(command)?.query ?: ScopedAppChange.parse(command)?.target.takeIf {targetPackage == ScopedAppChange.MESSAGES} ?: ScopedReversibleChange.parse(command)?.item).takeIf { groqAppFallback }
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
                                "Try “Check my battery level” or “Open accessibility settings”.")
                            error("I couldn't understand this request. Try “Open sound settings”.")
                        }
                        if (plan.singleOrNull() == LightStep.Local(LocalAction.SCREENSHOT) && service.agentInForeground()) {
                            LocalScreenshot.requireWindowCapture()
                            check((context as? android.app.Activity)?.moveTaskToBack(true) == true) {
                                "Couldn't return to the previous screen. No screenshot was saved."
                            }
                        }
                        outcome = LocalPlanRunner.runLightPlan(
                            plan, service, executor, authorization, run, workflow != null, context, settings,
                            originalCommand = command, plannedByModel = (askPlanner || groqFirst) && steps == null
                        )
                        return@withTimeout
                    }
                    val agent = ScreenAgent(
                        context, service, executor, settings, run, command, targetPackage, localRewardRun, usesCloud,
                        taskImagesApproved, preferTextObservation, requestBudget, startedAt, taskDuration,
                        groqAppFallback = groqAppFallback, reviewedProvider = providerStillApproved, reuseTaskImages = reuseTaskImages, shareLiveLayout = reviewedApp && shareLiveLayout
                    ) { provider = it }
                    screenAgent = agent
                    outcome = agent.execute(providerOverride)
                }
            } catch (handoff: ReviewedAppSwitch) {
                if (reviewedApp && deadline!=null) reviewedSwitch=handoff.target
                outcome=TaskResult.PARTIAL_SUCCESS
            } catch (handoff: LocalPreviewHandoff) {
                preview = handoff.example
                outcome = TaskResult.HUMAN_INTERVENTION_REQUIRED
                if (taskGeneration == generation) AgentState.log("Preview approved. Continue in Zerage.")
            } catch (handoff: ScopedGroqHandoff) {
                scopedGroq = handoff
                outcome = TaskResult.HUMAN_INTERVENTION_REQUIRED
                if (taskGeneration == generation) AgentState.log("App access needs separate approval. Your screen was not shared.")
            } catch (_: TimeoutCancellationException) {
                outcome = TaskResult.TIMEOUT
                if (taskGeneration == generation) AgentState.log(run.interrupted("Time ran out. Zerage stopped the task."))
            } catch (e: CancellationException) {
                outcome = if (e is ActionDeclined) TaskResult.HUMAN_INTERVENTION_REQUIRED else TaskResult.CANCELLED
                if (taskGeneration == generation) AgentState.log(run.interrupted(
                    if (e is ActionDeclined) "You declined the action. Remaining steps were skipped."
                    else "You stopped the task"
                ))
            } catch (e: Exception) {
                val explicit = (e as? TaskFailure)?.result
                outcome = resultAfterTaskFailure(explicit, run.verifiedSteps, run.localProgress != null)
                if (explicit == TaskResult.HUMAN_INTERVENTION_REQUIRED && outcome == TaskResult.PARTIAL_SUCCESS) {
                    run.event("localStepBlocked", SystemClock.elapsedRealtime(), explicit.name)
                }
                runCatching { android.util.Log.w("Orbit", "Task error ($outcome): ${e.message}") }
                if (taskGeneration == generation) AgentState.log(run.interrupted(e.message ?: "Task error"))
            } finally {
                screenAgent?.close(outcome)
                com.universal.agent.vd.VirtualDisplayController.stopSession()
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
                    scopedGroq?.let { handoff -> showScopedApprovalWhenReady(service, authorization, configuredSettings, handoff.binding, taskGeneration) { onScopedGroqTask?.invoke(handoff); Unit } }
                    reviewedSwitch?.let { next ->
                        scope.launch {
                            kotlinx.coroutines.yield()
                            if (taskGeneration==generation && !AgentState.running.value &&
                                providerStillApproved?.invoke()==true && AgentAccessibilityService.instance===service &&
                                service.unlocked() && service.foregroundPackage()==targetPackage) {
                                val remaining=ReviewedContinuationBudget.remaining(requestBudget,run.requests,
                                    checkNotNull(deadline),SystemClock.elapsedRealtime())
                                if (remaining==null) AgentState.log("The original task budget expired. No new app was opened.")
                                else start(context,command,cloud=true,targetPackage=next,groqAppFallback=true,appProvider=appProvider,
                                    directReviewedApp=directReviewedApp,reviewedDeadline=deadline,requestLimit=remaining.requests,
                                    timeoutMillis=remaining.millis)
                            }
                        }
                    }
                }
            }
        }
    }
    private fun showScopedApprovalWhenReady(service: AgentAccessibilityService,
        authorization: com.universal.agent.security.ActionAuthorization, settings: SecureSettings, binding: CloudTaskBinding,
        expectedGeneration: Long, show: (() -> Unit)?) {
        if (show == null) return
        scope.launch {
            withTimeoutOrNull(2500L) {
                while (generation == expectedGeneration && accessSession.current.value == authorization &&
                    AgentAccessibilityService.instance === service && binding.appSettings(settings) != null &&
                    settings.groqTextReady && service.unlocked()) {
                    if (service.agentInForeground()) {
                        show.invoke()
                        break
                    }
                    delay(90L)
                }
            }
        }
    }

    internal suspend fun local(section: String, executor: AndroidToolExecutor, service: AgentAccessibilityService, allowReuse: Boolean) =
        LocalPlanRunner.local(section, executor, service, allowReuse)

    fun taskNotification(context: Context): Notification {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("task", "Zerage task controls", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(context, 2, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(context, "task").setSmallIcon(R.drawable.ic_agent)
            .setContentIntent(open).setOngoing(true).apply {
                val runId = activeRun?.first?.runId
                if (runId != null) {
                    // Intent data, unlike extras, is part of PendingIntent identity.
                    val request = Intent(context, StopReceiver::class.java).setAction(STOP_TASK_ACTION).setData(stopTaskUri(runId))
                    val stop = PendingIntent.getBroadcast(context, 1, request, PendingIntent.FLAG_IMMUTABLE)
                    setContentTitle("Zerage is running")
                    setContentText("You can stop this task at any time")
                    addAction(Notification.Action.Builder(null, "Stop", stop).build())
                } else {
                    setContentTitle("Zerage")
                    setContentText("No task is running")
                }
            }.build()
    }
}
class StopReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = AgentController.stopFromNotification(intent)
}
