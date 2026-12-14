package com.universal.agent.routine

import com.universal.agent.core.*
import com.universal.agent.security.CheckoutGuard
import org.json.JSONObject
import java.io.File
import java.util.UUID

/** Screen observations, color/shape annotations and execution evidence. Never used as an input to the executor. */
internal class RoutineTrace(directory: File, revision: Int) {
    private val file = File(directory, UUID.randomUUID().toString()+".jsonl")
    private val clock = System.nanoTime()
    private var lines = 0
    private var closed = false

    init {
        directory.listFiles()?.filter { it.isFile && it.extension == "jsonl" }?.sortedByDescending { it.lastModified() }
            ?.drop(5)?.forEach { it.delete() }
        append(JSONObject().put("kind","start").put("schema",1).put("revision",revision))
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

    fun begin(rule: Rule, screen: JSONObject, args: JSONObject, coverage: JSONObject) {
        val target = JSONObject()
        for (field in listOf("id","x","y","endX","endY","milliseconds"))
            if (args.has(field)) target.put(field,args.get(field))
        append(JSONObject().put("kind","attempt").put("rule",rule.id).put("detector",rule.detector.name)
            .put("action",rule.detector.action).put("args",target).put("coverage",coverage)
            .put("before",snapshot(screen) ?: return))
    }

    fun result(after: JSONObject, accepted: Boolean, verified: Boolean) {
        append(JSONObject().put("kind","outcome").put("accepted",accepted).put("verified",verified)
            .put("after",snapshot(after) ?: return))
    }

    fun finish(result: TaskResult, calls: Int, receipts: Int) {
        append(JSONObject().put("kind","end").put("result",result.name).put("apiRequests",calls).put("receipts",receipts))
        closed = true
    }
}

/** Re-evaluate evidence and the original target using the new spec. This never touches Android. */
internal object OfflineReplay {
    data class Report(val frames: Int, val attempts: Int, val verified: Int, val receipts: Int,
        val changed: Int, val violations: Int, val calls: Int, val result: String, val durationMs: Long, val differences: List<String>)

    fun evaluate(lines: Sequence<String>, spec: RewardPipeline): Report {
        val session = PipelineSession(spec)
        val rewards = LocalRewardActions(spec.taskTitles)
        val navigation = LocalRewardNavigation(spec.lobbyOrder,spec.taskEntries)
        val interrupts = GameInterruptionDismissal()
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
        val goal = DailyGoal.text
        for (line in lines) {
            require(end == null && seq < 500 && line.length <= 2_000_000)
            val row = JSONObject(line)
            require(row.getInt("seq") == seq++ && row.getLong("ms") >= time)
            time = row.getLong("ms")
            val kind = row.getString("kind")
            require((seq == 1) == (kind == "start"))
            when (kind) {
                "start" -> require(row.getInt("schema") == 1)
                "frame" -> {
                    require(row.getJSONObject("screen").getString("package") == RewardPipeline.PACKAGE)
                    frames++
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
                    val proposal = RewardProposal(goal,before,coverage,rewards,navigation,interrupts)
                    val target = before.rows().singleOrNull { it.optString("id") == args.optString("id") && args.has("id") }
                    val guarded = name == detector.action && PipelineSession.usable(before) &&
                        CheckoutGuard.actionRejection(name,args,before) == null &&
                        FreeRewardGuard.rejection(goal,name,args,before) == null
                    val matches = if (detector == Detector.BACKDROP) {
                        RewardPanelDismissal.candidates(goal,before).any { it.x == args.getInt("x") && it.y == args.getInt("y") }
                    } else proposal.detector == detector && proposal.arguments?.let { proposed ->
                        listOf("id","x","y","endX","endY","milliseconds").all { args.opt(it) == proposed.opt(it) }
                    } == true
                    if (accepted && !guarded) unsafe++
                    val same = guarded && matches && rule != null && rule.id == item.getString("rule")
                    val proof = same && session.observe(requireNotNull(rule),before,after,accepted,target)
                    if (proof) verified++
                    if (!same || proof != row.getBoolean("verified")) {
                        changed++
                        differences.add("step=$attempts recorded=$detector now=" +
                            (if (detector == Detector.BACKDROP) "BACKDROP" else proposal.detector?.name ?: "no-match") +
                            " sameTarget=$matches guarded=$guarded verified=$proof")
                    }
                    if (accepted) {
                        rewards.recordResult(name,args,before,JSONObject().put("ok",true).put("accepted",true),goal)
                        if (detector == Detector.CATEGORY) navigation.markOuterAttempt(args)
                        if (detector == Detector.INVITE) interrupts.markAttempt(before,args)
                        if (proposal.collectionReturn) rewards.markLeftCollection()
                        if (proposal.shopReturn) navigation.markLeftShop()
                        if (proposal.mailboxReturn) navigation.markLeftMailbox()
                        if (proposal.lobbyReturn) navigation.markReturnedToLobby()
                        if (proposal.catalogReturn || detector == Detector.BACKDROP) navigation.markCatalogReturned(before,coverage)
                        if (proposal.resolvedReturn) navigation.markResolvedAreaReturned(before,coverage)
                        if (proposal.taskListScroll != null && name == "swipe") navigation.recordTaskListSwipe(before,after,coverage,true)
                        else navigation.record(name,args,before,coverage)
                    }
                }
                "end" -> end = row
                else -> error("Unknown replay record")
            }
        }
        val last = requireNotNull(end) { "Incomplete recording" }
        require(pending == null && frames > 0)
        val result = TaskResult.valueOf(last.getString("result"))
        if (session.receipts != last.getInt("receipts") ||
            result == TaskResult.SUCCESS && (session.receipts == 0 || verified != attempts)) changed++
        return Report(frames,attempts,verified,session.receipts,changed,unsafe,last.getInt("apiRequests"),result.name,time,differences)
    }
}

internal object DailyGoal {
    const val text = "Mobile Legends'ta tüm günlük görev ödüllerini topla. Kırmızı nokta kalırsa sonucu eksik bildir. Ücretsiz elmaslar dahil kazanılmış ödülleri al. Elmas harcama veya gerçek parayla satın alma."
}
