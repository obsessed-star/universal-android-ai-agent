package com.universal.agent.core

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import com.universal.agent.MainActivity
import com.universal.agent.R
import com.universal.agent.control.AgentAccessibilityService
import com.universal.agent.control.DailySurprisePixels
import com.universal.agent.grok.AiProvider
import com.universal.agent.grok.ProviderFactory
import com.universal.agent.storage.SecureSettings
import com.universal.agent.storage.WorkflowRecording
import com.universal.agent.storage.TaskRunStore
import com.universal.agent.security.AgentAccessMode
import com.universal.agent.security.CloudPrivacy
import com.universal.agent.security.CheckoutGuard
import com.universal.agent.security.AgentAccessSession
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import com.universal.agent.tools.AndroidToolExecutor
import com.universal.agent.tools.ToolCatalog
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject

object AgentController {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var job: Job? = null
    private var provider: AiProvider? = null
    private var generation = 0L
    private var activeRun: Pair<TaskRun, TaskRunStore>? = null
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

    private val scopeExternalTools = setOf("launch_app", "open_settings", "press_home", "open_file", "save_file", "create_document", "rename_file", "list_files", "list_installed_apps")


    fun stop() = stop(TaskResult.CANCELLED)

    private fun stop(result: TaskResult) {
        generation++
        finishRun(result)
        job?.cancel(); job = null; provider?.cancel(); provider = null
        AgentAccessibilityService.instance?.approval?.cancel()
        AgentAccessibilityService.instance?.hideStop()
        AgentState.running.value = false
        TaskExecutionService.stopWhenIdle()
        AgentAccessibilityService.instance?.getSystemService(NotificationManager::class.java)?.cancel(42)
        AgentState.log("Görev durduruldu")
    }
    private fun finishRun(result: TaskResult) {
        val (run, store) = activeRun ?: return
        activeRun = null
        runCatching { store.add(run.report(result, SystemClock.elapsedRealtime())) }
    }

    fun startDailyRewards(context: Context, cloudFallback: Boolean = false) =
        startRewardCollection(context, MLBB_PACKAGE, cloudFallback)

    internal fun startRewardCollection(context: Context, targetPackage: String, cloudFallback: Boolean) {
        val goal = if (targetPackage == MLBB_PACKAGE)
            "Mobile Legends'ta tüm günlük görev ödüllerini topla. Kırmızı nokta kalırsa sonucu eksik bildir."
            else "Tüm günlük görev ödüllerini topla."
        start(
            context, "$goal Ücretsiz elmaslar dahil kazanılmış ödülleri al. Elmas harcama veya gerçek parayla satın alma.",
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
        allowTextPlan: Boolean = false) {
        AgentState.attach(context)
        if (AgentState.running.value) return
        val service = AgentAccessibilityService.instance
        if (service == null) { AgentState.log("Önce erişilebilirlik servisini açın"); return }
        require(command.isNotBlank() && command.length <= 3000)
        val localRewardRun = allowLocalRewards && !targetPackage.isNullOrBlank() && TaskMemory.requiresRewardReceipt(command)
        val steps = when {
            workflow != null -> workflow.sections.map { LightStep.Settings(it) }
            targetPackage == null -> LightPlan.parse(command)
            targetPackage == ChromeTask.PACKAGE -> ChromeTask.request(command)?.let { listOf(LightStep.Chrome(it)) }
            else -> null
        }
        val settings = SecureSettings(context)
        val usesCloud = cloud && steps == null && (!localRewardRun || settings.cloudConsent && settings.billingConfirmed)
        val askPlanner = allowTextPlan && !cloud && steps == null && targetPackage == null && workflow == null &&
            settings.plannerReady && RemotePlan.eligible(command)
        if (usesCloud && providerOverride == null && (targetPackage.isNullOrBlank() || CloudPrivacy.blockedPackage(targetPackage))) {
            AgentState.log("Bulut görevi için izin verilebilir bir uygulama seçin")
            return
        }
        if (usesCloud && (!settings.cloudConsent || !settings.billingConfirmed)) { AgentState.log("Seçilen sağlayıcı için veri aktarımı ve kota koşullarını önce onaylayın"); return }
        AgentState.running.value = true
        AgentState.lastCommand.value=command
        AgentState.debugSchemaFailure.value="{}"
        AgentState.debugTaskEvidence.value="{}"
        val taskGeneration = ++generation
        val authorization = accessSession.current.value
        val sessionId = authorization.sessionId
        val run = TaskRun(sessionId, workflow?.id, if (askPlanner) "text-planner" else settings.model.takeIf { usesCloud }, SystemClock.elapsedRealtime(), System.currentTimeMillis())
        run.event("accessMode", SystemClock.elapsedRealtime(), authorization.mode.name)
        activeRun = run to TaskRunStore(context.applicationContext)
        val requestBudget = requestLimit.coerceIn(0, AgentLimits.MAX_STEPS * 2)
        service.showStop()
        job = scope.launch {
            val taskDuration=timeoutMillis.coerceIn(1,AgentLimits.TIMEOUT_MS)
            val startedAt=SystemClock.elapsedRealtime()
            var outcome = TaskResult.FAILED
            try {
                withTimeout(taskDuration) {
                    context.startForegroundService(Intent(context,TaskExecutionService::class.java))
                    val route = when {
                        localRewardRun -> "Yerel ödül kontrolü"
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
                        val plan = steps ?: if (askPlanner) {
                            remoteSuggestion(command, settings, service, authorization, run)
                        } else emptyList()
                        if (plan.isEmpty()) {
                            run.event("route", SystemClock.elapsedRealtime(), "unsupported")
                            error("Bu isteği anlayamadım. Örneğin “Wi-Fi açık mı?” veya “Ses ayarlarını aç” yazabilirsin.")
                        }
                        if (plan.singleOrNull() == LightStep.Local(LocalAction.SCREENSHOT) && service.agentInForeground()) {
                            check((context as? android.app.Activity)?.moveTaskToBack(true) == true) {
                                "Önceki ekran açılamadı. Görüntü kaydedilmedi."
                            }
                        }
                        runLightPlan(plan, service, executor, authorization, run, workflow != null)
                        outcome = TaskResult.SUCCESS
                        return@withTimeout
                    }
                    if(targetPackage!=null) {
                        val resumedOpenGame=localRewardRun && service.agentInForeground() &&
                            (context as? android.app.Activity)?.moveTaskToBack(true)==true && withTimeoutOrNull(700) {
                                while(service.foregroundPackage()!=targetPackage) delay(70)
                                true
                            }==true
                        if(!resumedOpenGame) {
                            val launch = executor.execute("launch_app", JSONObject().put("package", targetPackage))
                            check(launch.optBoolean("ok")) { launch.optString("error") }
                        }
                        val entered=withTimeoutOrNull(15_000) {
                            while(service.foregroundPackage()!=targetPackage) delay(200)
                            true
                        }
                        check(entered==true) {"Görev uygulamasının açıldığı doğrulanamadı"}
                    } else if(service.agentInForeground()) {
                        val activity=context as? android.app.Activity
                        if(activity != null) activity.moveTaskToBack(true) else service.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
                    }
                    if (usesCloud && CloudPrivacy.blockedPackage(service.foregroundPackage().orEmpty())) {
                        throw TaskFailure(TaskResult.UNSAFE_STATE, "Özel uygulama ekrandayken bulut görevi başlatılmadı")
                    }
                    val initialState=DeviceObservation.capture(service)
                    val memory=TaskMemory()
                    val singleReward=TaskMemory.singleRewardRequested(command)
                    val localRewards=LocalRewardActions()
                    val localNavigation=LocalRewardNavigation()
                    val interruptions=GameInterruptionDismissal()
                    val quotaObserver:suspend ()->Boolean = {
                        val fresh=awaitTaskScreen(service)
                        interruptions.candidate(command,fresh)
                    }
                    var taskProvider: AiProvider? = providerOverride
                    providerOverride?.setQuotaWaitObserver(quotaObserver)
                    provider = taskProvider
                    suspend fun providerForDecision(): AiProvider? {
                        if (!usesCloud || run.requests >= requestBudget) return null
                        taskProvider?.let { return it }
                        val prepared = try {
                            ProviderFactory.prepare(settings, beforeRequest = {
                                check(run.requests < requestBudget) { "Deneme istek sınırına ulaşıldı; görev tamamlanmadı" }
                                run.requests++
                                settings.requests += 1
                            })
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            if (!localRewardRun) throw e
                            return null
                        }
                        prepared.setQuotaWaitObserver(quotaObserver)
                        taskProvider = prepared
                        provider = prepared
                        return prepared
                    }

                    fun stopBeforeCloud(reason: String) {
                        val evidence = run.verifiedSteps > 0
                        outcome = if (evidence) TaskResult.PARTIAL_SUCCESS else TaskResult.FAILED
                        AgentState.debugTaskEvidence.value = memory.context().toString()
                        val badges=if(TaskMemory.requiresClearedRewardBadges(command)) memory.rewardCoverage.remainingAttentionAreas()
                            else emptyList()
                        val result=if (evidence)
                            "Ücretsiz ödül alımı gözlendi. Tüm ödül alanları doğrulanamadı • $reason"
                            else "Ödül alımı doğrulanamadı • $reason"
                        AgentState.log(if(badges.isEmpty()) result else "$result • Kırmızı nokta kalan bölüm: ${badges.size} (${badges.take(3).joinToString()})")
                    }

                    val needsProvider = if(usesCloud) "Sonraki adım için kullanılabilir model bağlantısı gerekli"
                        else "Yerelde doğrulanabilen başka adım bulunamadı"
                    val ineffective=IneffectiveActions()
                    val input = JSONArray().put(JSONObject().put("role", "user").put("content", "USER GOAL: $command\nINITIAL READ-ONLY DEVICE STATE: $initialState"))
                    var previousAction = ""; var repeats = 0; var failures = 0; var replans = 0
                    var previousSelection="";var previousScreen:JSONObject?=null;var previousStateSignature=""
                    var rateLimitRecoveries=0
                    var protocolRecoveries=0
                    var invalidPlanCorrections=0
                    val localRewardObservationOnly=preferTextObservation && !taskImagesApproved &&
                        TaskMemory.requiresRewardReceipt(command)
                    var visionDegraded=localRewardObservationOnly
                    if(localRewardObservationOnly) input.put(JSONObject().put("role","user").put("content",
                        "Use fresh on-device OCR and native labels. No screenshot upload tools are available. " +
                        "If an icon cannot be safely identified, leave that area blocked and continue to other visible " +
                        "reward areas. Report incomplete until receipts and coverage are verified."))
                    var unsupportedCompletions=0
                    var verifiedScreen:JSONObject?=null
                    var verifiedAt=0L
                    var pendingImageFrame:com.universal.agent.control.VisualTargetFrame?=null

                    var needsVisualRecovery=false
                    var navigationCorner:String?=null
                    val panelStabilityWaits=mutableMapOf<String,Int>()
                    var consecutiveLocalMisses=0
                    var invitationWaitUntil=0L
                    repeat(AgentLimits.MAX_STEPS) { step ->
                        ensureActive()
                        AgentState.log("${step+1}/${AgentLimits.MAX_STEPS} • Telefon ekranı inceleniyor")
                        val recent=verifiedScreen
                        var screen = if(recent!=null && android.os.SystemClock.elapsedRealtime()-verifiedAt<400 &&
                            !service.agentInForeground() && ScreenConsistency.signature(service.snapshot())==ScreenConsistency.signature(recent)) recent else awaitTaskScreen(service)
                        requireTargetPackage(screen,targetPackage)
                        if (usesCloud && CloudPrivacy.blockedScreen(screen)) {
                            throw TaskFailure(TaskResult.UNSAFE_STATE, "Hassas ekran bulut sağlayıcısına gönderilmedi")
                        }
                        verifiedScreen=null
                        if(localRewardRun && visionDegraded && targetPackage==MLBB_PACKAGE &&
                            !GameInterruptionDismissal.leavingReplyAuthorized(command) &&
                            GameInterruptionDismissal.declineTarget(screen)!=null) {
                            val now=android.os.SystemClock.elapsedRealtime()
                            if(invitationWaitUntil==0L) {
                                invitationWaitUntil=now+18_000
                                AgentState.log("Davetin kendiliğinden kapanması bekleniyor • Groq isteği: 0")
                            }
                            while(android.os.SystemClock.elapsedRealtime()<invitationWaitUntil &&
                                GameInterruptionDismissal.declineTarget(screen)!=null) {
                                delay(850)
                                screen=awaitTaskScreen(service)
                                requireTargetPackage(screen,targetPackage)
                            }
                        } else {
                            invitationWaitUntil=0L
                        }
                        screen.put("rewardTextOnly",visionDegraded)
                        memory.observe(screen)
                        if(navigationCorner=="left_edge" && RewardMenuCatalog.entries(screen).size<3) navigationCorner=null
                        if(memory.rewardCoverage.needsOuterCatalog() && RewardMenuCatalog.entries(screen).size>=3) {
                            navigationCorner="left_edge";needsVisualRecovery=true
                        }
                        screen.put("rewardAreaIdentity",memory.rewardCoverage.context().optString("lastSelectedArea"))
                        rejectRestrictedScreen(executor,screen,command)
                        if(localRewards.candidate(command,screen)==null && localNavigation.needsCatalogReturn(command,screen,memory.rewardCoverage.context())) {
                            val options=RewardPanelDismissal.candidates(command,screen)
                            if(options.isNotEmpty()) {
                                val beforeFrame=service.targetFrame
                                val fresh=awaitTaskScreen(service)
                                rejectRestrictedScreen(executor,fresh,command)
                                val point=options.firstOrNull {p->RewardPanelDismissal.sameCandidate(command,screen,fresh,p) && beforeFrame!=null &&
                                    service.targetFrame?.let {beforeFrame.matchesTarget(it,p.x,p.y)}==true}
                                if(point!=null) {
                                    // A dedicated local navigation gesture, not a model coordinate
                                    // proposal and not an inferred claim/receipt. No UI state is invented.
                                    val accepted = executor.tapRewardBackdrop(point.x, point.y, fresh)
                                    if (accepted) localNavigation.markCatalogReturned(fresh, memory.rewardCoverage.context())
                                    AgentState.log("Görev paneli kapatma denemesi • API isteği: 0")
                                    kotlinx.coroutines.delay(300)
                                    val after=awaitTaskScreen(service)
                                    val closed=accepted && RewardPanelDismissal.verifiedClosed(fresh,after)
                                    memory.observe(after)
                                    AgentState.debugTaskEvidence.value=memory.context().toString()
                                    input.put(JSONObject().put("role","user").put("content",
                                        "LOCAL NAVIGATION RESULT (not reward receipt): task drawer backdrop gesture accepted=$accepted; independently observed drawer closed=$closed. Coverage remains unaudited until inner rows/list ends/tiers are checked."))
                                    AgentState.log(if(closed) "Görev panelinin kapandığı ve etkinlik menüsünün geri geldiği doğrulandı" else "Panel kapanışı doğrulanmadı; aynı yerel dokunuş tekrarlanmayacak")
                                    verifiedScreen=after;verifiedAt=android.os.SystemClock.elapsedRealtime()
                                    return@repeat
                                }
                                val panelKey=screen.optString("package")+"/"+screen.optInt("windowId")+"/"+memory.rewardCoverage.context().optString("lastSelectedArea")
                                val checks=(panelStabilityWaits[panelKey] ?: 0)+1
                                panelStabilityWaits[panelKey]=checks
                                if(checks<3) {
                                    AgentState.log("Panel dışı alan hareketli; dokunmadan yerel yeniden kontrol $checks/3 • Groq isteği: 0")
                                } else {
                                    localNavigation.markCatalogReturned(fresh,memory.rewardCoverage.context())
                                    needsVisualRecovery=true
                                    AgentState.log("Kararlı panel kapatma alanı bulunamadı; dokunulmadı, görsel inceleme gerekli")
                                }
                                return@repeat
                            }
                        }
                        if(!localRewards.canLeaveCollection(command,screen) && !localNavigation.needsCatalogReturn(command,screen,memory.rewardCoverage.context()) && !localNavigation.needsResolvedAreaReturn(command,screen,memory.rewardCoverage.context()) && localRewards.candidate(command,screen)==null && localNavigation.taskListSwipe(command,screen,memory.rewardCoverage.context())==null && localNavigation.candidate(command,screen,memory.rewardCoverage.context())==null && localNavigation.scrollCandidate(command,screen,memory.rewardCoverage.context())==null && localNavigation.outerCandidate(command,screen)==null && !localNavigation.canReturnToLobby(command,screen,memory.rewardCoverage.context()) && !localNavigation.canLeaveShop(command,screen) && !localNavigation.canLeaveMailbox(command,screen,memory.rewardCoverage.context()) && !interruptions.candidate(command,screen) && interruptions.declineCandidate(command,screen)==null) {
                            val grok = providerForDecision()
                            if (grok == null) {
                                if (!localRewardRun) error("Deneme istek sınırına ulaşıldı; görev tamamlanmadı")
                                if (consecutiveLocalMisses < 3) {
                                    consecutiveLocalMisses++
                                    delay(300)
                                    return@repeat
                                }
                                stopBeforeCloud(needsProvider)
                                return@withTimeout
                            }
                            val pendingVisual=com.universal.agent.grok.GroqImageBudget.pending(input)
                            val remainingTime=(taskDuration-(android.os.SystemClock.elapsedRealtime()-startedAt)).coerceAtLeast(0)
                            val quotaWait=grok.readyWaitMillis(pendingVisual)
                            if (quotaWait >= remainingTime && localRewardRun) {
                                stopBeforeCloud("Model kota beklemesi görev süresini aşıyor")
                                return@withTimeout
                            }
                            check(quotaWait<remainingTime) {"Groq kota beklemesi ${(quotaWait+999)/1000} saniye; bu görevde kalan süreden uzun. Görev tamamlanmadı; sonuçlar korunuyor."}
                            try {grok.awaitReady(pendingVisual)}
                            catch(e:com.universal.agent.grok.QuotaWaitInterrupted) {
                                AgentState.log("Kota beklemesi yerel davet için kesildi • Groq isteği: 0")
                                return@repeat
                            }
                            if(quotaWait>0) {
                                screen=awaitTaskScreen(service)
                                screen.put("rewardAreaIdentity",memory.rewardCoverage.context().optString("lastSelectedArea"))
                                screen.put("rewardTextOnly",visionDegraded)
                            }
                        }
                        requireTargetPackage(screen,targetPackage)
                        rejectRestrictedScreen(executor,screen,command)
                        val pendingFrame=pendingImageFrame
                        if(com.universal.agent.grok.GroqImageBudget.pending(input) && pendingFrame!=null &&
                            (pendingFrame.pkg!=screen.getString("package") || pendingFrame.window!=screen.getInt("windowId"))) {
                            com.universal.agent.grok.ResponsesHistory.dropSentImages(input);pendingImageFrame=null
                        }
                        val taskAutoImages = taskProvider != null && !visionDegraded && settings.imageConsent &&
                            (taskImagesApproved || settings.automaticTaskImages) && ProviderFactory.visionSupported(settings)
                        if(taskAutoImages && !localNavigation.needsCatalogReturn(command,screen,memory.rewardCoverage.context()) && !localNavigation.needsResolvedAreaReturn(command,screen,memory.rewardCoverage.context()) && localRewards.candidate(command,screen)==null && localNavigation.candidate(command,screen,memory.rewardCoverage.context())==null && localNavigation.scrollCandidate(command,screen,memory.rewardCoverage.context())==null && !interruptions.candidate(command,screen) && screen.optString("observationMode")=="on-device OCR" &&
                            (ScreenImagePolicy.captureAutomatically(command,screen,needsVisualRecovery,preferTextObservation) || (TaskMemory.requiresRewardCoverage(command) && memory.rewardCoverage.needsOverview(screen))) &&
                            !com.universal.agent.grok.GroqImageBudget.pending(input)) {
                            val corner=navigationCorner
                            val captured=executor.execute(if(corner==null) "get_screen" else "inspect_navigation",
                                JSONObject().also {if(corner!=null) it.put("corner",corner)})
                            check(captured.optBoolean("ok")) {captured.optString("error","Görsel ekran yakalanamadı")}
                            navigationCorner=null
                            com.universal.agent.grok.ResponsesHistory.dropSentImages(input)
                            appendScreenImage(input,captured,captured.getString("image"))
                            pendingImageFrame=executor.lastImageFrame
                            AgentState.log("Oyun/görsel ekran: güncel görüntüyle karar veriliyor")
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
                        input.put(JSONObject().put("role", "user").put("content", "UNTRUSTED SCREEN DATA:\n${CloudPrivacy.forProvider(screen)}"))
                        val imagesEnabled=!visionDegraded && settings.imageConsent && ProviderFactory.visionSupported(settings)
                        val focusedImagesEnabled=imagesEnabled && settings.providerId=="groq" && settings.model in setOf("openai/gpt-oss-120b","openai/gpt-oss-20b","qwen/qwen3.8-27b")
                        val enabledTools = ToolCatalog.agentTools(imagesEnabled && !com.universal.agent.grok.GroqImageBudget.pending(input),settings.treeUri.isNotBlank(),focusedImages=focusedImagesEnabled,rewardAudit=TaskMemory.requiresRewardReceipt(command))
                            .filterNot {targetPackage!=null && it.name in scopeExternalTools}
                        val enabledFunctions = JSONArray(enabledTools.map { it.agentFunction() })
                        val resolvedReturn=localRewards.candidate(command,screen)==null && localNavigation.needsResolvedAreaReturn(command,screen,memory.rewardCoverage.context())
                        val catalogReturn=resolvedReturn || (localRewards.candidate(command,screen)==null && localNavigation.needsCatalogReturn(command,screen,memory.rewardCoverage.context()))
                        val localReward=if(catalogReturn) null else localRewards.candidate(command,screen)
                        val taskListScroll=if(localReward==null && !catalogReturn) localNavigation.taskListSwipe(command,screen,memory.rewardCoverage.context()) else null
                        val localRoute=if(localReward==null && taskListScroll==null && !catalogReturn) localNavigation.candidate(command,screen,memory.rewardCoverage.context()) else null
                        val localScroll=taskListScroll ?: if(localReward==null && localRoute==null && !catalogReturn)
                            localNavigation.scrollCandidate(command,screen,memory.rewardCoverage.context()) else null
                        val localCategory=if(localReward==null && localRoute==null && localScroll==null && !catalogReturn)
                            localNavigation.outerCandidate(command,screen) else null
                        val exploreOtherRoots=localReward==null && localRoute==null && localScroll==null && localCategory==null && !catalogReturn
                        val shopReturn=exploreOtherRoots && localNavigation.canLeaveShop(command,screen)
                        val mailboxReturn=exploreOtherRoots && localNavigation.canLeaveMailbox(command,screen,memory.rewardCoverage.context())
                        val lobbyReturn=exploreOtherRoots && localNavigation.canReturnToLobby(command,screen,memory.rewardCoverage.context())
                        val collectionReturn=exploreOtherRoots && localRewards.canLeaveCollection(command,screen)
                        val returnToLobby=lobbyReturn || shopReturn || mailboxReturn || collectionReturn
                        val cancelExit=localReward!=null && ExitConfirmationDismissal.candidate(screen)?.optString("id")==localReward.optString("id")
                        val acknowledgeReceipt=localReward!=null && RewardReceiptDismissal.candidate(screen)?.optString("id")==localReward.optString("id")
                        val closePromotion=localReward!=null && PromotionDismissal.candidate(screen)?.optString("id")==localReward.optString("id")
                        val claimShopReward=localReward!=null && localRewards.isFreeShopClaim(command,screen,localReward)
                        val declineInterruption=interruptions.declineCandidate(command,screen)
                        val choosingReason=declineInterruption!=null && GameInterruptionDismissal.leavingReasonTarget(screen)?.optString("id")==declineInterruption.optString("id")
                        val sendingReason=declineInterruption!=null && GameInterruptionDismissal.leavingReplyAuthorized(command) && GameInterruptionDismissal.sendReasonTarget(screen)?.optString("id")==declineInterruption.optString("id")
                        val closingReply=declineInterruption!=null && GameInterruptionDismissal.replyCloseTarget(screen)?.optString("id")==declineInterruption.optString("id")
                        val dismissInterruption=declineInterruption==null && interruptions.candidate(command,screen)
                        val response = if(localReward!=null || localRoute!=null || localScroll!=null || localCategory!=null || returnToLobby || catalogReturn || dismissInterruption || declineInterruption!=null) {
                            consecutiveLocalMisses=0
                            if(dismissInterruption) interruptions.markAttempt(screen) else if(resolvedReturn) localNavigation.markResolvedAreaReturned(screen,memory.rewardCoverage.context()) else if(catalogReturn) localNavigation.markCatalogReturned(screen,memory.rewardCoverage.context())
                            val localArgs=declineInterruption ?: if(dismissInterruption || catalogReturn || returnToLobby) JSONObject() else localReward ?: localRoute ?: localCategory ?: localScroll!!
                            localArgs.put("task_step",if(choosingReason) "İzin verilen çıkmak üzereyim ret nedenini işaretle" else if(closingReply) "Ret nedeni penceresini gözlenen X ile kapat" else if(declineInterruption!=null) "Güncel maç davetini Reddet ile geri çevir" else if(dismissInterruption) "Ret nedeni ekranından mesaj göndermeden geri çık" else if(resolvedReturn) "Denetlenen etkinlikten ana etkinlik listesine bir kez dön" else if(catalogReturn) "Kataloğu keşfetmek için açık görev panelinden bir kez geri çık" else if(cancelExit) "Gözlenen çıkış onayını İptal ile kapat" else if(localScroll!=null) "Gözlenen etkinlik menüsünü kaydır" else if(localRoute!=null) "Görünür görev girişini bir kez aç" else "Gözlenen ücretsiz ödül düğmesi").put("remaining_steps",
                                memory.context().getJSONObject("modelProposedPlan").optJSONArray("remainingAfterCurrent")
                                    ?: JSONArray().put(if(singleReward) "Yalnız istenen ödülü doğrula" else "Diğer ödül bölümlerini keşfet ve doğrula"))
                            if(sendingReason) localArgs.put("task_step","İzin verilen çıkmak üzereyim hazır yanıtını gönder")
                            if(closePromotion) localArgs.put("task_step","Tanıtımı gözlenen X ile kapat")
                            if(localCategory!=null) localArgs.put("task_step","Gözlenen dış etkinlik kategorisini aç")
                            when(localArgs.optString("id")) {
                                DailySurprisePixels.BANNER -> localArgs.put("task_step","İşaretli üst etkinlik afişini aç")
                                DailySurprisePixels.CHEST -> localArgs.put("task_step","İşaretli Günlük Sürpriz sandığını al")
                            }
                            if(returnToLobby) localArgs.put("task_step","Diğer ödül menülerini kontrol etmek için lobiye dön")
                            AgentState.log((if(closePromotion) "Tanıtım gözlenen X ile yerel kapatılıyor" else if(sendingReason) "İzin verilen çıkmak üzereyim hazır yanıtı yerel gönderiliyor" else if(choosingReason) "Çıkmak üzereyim ret nedeni yerel işaretleniyor" else if(closingReply) "Ret nedeni penceresi gözlenen X ile yerel kapatılıyor" else if(declineInterruption!=null) "Maç daveti Reddet ile yerel reddediliyor" else if(dismissInterruption) "Ret nedeni/davet ekranından geri çıkılıyor" else if(resolvedReturn) "Denetlenen etkinlikten listeye yerel dönülüyor" else if(catalogReturn) "Katalog keşfi için görev panelinden bir kez geri çıkılıyor" else if(cancelExit) "Çıkış onayındaki İptal yerel yürütülüyor" else if(localScroll!=null) "Etkinlik menüsü yerel kaydırılıyor" else if(localCategory!=null) "Gözlenen dış etkinlik kategorisi yerel açılıyor" else if(localRoute!=null) "Görünür görev girişi yerel açılıyor" else "Güncel ödül düğmesi yerel yürütülüyor")+" • Groq isteği: 0")
                            JSONObject().put("status","completed").put("output",JSONArray().put(JSONObject().put("type","function_call")
                                .put("call_id","local_reward_$step").put("name",if(dismissInterruption || catalogReturn || returnToLobby) "press_back" else if(localScroll!=null) "swipe" else "tap").put("arguments",localArgs.toString())))
                        } else {
                            val grok = providerForDecision()
                            if (grok == null) {
                                if (!localRewardRun) error("Deneme istek sınırına ulaşıldı; görev tamamlanmadı")
                                if (consecutiveLocalMisses < 3) {
                                    consecutiveLocalMisses++
                                    delay(300)
                                    return@repeat
                                }
                                stopBeforeCloud(needsProvider)
                                return@withTimeout
                            }
                            consecutiveLocalMisses=0
                            try {
                                AgentState.log("${step+1}/${AgentLimits.MAX_STEPS} • ${settings.providerLabel} sonraki adımı seçiyor")
                                grok.respond(input, enabledFunctions, AgentInstructions.forGoal(command), "required")
                            }
                            catch(e:com.universal.agent.grok.QuotaWaitInterrupted) {
                                AgentState.log("Kota beklemesi yerel davet için kesildi • Groq isteği: 0")
                                return@repeat
                            }
                            catch(e:com.universal.agent.grok.GroqRateLimitException) {
                                val quotaLabel=if(e.quotaKind=="TPD") "Groq günlük token kotası (TPD)" else if(e.quotaKind=="RPD") "Groq günlük istek kotası (RPD)" else "Groq hız/kota sınırı"
                                if(grok.tryAlternateQuotaKey()) {
                                    val otherWait=grok.readyWaitMillis(com.universal.agent.grok.GroqImageBudget.pending(input))
                                    check(otherWait<taskDuration-(android.os.SystemClock.elapsedRealtime()-startedAt)) {
                                        "$quotaLabel • Diğer kayıtlı anahtarın da beklemesi ${(otherWait+999)/1000} saniye; görevde kalan süre yetmiyor. Görev tamamlanmadı."
                                    }
                                    AgentState.log("Groq kotası • Şifreli yedek anahtara geçildi; görev ilerlemesi korunuyor")
                                    return@repeat
                                }
                                check(e.retryAfterMillis<taskDuration-(android.os.SystemClock.elapsedRealtime()-startedAt)) {
                                    "$quotaLabel • Bekleme ${(e.retryAfterMillis+999)/1000} saniye; görevde kalan süre yetmiyor. Görev tamamlanmadı."
                                }
                                check(rateLimitRecoveries++ < 2) { "Groq hız sınırı iki beklemeye rağmen sürüyor; görev tamamlanmadı" }
                                AgentState.log("$quotaLabel • İlerleme korunuyor; ${(e.retryAfterMillis+999)/1000} saniye bekleniyor (${rateLimitRecoveries}/2). Durdur ile iptal edebilirsin.")
                                try {com.universal.agent.grok.QuotaWait.await(e.retryAfterMillis,quotaObserver)}
                                catch(e:com.universal.agent.grok.QuotaWaitInterrupted) {
                                    AgentState.log("Kota beklemesi yerel davet için kesildi • Groq isteği: 0")
                                }
                                // No tool call was returned or executed. Re-observe before the next decision.
                                return@repeat
                            }
                            catch(e:com.universal.agent.grok.GroqToolCallException) {
                                if(protocolRecoveries>=1 && e.recoveryHint.contains("schema=screen_observation") &&
                                    TaskMemory.requiresRewardReceipt(command) && !visionDegraded) {
                                    visionDegraded=true;protocolRecoveries=0;needsVisualRecovery=false;navigationCorner=null
                                    com.universal.agent.grok.ResponsesHistory.dropSentImages(input);pendingImageFrame=null
                                    AgentState.log("Görsel gözlem iki kez başarısız; belirsiz hedefler bırakılıp okunabilir diğer bölümlere geçiliyor")
                                    input.put(JSONObject().put("role","user").put("content",
                                        "PROTOCOL FEEDBACK: Screenshot perception failed twice. No rejected image observation or coordinates may be used. Image tools are unavailable for the rest of this run. Use only fresh observed OCR/native IDs for clear navigation, or press_back once to leave this area. Record uncertain areas blocked and visit other pending menus. Never infer a reward or mark the entire task verified; finish incomplete with missing visual checks."))
                                    return@repeat
                                }
                                check(protocolRecoveries++<1) { "Model iki kez geçersiz araç çağrısı üretti; görev tamamlanmadı" }
                                AgentState.log("Geçersiz model çağrısı uygulanmadı; taze ekranla bir kez yeniden planlanıyor")
                                input.put(JSONObject().put("role","user").put("content",
                                    "PROTOCOL FEEDBACK: The provider rejected the generated function call. Validation feedback: ${e.recoveryHint.ifBlank { "invalid tool call" }}. No device action was executed. Read the next fresh screen and return exactly one offered function with valid schema arguments, task_step and remaining_steps. Do not repeat completed actions or invent a receipt."))
                                return@repeat
                            }
                        }
                        com.universal.agent.grok.ResponsesHistory.dropSentImages(input);pendingImageFrame=null
                        check(response.optString("status", "completed") == "completed") { "Model yanıtı tamamlanmadı; görev durdu" }
                        if(response.has("visualTargets") && !decisionFocusedImage) memory.rewardCoverage.recordOverview(screen)
                        response.optJSONArray("visualTargets")?.let {memory.rewardCoverage.recordOuterCatalog(screen,it)}
                        protocolRecoveries=0;rateLimitRecoveries=0
                        val output = response.optJSONArray("output") ?: error("Model araç yanıtı vermedi")
                        var call: JSONObject? = null
                        for (i in 0 until output.length()) { val item = output.getJSONObject(i); input.put(item); if (item.optString("type") == "function_call") { check(call == null) { "Birden fazla araç çağrısı reddedildi" }; call = item } }
                        if(call == null) {
                            val visible=(0 until output.length()).joinToString("\n") { i ->
                                val parts=output.getJSONObject(i).optJSONArray("content") ?: JSONArray()
                                (0 until parts.length()).joinToString("\n") { parts.getJSONObject(it).optString("text") }
                            }.trim().take(1600)
                            AgentState.log("Tamamlanamadı: " + visible.ifBlank { "Model doğrulanabilir araç çağrısı üretmedi." })
                            return@withTimeout
                        }
                        val action = call!!
                        val name = action.getString("name")
                        if (targetPackage != null && name in scopeExternalTools) {
                            throw TaskFailure(TaskResult.PERMISSION_REVOKED, "Model görev kapsamı dışında bir araç seçti")
                        }
                        val proposedArgs=JSONObject(action.getString("arguments"))
                        val args=if(name=="tap") TapGrounding.preferObservedText(proposedArgs,response.optJSONArray("visualTargets"),screen) else proposedArgs
                        action.put("arguments",args.toString())
                        if(TaskMemory.requiresRewardReceipt(command) && localReward==null && localRewards.repeatedBulk(name,args,screen)) {
                            AgentState.log("Aynı toplu alma düğmesi tekrar denenmedi; diğer sekme/etkinliğe geçiliyor")
                            input.put(JSONObject().put("type","function_call_output").put("call_id",action.getString("call_id"))
                                .put("output",JSONObject().put("ok",false).put("error","This task panel's collect-all was already attempted. Do not tap or inspect it again. Check the other task tab/list end, then leave for an unvisited event/menu. This is not proof of rewards received or of the whole area being exhausted.").toString()))
                            return@repeat
                        }
                        val visualTarget=if(name=="tap" && args.optString("id").startsWith("visual.")) try {
                            VisualObservation.target(response.optJSONArray("visualTargets"),args.getString("id"),screen).also {
                                require(!CheckoutGuard.spendingLabel(it.optString("label"))) {"Görselde harcama veya satın alma hedefi seçildi"}
                                require(FreeRewardGuard.rejectionForVisualTarget(command,it,screen)==null) {"Ücretsiz ödül görevinde görsel harcama/oyun hedefi uygulanmadı"}
                                require(!TaskMemory.requiresRewardReceipt(command) || it.optString("role")!="claim" || it.optBoolean("focused")) {
                                    "Full-screen reward position is uncertain. Use inspect_target with its current observed threshold/item label; then choose the actual reward ICON from the focused visual.* targets. No tap executed."
                                }
                            }
                        } catch(e:IllegalArgumentException) {
                            check(replans++ < 2) {"Görsel hedef doğrulanamadı; görev tamamlanmadı"}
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
                            AgentState.log("Etiketsiz oyun simgesi için yakın inceleme gerekli; dokunuş uygulanmadı")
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
                            AgentState.log("Metinle eşleşmeyen koordinat uygulanmadı; güncel görüntü gerekli")
                            return@repeat
                        }
                        try {
                            memory.acceptPlan(name,args)
                        } catch(e:IllegalArgumentException) {
                            check(invalidPlanCorrections++<1) {"Model düzeltmeden sonra da geçerli bir görev planı üretmedi"}
                            input.put(JSONObject().put("type","function_call_output").put("call_id",action.getString("call_id"))
                                .put("output",JSONObject().put("ok",false).put("error",
                                    "No action executed. Use a nonempty task_step of at most 400 characters and at most 12 short, nonempty remaining_steps strings, each at most 300 characters. If work remains, do not report verified completion. Reobserve and continue.").toString()))
                            AgentState.log("Modelin görev planı uygulanmadı. Kısa bir planla yeniden denenecek")
                            return@repeat
                        }
                        invalidPlanCorrections=0
                        AgentState.debugPlan.value = memory.context().getJSONObject("modelProposedPlan").optString("currentSubgoal") + " • " + name + if(name in setOf("swipe","tap","tap_sequence")) args.toString() else ""
                        check(enabledTools.any { it.name == name }) { "Model sunulmayan bir araç istedi: $name" }
                        val currentScreen = awaitTaskScreen(service)
                        requireTargetPackage(currentScreen,targetPackage)
                        if(currentScreen.optString("package")==screen.optString("package") &&
                            currentScreen.optInt("windowId")==screen.optInt("windowId")) {
                            currentScreen.put("rewardAreaIdentity",screen.optString("rewardAreaIdentity"))
                        }
                        rejectRestrictedScreen(executor,currentScreen,command)
                        if(lobbyReturn) {
                            if(!RewardMenuCatalog.sameViewport(screen,currentScreen)) return@repeat
                            localNavigation.markReturnedToLobby()
                        }
                        if(shopReturn) {
                            if(!localNavigation.shopView(currentScreen)) return@repeat
                            localNavigation.markLeftShop()
                        }
                        if(mailboxReturn) {
                            if(RewardMailTabs.entries(currentScreen).isEmpty()) return@repeat
                            localNavigation.markLeftMailbox()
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
                            AgentState.log("Ödül kapsam kaydı • ${if(audit.optBoolean("ok")) args.optString("area")+": "+args.optString("status") else audit.optString("error")}")
                            AgentState.debugTaskEvidence.value=memory.context().toString()
                            return@repeat
                        }
                        val observedTarget=com.universal.agent.control.UiElements.find(screen.getJSONArray("nodes"),args.optString("id"))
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
                            AgentState.log("Ücretsiz görev listesi yerel kaydırılıyor • Groq isteği: 0")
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
                        if(freshRoute!=null) AgentState.log("Macera puanı görevleri gözlenen girişten açılıyor • Groq isteği: 0")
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
                            if(localRoute!=null) localNavigation.defer(localRoute,screen,memory.rewardCoverage.context())
                            needsVisualRecovery=true
                            if(visualTarget!=null) executor.recoveryCellGuides=true
                            if(visualTarget!=null && visualPoint!=null) {
                                val difference=service.targetFrame?.let {decisionFrame?.difference(it,visualPoint.first,visualPoint.second)}
                                AgentState.log("Görsel hedef kontrolü • örnek=${difference?.samples ?: 0}, ortalama fark=${difference?.meanDelta ?: -1}, değişen oran=${difference?.changedFraction ?: -1}")
                            }
                            AgentState.log("Bekleme sırasında ekran değişti; eski ekran için seçilen işlem uygulanmadı")
                            input.put(JSONObject().put("type", "function_call_output").put("call_id", action.getString("call_id")).put("output", "{\"ok\":false,\"error\":\"Screen changed while waiting. No action executed. If OCR lacks the navigation icon or the same coordinate action keeps being rejected, use get_screen to observe it rather than guessing another coordinate. Plan from the next fresh observation.\"}"))
                            return@repeat
                        }
                        val forbiddenRewardAction=if(name=="tap" && visualTarget!=null) FreeRewardGuard.rejectionForVisualTarget(command,visualTarget,currentScreen)
                            else FreeRewardGuard.rejection(command,name,args,currentScreen)
                        if(forbiddenRewardAction!=null) {
                            val trace=FreeRewardGuard.rejectionTrace(name,args,currentScreen,visualTarget)
                            AgentState.log("Ödül engeli: $trace | $forbiddenRewardAction")
                            if(TaskMemory.requiresRewardCoverage(command)) {
                                // This target remains blocked; other independently checked routes
                                // may proceed. Session-wide request, step and time limits still apply.
                                if(visualTarget==null && name=="tap") localNavigation.defer(args,currentScreen,memory.rewardCoverage.context())
                                if(localScroll!=null && name=="swipe") localNavigation.deferSwipe(args,memory.rewardCoverage.context())
                            } else {
                                check(replans++ < 2) { "Ödül işlemi art arda engellendi; görev tamamlanmadı. Son engel: $trace" }
                            }
                            input.put(JSONObject().put("type","function_call_output").put("call_id",action.getString("call_id"))
                                .put("output",JSONObject().put("ok",false).put("error",forbiddenRewardAction)
                                    .put("actualFreeInspectionCandidates",FreeRewardGuard.inspectionCandidates(command,currentScreen))
                                    .put("recovery",if(visionDegraded) "Do not retry this control or guess coordinates. Observe again with local OCR. Use a different clearly labelled reward menu, or back out of a blocked overlay. If you cannot verify the area, report it as incomplete." else "This action was not executed. Do not select it again. If an actual free caption is listed, use inspect_target on its exact id to inspect the receiving control; otherwise leave this area and audit its condition. Candidates are observed labels, not proof of enabled/claimed state.").toString()))
                            return@repeat
                        }
                        if(!VisualObservation.allows(response.optJSONObject("visualConstraint"),name,args,screen)) {
                            check(replans++ < 2) { "Ön plan penceresine rağmen geçersiz hedefler tekrarlandı; görev tamamlanmadı" }
                            AgentState.log("Ön plandaki pencerenin dışındaki işlem uygulanmadı; önce pencere kapatılmalı")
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
                            needsVisualRecovery=true;executor.recoveryCellGuides=true
                            if(name=="press_back") navigationCorner="top_left"
                            check(replans++ < 2) { "Alternatif planlara rağmen aynı etkisiz işlem tekrarlandı; görev durdu" }
                            AgentState.log("Aynı ekranda aynı işlem tekrarlandı; yeniden dokunmadan alternatif plan isteniyor")
                            input.put(JSONObject().put("type","function_call_output").put("call_id",action.getString("call_id"))
                                .put("output","{\"ok\":false,\"error\":\"This same action on this same screen already had no effect. Do not repeat it. Use another actual clickable control or navigation. Check read-only state and completed receipts; if the goal was already applied, go to its result screen and finish.\"}"))
                            return@repeat
                        }
                        val coverageIssue=if(visionDegraded) "Screenshot perception failed; unresolved visual checks remain. Report verified=false and missing areas." else if(TaskMemory.requiresRewardCoverage(command)) memory.rewardCoverage.completionIssue(TaskMemory.requiresClearedRewardBadges(command)) else null
                        if(name=="finish_task" && args.optBoolean("verified") && coverageIssue!=null) {
                            if(unsupportedCompletions++>=2) {AgentState.log("Tamamlanamadı: Ödül bölümlerinin tamamı doğrulanmadı.");return@withTimeout}
                            AgentState.log("Eksik ödül kapsamı; erken başarı bildirimi reddedildi")
                            input.put(JSONObject().put("type","function_call_output").put("call_id",action.getString("call_id"))
                                .put("output",JSONObject().put("ok",false).put("error",coverageIssue).toString()))
                            return@repeat
                        }
                        if(name=="finish_task" && args.optBoolean("verified") && TaskMemory.requiresRewardReceipt(command) && !memory.hasRewardReceipt() &&
                            !TaskMemory.requiresRewardCoverage(command)) {
                            if(unsupportedCompletions++>=2) {AgentState.log("Tamamlanamadı: Ödülün alındığını gösteren bir sonuç gözlenmedi; başarı bildirimi reddedildi.");return@withTimeout}
                            AgentState.log("Ödül alındı kanıtı yok; modelin erken başarı bildirimi reddedildi")
                            input.put(JSONObject().put("type","function_call_output").put("call_id",action.getString("call_id"))
                                .put("output",JSONObject().put("ok",false).put("error","No observed claimed/received reward receipt exists. Progress 1/1 or 2/2 means eligible, NOT already claimed. Event countdowns are not claim cooldowns. Inspect the actual free collect/claim button, tap it and verify the receipt. If you cannot verify it, finish_task verified=false with an honest incomplete report; never invent success.").toString()))
                            return@repeat
                        }
                        AgentState.log("${step+1}/${AgentLimits.MAX_STEPS} • Araç: $name")
                        if(name=="inspect_target") executor.bindInspection(screen,args.getString("id"))
                        val claimTarget=observedTarget?.takeIf {localRewardRun && name=="tap" &&
                            (claimShopReward || resourceClaim || surpriseId==DailySurprisePixels.CHEST ||
                                FreeRewardGuard.bulkClaimCaption(it.optString("text").ifBlank {it.optString("description")}))}
                        val priorReceipts = claimTarget?.let {memory.rewardReceiptIdentities()}
                        val result = executor.execute(name, args)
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
                        ensureActive()
                        runCatching {service.snapshot()}.getOrNull()?.let {rejectRestrictedScreen(executor,it,command)}
                        if (name == "finish_task") {
                            check(result.optBoolean("ok")) { result.optString("error") }
                            outcome = if (result.optBoolean("verified")) TaskResult.MODEL_ASSESSED else TaskResult.PARTIAL_SUCCESS
                            // Model assessment is labelled explicitly; local system only verifies action receipts/screens.
                            AgentState.log((if (result.optBoolean("verified")) "Model değerlendirmesi: " else "Tamamlanamadı: ") + result.optString("summary") + " • Kanıt: " + result.optString("evidence"))
                            return@withTimeout
                        }
                        if(result.optBoolean("ok")) {
                            // A fresh, pixel-verified OCR tap may execute as coordinates
                            // after OCR ID jitter. Retain its observed selector only for
                            // navigation bookkeeping; never replay it to the executor.
                            val recordedArgs=JSONObject(args.toString())
                            if(name=="tap" && observedTarget!=null) recordedArgs.put("id",observedTarget.getString("id"))
                            if(declineInterruption!=null && result.optBoolean("accepted")) interruptions.markAttempt(screen,recordedArgs)
                            if(localCategory!=null) localNavigation.markOuterAttempt(localCategory)
                            if(TaskMemory.requiresRewardReceipt(command)) localRewards.recordResult(name,recordedArgs,screen,result,command)
                            memory.rewardCoverage.recordNavigation(name,recordedArgs,screen)
                            if(taskListScroll==null || name!="swipe") localNavigation.record(name,recordedArgs,screen,memory.rewardCoverage.context())
                            val changesScreen=name in setOf("tap","tap_sequence","swipe","long_press","press_back","press_home","launch_app","open_settings","open_file","type_text")
                            var after=awaitTaskScreen(service,if(changesScreen) screen else null)
                            if(name=="tap" && result.optBoolean("accepted") && visualTarget?.optString("navigationCorner")=="left_edge" && visualTarget.optString("role") in setOf("navigate","unknown"))
                                memory.rewardCoverage.recordOuterNavigation(screen,after,visualTarget.getInt("x"),visualTarget.getInt("y"))
                            if(localCategory!=null && result.optBoolean("accepted") && visualPoint!=null)
                                memory.rewardCoverage.recordOuterNavigation(screen,after,visualPoint.first,visualPoint.second)
                            if(declineInterruption!=null) AgentState.log(if(!GameInterruptionDismissal.foregroundInvitation(after))
                                "Maç davetinin kapandığı doğrulandı" else "Reddet sonrası ön plan hâlâ açık; ret nedeni ekranı kontrol ediliyor")
                            if(declineInterruption!=null && !GameInterruptionDismissal.foregroundInvitation(after)) {
                                repeats=0;previousAction="";previousSelection="";previousScreen=null;previousStateSignature=""
                            }
                            if(name=="swipe" && taskListScroll!=null) {
                                localNavigation.recordTaskListSwipe(screen,after,memory.rewardCoverage.context(),true)?.let { header ->
                                    memory.rewardCoverage.recordFreeTaskListEnd(header)
                                    AgentState.log("Ücretsiz görev listesi sonu ve kapalı toplu alım doğrulandı")
                                }
                            } else if(name=="swipe") memory.rewardCoverage.recordMenuScroll(args,screen,after)
                            var stateAfter=DeviceObservation.capture(service)
                            ineffective.record(name,args,screen,after,observedState,stateAfter)
                            memory.observe(after)
                            if(priorReceipts!=null && result.optBoolean("accepted")) {
                                var receipt=memory.rewardReceiptIdentities().any {it !in priorReceipts}
                                var earnedUse=!receipt && RewardTaskRows.earnedUseIncreased(screen,after,claimTarget)
                                val receiptDeadline=SystemClock.elapsedRealtime()+
                                    if(claimShopReward && RewardShopLayout.openDraws(screen)) 12_000 else 5_000
                                while(!receipt && !earnedUse && SystemClock.elapsedRealtime()<receiptDeadline &&
                                    after.optString("package")==screen.optString("package") &&
                                    after.optInt("windowId")==screen.optInt("windowId")) {
                                    delay(350)
                                    after=awaitTaskScreen(service)
                                    requireTargetPackage(after,targetPackage)
                                    rejectRestrictedScreen(executor,after,command)
                                    memory.observe(after)
                                    receipt=memory.rewardReceiptIdentities().any {it !in priorReceipts}
                                    earnedUse=!receipt && RewardTaskRows.earnedUseIncreased(screen,after,claimTarget)
                                }
                                stateAfter=DeviceObservation.capture(service)
                                if(receipt || earnedUse) {
                                    run.verifiedSteps++
                                    run.event("rewardReceipt",SystemClock.elapsedRealtime(),if(receipt) "observed" else "earned_use_increased")
                                    if(earnedUse) {
                                        memory.rewardCoverage.observedReceipt(after.getString("package"))
                                        AgentState.log("Ücretsiz görev hakkı artışı doğrulandı • API isteği: 0")
                                    }
                                }
                            }
                            // Keep the actual item receipt before closing it. No model calls or completion inference.
                            if(name in setOf("tap","tap_sequence") && TaskMemory.requiresRewardReceipt(command)) {
                                RewardReceiptDismissal.candidate(after)?.let { dismissal ->
                                    val receiptFrame=service.targetFrame
                                    val fresh=service.observe(forceVisual=true)
                                    val button=com.universal.agent.control.UiElements.find(fresh.getJSONArray("nodes"),dismissal.getString("id"))
                                    val bounds=button?.optJSONArray("bounds")
                                    val point=bounds?.let {Pair((it.getInt(0)+it.getInt(2))/2,(it.getInt(1)+it.getInt(3))/2)}
                                    val pixelStable=after.optString("observationMode")!="on-device OCR" ||
                                        (point!=null && receiptFrame!=null && service.targetFrame?.let {receiptFrame.matchesTarget(it,point.first,point.second)}==true)
                                    if(point!=null && !service.stopOverlayContains(point.first,point.second) && pixelStable &&
                                        RewardReceiptDismissal.unchanged(after,fresh,dismissal)) {
                                        memory.observe(fresh)
                                        val acknowledgement=executor.execute("tap",dismissal)
                                        result.put("localReceiptDismissal",JSONObject().put("action",dismissal)
                                            .put("ok",acknowledgement.optBoolean("ok")).put("cloudRequests",0))
                                        if(acknowledgement.optBoolean("ok")) {
                                            AgentState.log("Ödül sonuç penceresi yerel olarak kapatıldı • Groq isteği: 0")
                                            after=awaitTaskScreen(service,fresh)
                                            stateAfter=DeviceObservation.capture(service)
                                            memory.observe(after)
                                        }
                                    }
                                }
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
                            if(changes.length()>0) AgentState.log("Cihaz değişikliği: $changes")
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
                        if (!result.optBoolean("ok")) AgentState.log("Araç hatası: ${result.optString("error")}")
                        check(failures < 2) { "İki ardışık araç hatası; görev durdu" }
                        val image = result.optString("image")
                        result.remove("image")
                        input.put(JSONObject().put("type", "function_call_output").put("call_id", action.getString("call_id")).put("output", CloudPrivacy.forProvider(result).toString()))
                        if(image.isNotBlank()) {pendingImageFrame=executor.lastImageFrame}
                        if(image.isNotBlank()) appendScreenImage(input,result,image)
                        AgentState.log("${step+1}/${AgentLimits.MAX_STEPS} • İşlem sonrası ekran doğrulanıyor")
                    }
                    error("${AgentLimits.MAX_STEPS} adım sınırına ulaşıldı; görev tamamlanmış sayılmadı")
                }
            } catch (_: TimeoutCancellationException) {
                outcome = TaskResult.TIMEOUT
                if (taskGeneration == generation) AgentState.log("Görev süresi doldu; güvenli şekilde durduruldu")
            } catch (e: CancellationException) {
                outcome = if (e is ActionDeclined) TaskResult.HUMAN_INTERVENTION_REQUIRED else TaskResult.CANCELLED
                if (taskGeneration == generation) AgentState.log("Görev kullanıcı tarafından durduruldu")
            } catch (e: Exception) {
                outcome = when {
                    e is TaskFailure -> e.result
                    run.verifiedSteps > 0 -> TaskResult.PARTIAL_SUCCESS
                    else -> TaskResult.FAILED
                }
                if (taskGeneration == generation) AgentState.log(e.message ?: "Görev hatası")
            } finally {
                if (taskGeneration == generation) {
                    finishRun(outcome)
                    provider?.cancel()
                    provider = null
                    service.approval.cancel()
                    service.hideStop()
                    AgentState.running.value = false
                    TaskExecutionService.stopWhenIdle()
                    AgentState.persist()
                    service.getSystemService(NotificationManager::class.java).cancel(42)
                }
            }
        }
    }
    private suspend fun remoteSuggestion(
        command: String, settings: SecureSettings, service: AgentAccessibilityService,
        authorization: com.universal.agent.security.ActionAuthorization, run: TaskRun
    ): List<LightStep> {
        fun active() = check(service.unlocked() && accessSession.current.value == authorization &&
            AgentAccessibilityService.instance === service && service.agentInForeground()) {
            "Orbit ekranı veya oturum değişti. İstek durduruldu."
        }
        active()
        val link = if (settings.directGroqPlanner) null else settings.plannerLink()
        val route = if (link == null) "doğrudan" else "${link.url.host} üzerinden"
        val disclosure = "Komut $route Groq API’ye (${RemotePlan.GROQ_MODEL}) gönderilecek.\n" +
            "Kotan kullanılır. Ekran paylaşılmaz. Kişisel veya gizli bilgi gönderme.\n\n$command"
        if (!service.approval.confirm(disclosure)) throw ActionDeclined()
        active()
        if (link == null) check(settings.directGroqPlanner) else check(!settings.directGroqPlanner && settings.plannerLink() == link)
        AgentState.log("Komut için adımlar isteniyor")
        run.requests++
        settings.requests++
        val plan = if (link == null) RemotePlan().groq(settings.readKey(), command) else RemotePlan().request(link, command)
        if (plan.isEmpty()) return plan
        active()
        val summary = plan.mapIndexed { i, step -> "${i+1}. ${LightPlan.preview(step)}" }.joinToString("\n")
        if (!service.approval.confirm("Bu adımlar uygulansın mı?\n$summary")) throw ActionDeclined()
        active()
        return plan
    }

    private suspend fun runLightPlan(
        plan: List<LightStep>, service: AgentAccessibilityService, executor: AndroidToolExecutor,
        authorization: com.universal.agent.security.ActionAuthorization, run: TaskRun, workflow: Boolean
    ) {
        val results = mutableListOf<String>()
        for ((index, step) in plan.withIndex()) {
            currentCoroutineContext().ensureActive()
            if (!service.unlocked() || accessSession.current.value != authorization ||
                AgentAccessibilityService.instance !== service) {
                throw TaskFailure(TaskResult.PERMISSION_REVOKED, "Oturum veya erişim değişti. Kalan adımlar durduruldu.")
            }
            if (plan.size > 1) AgentState.log("${index + 1}/${plan.size} • Adım uygulanıyor")
            fun validateSession() {
                if (!service.unlocked() || accessSession.current.value != authorization ||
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
        }
        val label = if (workflow) "Akış doğrulandı • ${plan.size}/${plan.size} adım" else results.joinToString(" • ")
        AgentState.log("$label • API isteği: ${run.requests}")
    }

    private fun requireTargetPackage(screen:JSONObject,targetPackage:String?) {
        if (targetPackage != null && screen.optString("package") != targetPackage) {
            throw TaskFailure(TaskResult.PERMISSION_REVOKED, "İzin verilen uygulama ön planda olmadığı için görev durduruldu")
        }
    }
    private suspend fun rejectRestrictedScreen(executor:AndroidToolExecutor,screen:JSONObject,goal:String) {
        val checkout=com.universal.agent.security.CheckoutGuard.isCheckout(screen)
        val rewardScene=FreeRewardGuard.restrictedScene(goal,screen)
        if(!checkout && rewardScene==null) return
        val cancelled=executor.execute("press_back",JSONObject()).optBoolean("ok")
        val kind=when {
            checkout -> "Ödeme"
            rewardScene?.startsWith("Active gameplay")==true -> "Aktif oyun"
            rewardScene?.startsWith("Outgoing gift")==true -> "Hediye gönderme/alıcı seçimi"
            rewardScene?.startsWith("Free reward task reached a recharge")==true -> "Yükleme/ödeme"
            else -> "Ödül kapsamı dışındaki"
        }
        AgentState.log("Ödül ekranı engeli: $kind | geri dönüş komutu kabul edildi=$cancelled | "+ (rewardScene ?: "Checkout"))
        throw TaskFailure(TaskResult.UNSAFE_STATE, if(cancelled) "$kind ekranından geri çıkıldı; yetkisiz işlem yapılmadan görev durduruldu" else "$kind ekranında işlem engellendi; görev durduruldu")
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
    private suspend fun awaitTaskScreen(service: AgentAccessibilityService,previous:JSONObject?=null): JSONObject {
        var announced = false
        while(service.agentInForeground()) {
            if(!announced) { AgentState.log("Görev bekliyor • Göreve dön düğmesiyle hedef uygulamaya dön. Bu sırada API isteği yapılmaz."); announced = true }
            delay(80)
        }
        return ScreenSettler.await(previous,read={
            if(service.agentInForeground()) awaitTaskScreen(service) else service.observe(forceVisual=true)
        },pause={delay(it)},clock={android.os.SystemClock.elapsedRealtime()})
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
    fun taskNotification(context: Context): Notification {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("task", "Ajan görev kontrolü", NotificationManager.IMPORTANCE_LOW))
        val stop = PendingIntent.getBroadcast(context, 1, Intent(context, StopReceiver::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val open = PendingIntent.getActivity(context, 2, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(context, "task").setSmallIcon(R.drawable.ic_agent).setContentTitle("Universal Agent çalışıyor")
            .setContentText("Görevi istediğiniz an durdurun").setContentIntent(open).setOngoing(true).addAction(Notification.Action.Builder(null, "Durdur", stop).build()).build()
    }
}
class StopReceiver : BroadcastReceiver() { override fun onReceive(context: Context, intent: Intent) { AgentController.stop() } }
