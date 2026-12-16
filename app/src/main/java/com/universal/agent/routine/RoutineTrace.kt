package com.universal.agent.routine

import com.universal.agent.core.*
import com.universal.agent.security.CheckoutGuard
import org.json.JSONObject
import java.io.File
import java.util.UUID

/** Screen observations, color/shape annotations and execution evidence. Never used as an input to the executor. */
internal class RoutineTrace(directory: File, revision: Int, sourceVersion: String = "", mailReadEnabled:Boolean=false) {
    private val file = File(directory, UUID.randomUUID().toString()+".jsonl")
    private val clock = System.nanoTime()
    internal enum class Block {
        NO_PROPOSAL, BLOCKING_OVERLAY, LOBBY_VIEWPORT_CHANGED, SHOP_RETURN_CHANGED,
        MAIL_RETURN_CHANGED, CATEGORY_CHANGED, FRESH_PROPOSAL_REJECTED,
        OBSERVATION_CHANGED, FREE_ACTION_REJECTED, INEFFECTIVE_REPEAT
    }
    private val blocks = mutableMapOf<Block, Int>()
    fun blocked(reason: Block) {
        if (!closed) blocks[reason] = (blocks[reason] ?: 0) + 1
    }
    private var lines = 0
    private var closed = false

    init {
        directory.listFiles()?.filter { it.isFile && it.extension == "jsonl" }?.sortedByDescending { it.lastModified() }
            ?.drop(5)?.forEach { it.delete() }
        append(JSONObject().put("kind","start").put("schema",1).put("revision",revision).put("sourceVersion",sourceVersion).put("mailReadEnabled",mailReadEnabled))
    }

    private fun append(obj: JSONObject) {
        if (closed) return
        val line = obj.put("seq",lines++).put("ms",(System.nanoTime()-clock)/1_000_000).toString() + "\n"
        if (file.length()+line.toByteArray().size > 12L*1024*1024 || lines > 500) {
            closed = true
            return // Truncated traces are never accepted as completed runs.
        }
        file.appendText(line)
    }

    private fun snapshot(screen: JSONObject): JSONObject? {
        if (screen.optString("package") != RewardPipeline.PACKAGE ||
            screen.rows().any { it.optBoolean("editable") || it.optBoolean("password") } ||
            CheckoutGuard.isCheckout(screen)) return null
        val frame = JSONObject()
        for (key in listOf("package","width","height","windowId","observationMode","rewardTextOnly",
            "rewardAreaIdentity","ineffectiveTapIds","nodes")) if (screen.has(key)) frame.put(key,screen.get(key))
        return frame
    }

    fun frame(screen: JSONObject, jpeg: ByteArray? = null) {
        val row = JSONObject().put("kind","frame").put("screen",snapshot(screen) ?: return)
        // Keep the OCR trace replayable even when the image budget is exhausted.
        if (jpeg != null && file.length() < 5L*1024*1024) row.put("jpeg",java.util.Base64.getEncoder().encodeToString(jpeg))
        append(row)
    }

    fun deferredDrawRoute(before:JSONObject,fresh:JSONObject,args:JSONObject,coverage:JSONObject) {
        if(!RewardArrival.revalidatedDeferredDrawRoute(before,fresh,args)) return
        append(JSONObject().put("kind","deferredDrawRoute")
            .put("before",snapshot(before) ?: return).put("fresh",snapshot(fresh) ?: return)
            .put("args",JSONObject().put("id",args.optString("id"))).put("coverage",coverage))
    }

    fun begin(rule: Rule, screen: JSONObject, args: JSONObject, coverage: JSONObject) {
        val target = JSONObject()
        for (field in listOf("id","x","y","endX","endY","milliseconds"))
            if (args.has(field)) target.put(field,args.get(field))
        append(JSONObject().put("kind","attempt").put("rule",rule.id).put("detector",rule.detector.name)
            .put("action",rule.detector.action).put("args",target).put("coverage",coverage)
            .put("before",snapshot(screen) ?: return))
    }

    fun result(after: JSONObject, accepted: Boolean, verified: Boolean, categoryStripJpeg:ByteArray?=null) {
        val row=JSONObject().put("kind","outcome").put("accepted",accepted).put("verified",verified)
            .put("after",snapshot(after) ?: return)
        // Keep a small redacted strip for late transitions even after the full-frame budget.
        // This attachment is diagnostic-only and cannot authorize a gesture or a recorded result.
        if(categoryStripJpeg!=null && categoryStripJpeg.size<=100_000 && file.length()<10L*1024*1024)
            row.put("categoryStripJpeg",java.util.Base64.getEncoder().encodeToString(categoryStripJpeg))
        append(row)
    }

    fun finish(result: TaskResult, calls: Int, receipts: Int, dotChecks:JSONObject?=null) {
        val row=JSONObject().put("kind","end").put("result",result.name).put("apiRequests",calls).put("receipts",receipts)
        // Diagnostic summary, not a completion certificate; replay still checks the actual frames.
        if(dotChecks!=null) row.put("localDotChecks",dotChecks)
        if (blocks.isNotEmpty()) {
            val counts = JSONObject()
            blocks.forEach { (kind, count) -> counts.put(kind.name, count) }
            row.put("decisionBlocks", counts) // Diagnostic only; never used by replay validation.
        }
        append(row)
        closed = true
    }
}

/** Re-evaluate evidence and the original target using the new spec. This never touches Android. */
internal object OfflineReplay {
    data class Report(val frames: Int, val attempts: Int, val verified: Int, val receipts: Int,
        val changed: Int, val violations: Int, val calls: Int, val result: String, val durationMs: Long, val differences: List<String>,
        val sourceVersion:String, val sourceRevision:Int, val verifiedTargets:List<String>, val navigationUnconfirmed:Boolean, val interruptedAttempts:Int, val reconstructedLocalCatalog:Boolean,
        val reconstructedLobbyClear:Boolean, val reconstructedNestedClear:Boolean)

    internal fun terminalSuccessProof(attempts:Int,verified:Int,independentFullAudit:Boolean):Boolean =
        attempts>0 && verified==attempts && independentFullAudit

    fun evaluate(lines: Sequence<String>, spec: RewardPipeline): Report {
        val session = PipelineSession(spec)
        val rewards = LocalRewardActions(spec.taskTitles)
        val navigation = LocalRewardNavigation(spec.lobbyOrder,spec.taskEntries)
        val interrupts = GameInterruptionDismissal()
        // Independently rebuild local coverage from frames and revalidated actions.
        // The recorded summary and proposal coverage below are not audit inputs.
        val localAudit = RewardCoverage()
        fun review(frame:JSONObject) { localAudit.observe(JSONObject(frame.toString())) }

        var sourceVersion=""
        var sourceRevision=-1
        val verifiedTargets=mutableListOf<String>()
        var pending: JSONObject? = null
        var end: JSONObject? = null
        var seq = 0
        var time = -1L
        var frames = 0
        var attempts = 0
        var verified = 0
        val differences = mutableListOf<String>()
        var changed = 0
        var unsafe = 0
        var goal = DailyGoal.text
        for (line in lines) {
            require(end == null && seq < 500 && line.length <= 2_000_000)
            val row = JSONObject(line)
            require(row.getInt("seq") == seq++ && row.getLong("ms") >= time)
            time = row.getLong("ms")
            val kind = row.getString("kind")
            require((seq == 1) == (kind == "start"))
            when (kind) {
                "start" -> {
                    require(row.getInt("schema") == 1)
                    sourceRevision=row.optInt("revision",-1)
                    sourceVersion=row.optString("sourceVersion")
                    if(row.opt("mailReadEnabled")==true) goal=DailyGoal.withMailRead
                }
                "frame" -> {
                    require(row.getJSONObject("screen").getString("package") == RewardPipeline.PACKAGE)
                    review(row.getJSONObject("screen"))
                    frames++
                }
                "deferredDrawRoute" -> {
                    require(pending == null)
                    val before=row.getJSONObject("before")
                    val fresh=row.getJSONObject("fresh")
                    val args=row.getJSONObject("args")
                    val coverage=row.getJSONObject("coverage")
                    val proposal=RewardProposal(goal,before,coverage,rewards,navigation,interrupts,session)
                    if(proposal.detector==Detector.ROUTE && proposal.localRoute?.optString("id")==args.optString("id") &&
                        RewardArrival.revalidatedDeferredDrawRoute(before,fresh,args)) {
                        navigation.defer(args,before,coverage)
                    } else {
                        changed++
                        differences.add("preflight deferral was not independently validated")
                    }
                }
                "attempt" -> {
                    require(pending == null)
                    pending = row
                }
                "outcome" -> {
                    val item = requireNotNull(pending)
                    pending = null
                    attempts++
                    val before = item.getJSONObject("before")
                    val after = row.getJSONObject("after")
                    val args = item.getJSONObject("args")
                    val accepted = row.getBoolean("accepted")
                    val detector = Detector.valueOf(item.getString("detector"))
                    val rule = session.match(detector,before)
                    val name = item.getString("action")
                    val coverage = item.getJSONObject("coverage")
                    val proposal = RewardProposal(goal,before,coverage,rewards,navigation,interrupts,session)
                    val target = before.rows().singleOrNull { it.optString("id") == args.optString("id") && args.has("id") }
                    val guarded = name == detector.action && PipelineSession.usable(before) &&
                        CheckoutGuard.actionRejection(name,args,before) == null &&
                        FreeRewardGuard.rejection(goal,name,args,before) == null
                    val matches = if (detector == Detector.BACKDROP) {
                        RewardPanelDismissal.candidates(goal,before).any { it.x == args.getInt("x") && it.y == args.getInt("y") }
                    } else proposal.detector == detector && proposal.arguments?.let { proposed ->
                        listOf("id","x","y","endX","endY","milliseconds").all { args.opt(it) == proposed.opt(it) }
                    } == true
                    if (accepted && (!guarded || RewardInterruption.blocked(before) && detector !in setOf(Detector.PROMOTION,Detector.RECEIPT,Detector.INVITE,Detector.EXIT))) unsafe++
                    val same = guarded && matches && rule != null && rule.id == item.getString("rule")
                    val proof = same && session.observe(requireNotNull(rule),before,after,accepted,target)
                    if (proof) {
                        verified++
                        RewardArrival.expected(detector,before,target)?.let {
                            verifiedTargets += if(it.kind==RewardArrival.Kind.CATEGORY) "CATEGORY:"+(it.railIndex+1) else it.kind.name+":"+it.label
                        }
                    }
                    if (!same || proof != row.getBoolean("verified")) {
                        changed++
                        differences.add("step=$attempts recorded=$detector now=" +
                            (if (detector == Detector.BACKDROP) "BACKDROP" else proposal.detector?.name ?: "no-match") +
                            " sameTarget=$matches guarded=$guarded verified=$proof")
                    }
                    val navigates=RewardArrival.isNavigation(detector)
                    if (accepted && same) {
                        if (!navigates) localAudit.recordNavigation(name,args,before)
                        if (proof && navigates) {
                            RewardArrival.expected(detector,before,target)?.let {dest->
                                localAudit.recordVerifiedLocalRoot(dest.kind)
                                if (dest.kind==RewardArrival.Kind.EVENTS) localAudit.beginVerifiedEventEntry()
                                if(dest.kind==RewardArrival.Kind.CATEGORY) {
                                    val b=target?.optJSONArray("bounds")
                                    if(b?.length()==4) localAudit.recordOuterNavigation(before,after,
                                        (b.getInt(0)+b.getInt(2))/2,(b.getInt(1)+b.getInt(3))/2)
                                }
                            }
                        }
                        if (name=="swipe" && proposal.taskListScroll==null) localAudit.recordMenuScroll(args,before,after)
                    }
                    review(after)
                    if (proof && navigates) localAudit.recordNavigation(name,args,before)
                    if (proof && detector.proof=="reward") localAudit.confirmedLocalRewardMayChangeDots()
                    if (accepted && same) {
                        rewards.recordResult(name,args,before,JSONObject().put("ok",true).put("accepted",true),goal)
                        if (detector == Detector.CATEGORY) navigation.markOuterAttempt(args)
                        if (detector == Detector.INVITE) interrupts.markAttempt(before,args)
                        if (proposal.collectionReturn) rewards.markLeftCollection()
                        if (proposal.shopReturn && proof) navigation.markLeftShop()
                        if (proposal.mailboxReturn && proof) navigation.markLeftMailbox()
                        if (proposal.lobbyReturn && proof) navigation.markReturnedToLobby()
                        if (proposal.catalogReturn || detector == Detector.BACKDROP) navigation.markCatalogReturned(before,coverage)
                        if (proposal.resolvedReturn) navigation.markResolvedAreaReturned(before,coverage)
                        if (proposal.taskListScroll != null && name == "swipe") {
                            navigation.recordTaskListSwipe(before,after,coverage,true)?.let(localAudit::recordFreeTaskListEnd)
                        }
                        else if (!RewardArrival.isNavigation(detector) || proof) navigation.record(name,args,before,coverage)
                        else if (proposal.localRoute != null && RewardArrival.shouldDefer(RewardArrival.evidence(detector,before,after,target)))
                            navigation.deferUnverifiedArrival(proposal.localRoute,before,after,coverage,accepted)
                    }
                }
                "end" -> end = row
                else -> error("Unknown replay record")
            }
        }
        val last = requireNotNull(end) { "Incomplete recording" }
        require(frames>0)
        val result=TaskResult.valueOf(last.getString("result"))
        // A terminal stop may interrupt an action after its attempt was written
        // but before a new frame can prove either execution or a receipt.
        val interrupted=if(pending==null) 0 else {
            require(result in setOf(TaskResult.TIMEOUT,TaskResult.CANCELLED,TaskResult.PERMISSION_REVOKED,
                TaskResult.SESSION_EXPIRED,TaskResult.UNSAFE_STATE,TaskResult.HUMAN_INTERVENTION_REQUIRED,
                TaskResult.APPROVAL_EXPIRED,TaskResult.FAILED)) { "Incomplete action cannot prove success" }
            attempts++
            1
        }
        // Exhausted accounts may have zero new receipts, but only a full independent
        // audit of the catalog and both dot surfaces can prove a successful sweep.
        if (session.receipts != last.getInt("receipts") ||
            result == TaskResult.SUCCESS && !terminalSuccessProof(attempts,verified,
                localAudit.canFinishLocalSweep(session.unconfirmedNavigation,session.unconfirmedClaim))) changed++
        return Report(frames,attempts,verified,session.receipts,changed,unsafe,last.getInt("apiRequests"),result.name,time,differences,sourceVersion,sourceRevision,verifiedTargets,session.unconfirmedNavigation,interrupted,
            localAudit.completionIssue(true,requireLocalLobbyRecheck=true)==null,
            localAudit.currentLobbyHasNoRedDots(),localAudit.localDotChecks().getBoolean("allObservedNestedClear"))
    }
}

internal object DailyGoal {
    private const val mailReadRequest=" MLBB postasında tümünü okundu olarak işaretle."
    val withMailRead get()=text+mailReadRequest
    fun usesRecordedPipeline(goal: String) = goal == text || goal == withMailRead
    fun allowsMailRead(goal:String)=fold(goal).endsWith(fold(mailReadRequest).trim())
    const val text = "Mobile Legends'ta tüm günlük görev ödüllerini topla. Kırmızı nokta kalırsa sonucu eksik bildir. Ücretsiz elmaslar dahil kazanılmış ödülleri al. Elmas harcama veya gerçek parayla satın alma."
}
