package com.universal.agent.core

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

enum class TaskResult(val label: String) {
    SUCCESS("Verified"),
    PARTIAL_SUCCESS("Partial result"),
    FAILED("Failed"),
    TIMEOUT("Timed out"),
    APPROVAL_EXPIRED("Approval expired"),
    UNSAFE_STATE("Blocked for safety"),
    HUMAN_INTERVENTION_REQUIRED("Your input is required"),
    PERMISSION_REVOKED("Access changed"),
    SESSION_EXPIRED("Session ended"),
    CANCELLED("Stopped"),
    MODEL_ASSESSED("Model assessment")
}

/** A completed task's outcome, separate from later app/session notices. */
internal data class TaskCompletion(val result: TaskResult, val summary: String) {
    val title: String
        get() = if (result == TaskResult.HUMAN_INTERVENTION_REQUIRED) "Action incomplete" else result.label

    companion object {
        fun recover(name: String, summary: String, wasRunning: Boolean): TaskCompletion? {
            if (wasRunning) return TaskCompletion(TaskResult.CANCELLED,
                "Zerage closed during the previous task and did not resume it automatically. Last status: $summary")
            return TaskResult.entries.firstOrNull { it.name == name }?.let { TaskCompletion(it, summary) }
        }
    }
}

internal class TaskFailure(val result: TaskResult, message: String) : IllegalStateException(message)

/** A recoverable stop after verified local steps is partial; security and session outcomes keep their labels. */
internal fun resultAfterTaskFailure(explicit: TaskResult?, verifiedSteps: Int, isLocalSequence: Boolean): TaskResult = when {
    explicit == TaskResult.HUMAN_INTERVENTION_REQUIRED && isLocalSequence && verifiedSteps > 0 -> TaskResult.PARTIAL_SUCCESS
    explicit != null -> explicit
    verifiedSteps > 0 -> TaskResult.PARTIAL_SUCCESS
    else -> TaskResult.FAILED
}
internal class ActionDeclined : kotlinx.coroutines.CancellationException("You declined the action")

/** UI-only results for one multi-step local run. The diagnostic report still stores counts and event codes only. */
internal class LocalRunProgress(private var total: Int) {
    private var started = 0
    private val verified = mutableListOf<String>()

    fun begin() { started++ }

    fun replanned(newTotal: Int) {
        total = newTotal
        started = verified.size
    }

    fun complete(summary: String) { verified.add(summary) }

    fun interrupted(reason: String): String = buildList {
        add("${verified.size}/$total steps verified")
        addAll(verified)
        add(if (started > verified.size) "Step $started incomplete: $reason" else reason)
        val notStarted = total - started
        if (notStarted > 0) add("Steps not started: $notStarted")
    }.joinToString(" • ")
}

internal class TaskRun(
    val sessionId: UUID,
    val workflowId: UUID?,
    private val model: String?,
    private val startedAt: Long,
    private val timestamp: Long
) {
    internal val runId = UUID.randomUUID()
    private val events = JSONArray()
    private var retries = 0
    private var rejectedActions = 0
    private var checks = 0
    private var failedChecks = 0
    private var corrections = 0
    private var appealOpen = false
    var mission: Mission? = null
    var workflowsEnabled = true
    val network = ProviderCallCounter()
    var requests = 0
        set(value) {
            if (value > (mission?.cap ?: Int.MAX_VALUE)) throw TaskFailure(
                if (verifiedSteps > 0) TaskResult.PARTIAL_SUCCESS else TaskResult.FAILED,
                "Task request budget exhausted. Check existing results before retrying.")
            field = value
        }
    var verifiedSteps = 0
    // In-memory, scoped to one attempt. Never persist raw review evidence in the metrics.
    var lastReview: ReviewDecision? = null
    var incompleteRecording = false
    var localProgress: LocalRunProgress? = null

    fun interrupted(reason: String): String = localProgress?.interrupted(reason) ?: reason

    fun event(name: String, elapsed: Long, state: String) {
        if (name == "replan") retries++
        if (state == "not executed") rejectedActions++
        if (name == "review_appeal") appealOpen = true
        if (name == "independent_review") {
            checks++
            if (state == "rejected") failedChecks++
            if (state == "approved" && appealOpen) corrections++
            appealOpen = false
        }
        if (events.length() < 120) events.put(JSONObject().put("event", name).put("elapsedMs", elapsed - startedAt).put("state", state))
    }

    fun report(result: TaskResult, elapsed: Long): JSONObject =
        JSONObject().put("runId", runId.toString()).put("sessionId", sessionId.toString())
            .put("workflowId", workflowId?.toString() ?: JSONObject.NULL)
            .put("timestampMs", timestamp).put("durationMs", elapsed - startedAt)
            .put("model", model ?: JSONObject.NULL).put("apiRequests", requests).put("verifiedSteps", verifiedSteps)
            .put("checks",checks).put("rejectedChecks",failedChecks).put("resolvedAppeals",corrections)
            .put("replans",retries).put("unexecutedActions",rejectedActions)
            .put("providerCalls",network.used)
            .put("result", result.name).put("events", events)
            .apply { if (model == null) put("tokens", 0).put("apiCost", 0) }
}
