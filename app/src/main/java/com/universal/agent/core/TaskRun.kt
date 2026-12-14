package com.universal.agent.core

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

enum class TaskResult(val label: String) {
    SUCCESS("Doğrulandı"),
    PARTIAL_SUCCESS("Kısmi sonuç"),
    FAILED("Başarısız"),
    TIMEOUT("Süre doldu"),
    APPROVAL_EXPIRED("Onay süresi doldu"),
    UNSAFE_STATE("Güvenlik engeli"),
    HUMAN_INTERVENTION_REQUIRED("İnsan onayı gerekli"),
    PERMISSION_REVOKED("Yetki değişti"),
    SESSION_EXPIRED("Oturum kapandı"),
    CANCELLED("Durduruldu"),
    MODEL_ASSESSED("Model değerlendirmesi")
}

/** A completed task's outcome, separate from later app/session notices. */
internal data class TaskCompletion(val result: TaskResult, val summary: String) {
    val title: String
        get() = if (result == TaskResult.HUMAN_INTERVENTION_REQUIRED) "İşlem tamamlanmadı" else result.label

    companion object {
        fun recover(name: String, summary: String, wasRunning: Boolean): TaskCompletion? {
            if (wasRunning) return TaskCompletion(TaskResult.CANCELLED,
                "Önceki görev uygulama kapanınca kesildi. Orbit göreve otomatik devam etmedi. Son durum: $summary")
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
internal class ActionDeclined : kotlinx.coroutines.CancellationException("Kullanıcı işlemi reddetti")

/** UI-only results for one multi-step local run. The diagnostic report still stores counts and event codes only. */
internal class LocalRunProgress(private val total: Int) {
    private var started = 0
    private val verified = mutableListOf<String>()

    fun begin() { started++ }

    fun complete(summary: String) { verified.add(summary) }

    fun interrupted(reason: String): String = buildList {
        add("${verified.size}/$total adım doğrulandı")
        addAll(verified)
        add(if (started > verified.size) "$started. adım tamamlanmadı: $reason" else reason)
        val notStarted = total - started
        if (notStarted > 0) add("$notStarted adım başlatılmadı")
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
    var requests = 0
    var verifiedSteps = 0
    var localProgress: LocalRunProgress? = null

    fun interrupted(reason: String): String = localProgress?.interrupted(reason) ?: reason

    fun event(name: String, elapsed: Long, state: String) {
        if (events.length() < 120) events.put(JSONObject().put("event", name).put("elapsedMs", elapsed - startedAt).put("state", state))
    }

    fun report(result: TaskResult, elapsed: Long): JSONObject =
        JSONObject().put("runId", runId.toString()).put("sessionId", sessionId.toString())
            .put("workflowId", workflowId?.toString() ?: JSONObject.NULL)
            .put("timestampMs", timestamp).put("durationMs", elapsed - startedAt)
            .put("model", model ?: JSONObject.NULL).put("apiRequests", requests).put("verifiedSteps", verifiedSteps)
            .put("result", result.name).put("events", events)
            .apply { if (model == null) put("tokens", 0).put("apiCost", 0) }
}
