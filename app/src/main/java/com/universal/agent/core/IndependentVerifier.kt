package com.universal.agent.core

import android.os.SystemClock
import com.universal.agent.security.CloudPrivacy
import com.universal.agent.storage.SecureSettings
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject

internal data class ReviewRequest(
    val originalGoal: String, val stepGoal: String, val observation: String,
    val actions: List<String>, val claim: String, val completed: List<String>, val finalStep: Boolean
)

internal data class ReviewDecision(val verified: Boolean, val reason: String, val evidence: String = "")

/** A step may advance only after its own review. Replanning never credits the failed attempt. */
internal class VerifiedProgress {
    private val receipts = mutableListOf<String>()
    val completed: List<String> get() = receipts.toList()

    fun confirm(index: Int, goal: String, review: ReviewDecision) {
        check(index == receipts.size) { "A prior step was not verified." }
        if (!review.verified || review.evidence.isBlank()) {
            throw TaskFailure(TaskResult.FAILED, review.reason.ifBlank { "Missing completion evidence." })
        }
        receipts.add(goal.take(150) + " → " + review.evidence.take(240))
    }

    fun finish(expected: Int): TaskResult {
        if (expected < 1 || receipts.size != expected) {
            throw TaskFailure(if (receipts.isEmpty()) TaskResult.FAILED else TaskResult.PARTIAL_SUCCESS,
                "Only " + receipts.size + "/" + expected + " steps were independently verified.")
        }
        return TaskResult.SUCCESS
    }
}

/** Local receipts stay on-device. AI work needs a fresh, separately grounded judgment. */
internal object IndependentVerifier {
    private val secrets = Regex("""(?i)(?:bearer\s+|sk-|AIza|gsk_|ghp_|AQ\.)[\w./+=-]{8,}|(?:password|api[_ -]?key|token|secret)\s*[:=]\s*\S+""")
    private fun clean(value: String, limit: Int) = CloudPrivacy.forProvider(
        JSONObject().put("label", value.take(limit * 2))
    ).optString("label").replace(secrets, "[redacted]").take(limit)

    fun observation(screen: JSONObject): String {
        val facts = linkedSetOf<String>()
        screen.optString("package").takeIf { it.isNotBlank() }?.let { facts.add("Foreground: " + it) }
        val nodes = screen.optJSONArray("nodes")
        for (i in 0 until (nodes?.length() ?: 0)) {
            val node = nodes?.optJSONObject(i) ?: continue
            if (node.optBoolean("password") || node.optBoolean("editable") ||
                !node.optBoolean("visible", true)) continue
            val parts = listOf("text","description","stateDescription").map { node.optString(it).trim() }
                .filter { it.isNotBlank() }.distinct()
            if (parts.isEmpty()) continue
            val state = if (node.optBoolean("checkable")) " checked=" + node.optBoolean("checked") else ""
            facts.add(clean(parts.joinToString(" | "), 160) + state)
            if (facts.size >= 50) break
        }
        return facts.joinToString("\n").take(4000)
    }

    fun localReceipt(step: LightStep, result: String): ReviewDecision {
        // Each of these executors validates its readback, saved file or target before returning.
        val local = step is LightStep.Settings || step is LightStep.Phone || step is LightStep.Chrome ||
            step is LightStep.Local || step is LightStep.Utility
        if (!local || result.isBlank() || result.startsWith("Incomplete:", ignoreCase = true)) {
            return ReviewDecision(false, "The device returned no verified result.")
        }
        return ReviewDecision(true, "Device check passed", result.take(300))
    }

    fun shellSucceeded(result: LocalShellRunner.ShellResult) = !result.timedOut && result.exitCode == 0

    fun canLearn(actions: List<com.universal.agent.storage.RecordedAction>, completeTrace: Boolean): Boolean {
        if (!completeTrace || actions.isEmpty()) return false
        if (actions.all { it.tool in setOf("press_home", "press_back", "wait") }) return false
        return WorkflowVerifier.checkSequenceDurability(actions).durable
    }

    suspend fun checkScreen(
        settings: SecureSettings, run: TaskRun, command: String, screen: JSONObject, actions: List<String>,
        claim: String, originalGoal: String = command, completed: List<String> = emptyList(),
        finalStep: Boolean = true, deviceReceipt: String = ""
    ): ReviewDecision {
        val facts = listOf(clean(deviceReceipt, 1400), observation(screen)).filter { it.isNotBlank() }
            .joinToString("\n")
        val review = ReviewRequest(
            clean(originalGoal, 3000), clean(command, 1000), facts, actions.takeLast(15).map { clean(it, 200) },
            clean(claim, 560), completed.map { clean(it, 300) }, finalStep
        )
        if (!settings.agentReady || !settings.catalogProvider || facts.isBlank()) {
            return ReviewDecision(false, "Independent review unavailable or no observable result. Completion unconfirmed.")
        }
        val selected = settings.forProvider(settings.providerId)
        val model = selected.model
        AgentState.log("Checking the result against the original request…")
        run.requests++
        settings.requests++
        val response = withTimeoutOrNull(25_000L) { RemotePlan().independentlyReview(selected, review) }
        val decision = if (selected.agentReady && selected.model == model && response != null) response
            else ReviewDecision(false, "Independent review unavailable. Completion unconfirmed.")
        run.event("independent_review", SystemClock.elapsedRealtime(),
            if (decision.verified) "approved" else "rejected")
        if (decision.verified) run.lastReview = decision
        return decision
    }
}
