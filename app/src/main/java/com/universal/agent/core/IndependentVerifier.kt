package com.universal.agent.core

import android.graphics.Bitmap
import android.os.SystemClock
import android.util.Base64
import com.universal.agent.control.AgentAccessibilityService
import com.universal.agent.security.CloudPrivacy
import com.universal.agent.storage.SecureSettings
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.io.ByteArrayOutputStream

internal data class ReviewRequest(
    val originalGoal: String, val stepGoal: String, val observation: String,
    val actions: List<String>, val claim: String, val completed: List<String>, val finalStep: Boolean,
    val criteria: List<String> = emptyList(), val priorEvidence: List<String> = emptyList(), val started: String = "", val rejection: String = ""
)

internal data class ReviewDecision(val verified: Boolean, val reason: String, val evidence: String = "", val proofs: Map<Int, String> = emptyMap(),
                                   val readings: List<String> = emptyList()) {
    fun report(fallback: String): String {
        if (!verified) return reason
        return if (readings.isEmpty()) fallback else readings.joinToString(" · ")
    }
}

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
    fun clean(value: String, limit: Int) = CloudPrivacy.forProvider(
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

    fun changedLabels(before: JSONObject, after: JSONObject): String {
        if (!ScopedAppImage.sameWindow(before, after)) return ""
        val old = observation(before).lines().toSet()
        val current = observation(after).lines().toSet()
        val previous = (old - current).take(6)
        val latest = (current - old).take(6)
        if (previous.isEmpty() || latest.isEmpty()) return ""
        return "Earlier: $previous. Latest: $latest".take(1000)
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

    suspend fun captureScreenshotDataUrl(service: AgentAccessibilityService, screen: JSONObject): String? {
        if (CloudPrivacy.blockedScreen(screen)) return null
        val raw = runCatching { service.screenshot() }.getOrNull() ?: return null
        var scaled: Bitmap? = null
        return try {
            val target = if (raw.width > 720) {
                val h = (raw.height.toLong() * 720L / raw.width.toLong()).toInt().coerceAtLeast(1)
                Bitmap.createScaledBitmap(raw, 720, h, true).also { scaled = it }
            } else raw
            val out = ByteArrayOutputStream()
            target.compress(Bitmap.CompressFormat.JPEG, 68, out)
            val bytes = out.toByteArray()
            if (bytes.isEmpty()) null else "data:image/jpeg;base64," + Base64.encodeToString(bytes, Base64.NO_WRAP)
        } catch (_: Exception) {
            null
        } finally {
            scaled?.let { if (it !== raw && !it.isRecycled) it.recycle() }
            if (!raw.isRecycled) raw.recycle()
        }
    }

    suspend fun checkScreen(
        settings: SecureSettings, run: TaskRun, command: String, screen: JSONObject, actions: List<String>,
        claim: String, originalGoal: String = command, completed: List<String> = emptyList(),
        finalStep: Boolean = true, deviceReceipt: String = "", rejection: String = "",
        screenshotDataUrl: String? = null
    ): ReviewDecision {
        val facts = listOf(clean(deviceReceipt, 14_000), observation(screen)).filter { it.isNotBlank() }
            .joinToString("\n")
        val review = ReviewRequest(
            clean(originalGoal, 3000), clean(command, 1000), facts, actions.takeLast(15).map { clean(it, 200) },
            clean(claim, 560), completed.map { clean(it, 400) }, finalStep,
            run.mission?.criteria.orEmpty().map { clean(it, 1000) },
            run.mission?.evidence().orEmpty().map { clean(it, 240) }.filter { it.isNotBlank() },
            run.mission?.started.orEmpty(), clean(rejection,300)
        )
        if (!settings.agentReady || !settings.catalogProvider || facts.isBlank()) {
            if (!settings.agentReady || !settings.catalogProvider) run.mission?.missingReview()
            return ReviewDecision(false, "Independent review unavailable or no observable result. Completion unconfirmed.")
        }
        val selected = settings.forProvider(settings.providerId)
        val model = selected.model
        AgentState.log("Checking the result against the original request…")
        run.requests++
        settings.requests++
        if (rejection.isNotBlank()) run.event("review_appeal",SystemClock.elapsedRealtime(),"fresh_evidence")
        var response = withTimeoutOrNull(25_000L) {
            RemotePlan().independentlyReview(
                selected, review,
                retryProof = {
                    run.requests++
                    settings.requests++
                    run.event("review_retry", SystemClock.elapsedRealtime(), "read_only")
                },
                screenshotDataUrl = screenshotDataUrl
            )
        }
        if (response == null && selected.agentReady && selected.model == model) {
            kotlinx.coroutines.delay(2_000L)
            run.requests++
            settings.requests++
            run.event("review_retry", SystemClock.elapsedRealtime(), "unavailable_retry")
            response = withTimeoutOrNull(25_000L) {
                RemotePlan().independentlyReview(
                    selected, review,
                    retryProof = {
                        run.requests++
                        settings.requests++
                        run.event("review_retry", SystemClock.elapsedRealtime(), "read_only")
                    },
                    screenshotDataUrl = screenshotDataUrl
                )
            }
        }
        if (response == null) {
            val backup = runCatching {
                settings.executionCandidates(true).firstOrNull { it.providerId != selected.providerId && it.agentReady }
            }.getOrNull()
            if (backup != null) {
                run.requests++
                settings.requests++
                run.event("review_retry", SystemClock.elapsedRealtime(), "backup:${backup.providerId}")
                response = withTimeoutOrNull(25_000L) {
                    RemotePlan().independentlyReview(
                        backup, review,
                        retryProof = {
                            run.requests++
                            settings.requests++
                            run.event("review_retry", SystemClock.elapsedRealtime(), "read_only")
                        },
                        screenshotDataUrl = screenshotDataUrl
                    )
                }
            }
        }
        val decision = if (response != null && (selected.agentReady && selected.model == model)) response
            else {
                run.mission?.missingReview()
                ReviewDecision(false, "Independent review unavailable. Completion unconfirmed.")
            }
        run.event("independent_review", SystemClock.elapsedRealtime(),
            if (decision.verified) "approved" else if (run.mission?.reviewUnavailable == true) "unavailable" else "rejected")
        if (decision.verified) {
            if (rejection.isNotBlank()) run.mission?.phaseSignals?.add(AppSignal.RECHECK)
            run.lastReview = decision
            run.mission?.accept(decision, finalStep)
        }
        return decision
    }
}
