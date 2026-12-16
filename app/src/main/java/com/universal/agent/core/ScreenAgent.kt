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
    private val bindProvider: (AiProvider?) -> Unit
) {
    private val MLBB_PACKAGE = "com.mobile.legends"
    private val scopeExternalTools = setOf("launch_app", "open_settings", "press_home", "open_file", "save_file", "create_document", "rename_file", "list_files", "list_installed_apps")


    private val observation=ScreenRunObservation(service)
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
        if (session != null) {
            service.dailyTitles = null
            service.recordGameFrames = false
            service.gameFrame = null
        }
        runCatching { trace?.finish(outcome,run.requests,session?.receipts ?: 0,localCoverage?.localDotChecks()) }
    }

    private fun requireRule(pipeline: PipelineSession, detector: Detector, screen: JSONObject): Rule =
        pipeline.match(detector,screen) ?: throw TaskFailure(TaskResult.HUMAN_INTERVENTION_REQUIRED,
            "Ekran kayıtlı akışla eşleşmedi. İşlem yapılmadı.")

    suspend fun execute(providerOverride: AiProvider?): TaskResult {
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
        var outcome = TaskResult.FAILED
        if(targetPackage!=null) {
            val resumedOpenGame=localRewardRun && (service.foregroundPackage()==targetPackage || service.agentInForeground() &&
                (context as? android.app.Activity)?.moveTaskToBack(true)==true && withTimeoutOrNull(700) {
                    while(service.foregroundPackage()!=targetPackage) delay(70)
                    true
                }==true)
            if(!resumedOpenGame) {
                val launch = actions.execute("launch_app", JSONObject().put("package", targetPackage))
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
        val model = ScreenModel(settings,run,usesCloud,localRewardRun,requestBudget,providerOverride,quotaObserver,bindProvider)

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
        observation.rewardTextOnly=pipeline!=null && visionDegraded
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
            currentCoroutineContext().ensureActive()
            AgentState.log("${step+1}/${AgentLimits.MAX_STEPS} • Telefon ekranı inceleniyor")
            val recent=verifiedScreen
            var screen = if(recent!=null && android.os.SystemClock.elapsedRealtime()-verifiedAt<400 &&
                !service.agentInForeground() && ScreenConsistency.signature(service.snapshot())==ScreenConsistency.signature(recent)) recent else observation.await()
            actions.requireTargetPackage(screen)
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
                        AgentState.log("Görev paneli kapatma denemesi • API isteği: 0")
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
            if(pipeline!=null && !GameInterruptionDismissal.foregroundInvitation(screen)) interruptions.candidate(command,screen)
            val preview = RewardProposal(command,screen,memory.rewardCoverage.context(),localRewards,localNavigation,interruptions,pipeline)
            if(pipeline!=null && preview.coveringLayer && preview.detector==null) {
                trace?.blocked(RoutineTrace.Block.BLOCKING_OVERLAY)
                if(consecutiveLocalMisses++<3) {
                    delay(350)
                    return@repeat
                }
                stopBeforeCloud("Ön plan penceresi örtüyor; güvenli bir kapatma doğrulanamadı")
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
                    AgentState.log(if(pipeline.receipts > 0) "Tüm ödül alanları ve yeni ödüller doğrulandı" else "Tüm ödül alanları doğrulandı; alınacak ücretsiz ödül kalmadı")
                    return TaskResult.SUCCESS
                }
                val grok = model.providerForDecision()
                if (grok == null) {
                    if (!localRewardRun) error("Deneme istek sınırına ulaşıldı; görev tamamlanmadı")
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
                    stopBeforeCloud("Model kota beklemesi görev süresini aşıyor")
                    return outcome
                }
                check(quotaWait<remainingTime) {"Groq kota beklemesi ${(quotaWait+999)/1000} saniye; bu görevde kalan süreden uzun. Görev tamamlanmadı; sonuçlar korunuyor."}
                try {grok.awaitReady(pendingVisual)}
                catch(e:com.universal.agent.grok.QuotaWaitInterrupted) {
                    AgentState.log("Kota beklemesi yerel davet için kesildi • Groq isteği: 0")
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
            val pendingFrame=pendingImageFrame
            if(com.universal.agent.grok.GroqImageBudget.pending(input) && pendingFrame!=null &&
                (pendingFrame.pkg!=screen.getString("package") || pendingFrame.window!=screen.getInt("windowId"))) {
                com.universal.agent.grok.ResponsesHistory.dropSentImages(input);pendingImageFrame=null
            }
            val taskAutoImages = model.ready && !visionDegraded && settings.imageConsent &&
                (taskImagesApproved || settings.automaticTaskImages) && ProviderFactory.visionSupported(settings)
            if(taskAutoImages && !localNavigation.needsCatalogReturn(command,screen,memory.rewardCoverage.context()) && !localNavigation.needsResolvedAreaReturn(command,screen,memory.rewardCoverage.context()) && localRewards.candidate(command,screen)==null && localNavigation.candidate(command,screen,memory.rewardCoverage.context())==null && localNavigation.scrollCandidate(command,screen,memory.rewardCoverage.context())==null && !interruptions.candidate(command,screen) && screen.optString("observationMode")=="on-device OCR" &&
                (ScreenImagePolicy.captureAutomatically(command,screen,needsVisualRecovery,preferTextObservation) || (TaskMemory.requiresRewardCoverage(command) && memory.rewardCoverage.needsOverview(screen))) &&
                !com.universal.agent.grok.GroqImageBudget.pending(input)) {
                val corner=navigationCorner
                val captured=actions.execute(if(corner==null) "get_screen" else "inspect_navigation",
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
            val enabledFunctions by lazy { JSONArray(enabledTools.map { it.agentFunction() }) }
            val proposal = RewardProposal(command,screen,memory.rewardCoverage.context(),localRewards,localNavigation,interruptions,pipeline)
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
            val returnToLobby=proposal.returnToLobby
            val cancelExit=proposal.cancelExit
            val acknowledgeReceipt=proposal.acknowledgeReceipt
            val closePromotion=proposal.closePromotion
            val claimShopReward=proposal.claimShopReward
            val declineInterruption=proposal.declineInterruption
            val choosingReason=proposal.choosingReason
            val sendingReason=proposal.sendingReason
            val closingReply=proposal.closingReply
            val dismissInterruption=proposal.dismissInterruption
            val rule = if (pipeline != null && proposal.detector != null) requireRule(pipeline,proposal.detector,screen) else null
            val response = if(proposal.detector != null) {
                consecutiveLocalMisses=0
                if(dismissInterruption) interruptions.markAttempt(screen) else if(resolvedReturn) localNavigation.markResolvedAreaReturned(screen,memory.rewardCoverage.context()) else if(catalogReturn) localNavigation.markCatalogReturned(screen,memory.rewardCoverage.context())
                val localArgs=checkNotNull(proposal.arguments)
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
                if (pipeline != null && (pipeline.receipts > 0 || !singleReward) && memory.rewardCoverage.canFinishLocalSweep(pipeline.unconfirmedNavigation, pipeline.unconfirmedClaim)) {
                    AgentState.log(if(pipeline.receipts > 0) "Tüm ödül alanları ve yeni ödüller doğrulandı" else "Tüm ödül alanları doğrulandı; alınacak ücretsiz ödül kalmadı")
                    return TaskResult.SUCCESS
                }
                val grok = model.providerForDecision()
                if (grok == null) {
                    if (!localRewardRun) error("Deneme istek sınırına ulaşıldı; görev tamamlanmadı")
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
                        visionDegraded=true;observation.rewardTextOnly=pipeline!=null;protocolRecoveries=0;needsVisualRecovery=false;navigationCorner=null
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
                return outcome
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
            val currentScreen = observation.await()
            actions.requireTargetPackage(currentScreen)
            if(currentScreen.optString("package")==screen.optString("package") &&
                currentScreen.optInt("windowId")==screen.optInt("windowId")) {
                currentScreen.put("rewardAreaIdentity",screen.optString("rewardAreaIdentity"))
                if(pipeline==null) currentScreen.put("rewardTextOnly",screen.optBoolean("rewardTextOnly"))
            }
            actions.rejectRestrictedScreen(currentScreen)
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
                AgentState.log("Ödül kapsam kaydı • ${if(audit.optBoolean("ok")) args.optString("area")+": "+args.optString("status") else audit.optString("error")}")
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
                AgentState.log("Ücretsiz görev listesi yerel kaydırılıyor • Groq isteği: 0")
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
                    AgentState.log("Görsel hedef kontrolü • örnek=${difference?.samples ?: 0}, ortalama fark=${difference?.meanDelta ?: -1}, değişen oran=${difference?.changedFraction ?: -1}")
                }
                AgentState.log("Bekleme sırasında ekran değişti; eski ekran için seçilen işlem uygulanmadı")
                input.put(JSONObject().put("type", "function_call_output").put("call_id", action.getString("call_id")).put("output", "{\"ok\":false,\"error\":\"Screen changed while waiting. No action executed. If OCR lacks the navigation icon or the same coordinate action keeps being rejected, use get_screen to observe it rather than guessing another coordinate. Plan from the next fresh observation.\"}"))
                return@repeat
            }
            val forbiddenRewardAction=if(name=="tap" && visualTarget!=null) FreeRewardGuard.rejectionForVisualTarget(command,visualTarget,currentScreen)
                else FreeRewardGuard.rejection(command,name,args,currentScreen)
            if(forbiddenRewardAction!=null) {
                trace?.blocked(RoutineTrace.Block.FREE_ACTION_REJECTED)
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
                trace?.blocked(RoutineTrace.Block.INEFFECTIVE_REPEAT)
                needsVisualRecovery=true;executor.recoveryCellGuides=true
                if(name=="press_back") navigationCorner="top_left"
                check(replans++ < 2) { "Alternatif planlara rağmen aynı etkisiz işlem tekrarlandı; görev durdu" }
                AgentState.log("Aynı ekranda aynı işlem tekrarlandı; yeniden dokunmadan alternatif plan isteniyor")
                input.put(JSONObject().put("type","function_call_output").put("call_id",action.getString("call_id"))
                    .put("output","{\"ok\":false,\"error\":\"This same action on this same screen already had no effect. Do not repeat it. Use another actual clickable control or navigation. Check read-only state and completed receipts; if the goal was already applied, go to its result screen and finish.\"}"))
                return@repeat
            }
            val coverageIssue=if(visionDegraded) "Screenshot perception failed; unresolved visual checks remain. Report verified=false and missing areas." else if(TaskMemory.requiresRewardCoverage(command)) memory.rewardCoverage.completionIssue(TaskMemory.requiresClearedRewardBadges(command)) else null
            if(name=="finish_task" && args.optBoolean("verified") && pipeline != null && (pipeline.receipts == 0 || pipeline.unconfirmedNavigation || pipeline.unconfirmedClaim)) {
                stopBeforeCloud("Bu çalıştırmada kazanılan yeni ödül doğrulanmadı")
                return outcome
            }
            if(name=="finish_task" && args.optBoolean("verified") && coverageIssue!=null) {
                if(unsupportedCompletions++>=2) {AgentState.log("Tamamlanamadı: Ödül bölümlerinin tamamı doğrulanmadı.");return outcome}
                AgentState.log("Eksik ödül kapsamı; erken başarı bildirimi reddedildi")
                input.put(JSONObject().put("type","function_call_output").put("call_id",action.getString("call_id"))
                    .put("output",JSONObject().put("ok",false).put("error",coverageIssue).toString()))
                return@repeat
            }
            if(name=="finish_task" && args.optBoolean("verified") && TaskMemory.requiresRewardReceipt(command) && !memory.hasRewardReceipt() &&
                !TaskMemory.requiresRewardCoverage(command)) {
                if(unsupportedCompletions++>=2) {AgentState.log("Tamamlanamadı: Ödülün alındığını gösteren bir sonuç gözlenmedi; başarı bildirimi reddedildi.");return outcome}
                AgentState.log("Ödül alındı kanıtı yok; modelin erken başarı bildirimi reddedildi")
                input.put(JSONObject().put("type","function_call_output").put("call_id",action.getString("call_id"))
                    .put("output",JSONObject().put("ok",false).put("error","No observed claimed/received reward receipt exists. Progress 1/1 or 2/2 means eligible, NOT already claimed. Event countdowns are not claim cooldowns. Inspect the actual free collect/claim button, tap it and verify the receipt. If you cannot verify it, finish_task verified=false with an honest incomplete report; never invent success.").toString()))
                return@repeat
            }
            AgentState.log("${step+1}/${AgentLimits.MAX_STEPS} • Araç: $name")
            if(name=="inspect_target") executor.bindInspection(screen,args.getString("id"))
            val claimTarget=observedTarget?.takeIf {localRewardRun && name=="tap" &&
                (rule?.detector?.proof == "reward" || claimShopReward || resourceClaim || surpriseId==DailySurprisePixels.CHEST ||
                    FreeRewardGuard.bulkClaimCaption(it.optString("text").ifBlank {it.optString("description")}))}
            val priorReceipts = claimTarget?.let {memory.rewardReceiptIdentities()}
            if (rule != null && pipeline != null) {
                check(name == rule.detector.action && pipeline.match(rule.detector,currentScreen) == rule) {
                    "İşlemden önce ekran değişti. Akış durduruldu."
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
            if (name == "finish_task") {
                check(result.optBoolean("ok")) { result.optString("error") }
                outcome = if (result.optBoolean("verified")) TaskResult.MODEL_ASSESSED else TaskResult.PARTIAL_SUCCESS
                // Model assessment is labelled explicitly; local system only verifies action receipts/screens.
                AgentState.log((if (result.optBoolean("verified")) "Model değerlendirmesi: " else "Tamamlanamadı: ") + result.optString("summary") + " • Kanıt: " + result.optString("evidence"))
                return outcome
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
                val gatedNavigation=rule!=null && com.universal.agent.routine.RewardArrival.isNavigation(rule.detector)
                if(!gatedNavigation) memory.rewardCoverage.recordNavigation(name,recordedArgs,screen)
                if(!gatedNavigation && (taskListScroll==null || name!="swipe")) localNavigation.record(name,recordedArgs,screen,memory.rewardCoverage.context())
                val changesScreen=name in setOf("tap","tap_sequence","swipe","long_press","press_back","press_home","launch_app","open_settings","open_file","type_text")
                var after=observation.await(if(changesScreen) screen else null)
                if(name=="tap" && result.optBoolean("accepted") && visualTarget?.optString("navigationCorner")=="left_edge" && visualTarget.optString("role") in setOf("navigate","unknown"))
                    memory.rewardCoverage.recordOuterNavigation(screen,after,visualTarget.getInt("x"),visualTarget.getInt("y"))
                if(!gatedNavigation && localCategory!=null && result.optBoolean("accepted") && visualPoint!=null)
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
                            AgentState.log("Ücretsiz görev hakkı artışı doğrulandı • API isteği: 0")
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
                        stopBeforeCloud("Geri dönüşten sonra ana lobi doğrulanamadı; kırmızı nokta denetimi eksik")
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
                        AgentState.log("Yeni ödül kanıtı doğrulandı • Toplam: "+pipeline.receipts)
                    } else if (!proof && rule.detector.proof in setOf("reward","collection")) {
                        if (accepted && rule.detector == Detector.BULK && observedTarget != null &&
                            RewardTaskRows.bulkClearedWithoutReceipt(screen,after,observedTarget)) {
                            run.event("rewardReceipt",SystemClock.elapsedRealtime(),"unconfirmed_bulk_cleared")
                            AgentState.log("Görev satırı değişti; ödül kanıtı yok. Aynı düğmeye tekrar basılmayacak.")
                        } else {
                            stopBeforeCloud("İşlem sonrası beklenen ödül veya etkinlik ekranı doğrulanamadı")
                            return outcome
                        }
                    }
                }
                if(pipeline == null && name in setOf("tap","tap_sequence") && TaskMemory.requiresRewardReceipt(command)) {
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
