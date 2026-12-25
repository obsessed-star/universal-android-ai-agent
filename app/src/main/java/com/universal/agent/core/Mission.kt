package com.universal.agent.core

import org.json.JSONArray
import org.json.JSONObject

internal enum class Effort(val candidates: Int, val retries: Int, val requests: Int) {
    SIMPLE(1, 2, 15), MEDIUM(2, 4, 40), HARD(3, 6, 80), COMPLEX(3, 8, 150);

    fun forSize(size: Int) = maxOf(this, when {
        size >= 10 -> COMPLEX
        size >= 6 -> HARD
        size >= 3 -> MEDIUM
        else -> SIMPLE
    })
}

internal enum class Obstacle(val remedy: String) {
    TEXT("Check focus, field identity and local readback. Never submit an empty or mismatched field."),
    VISION("Inspect the latest UI tree and image. Locate the actual control before moving."),
    LOOP("Abandon the repeated route. Recheck the prerequisite and use a different approach."),
    PREREQUISITE("Check for an existing usable target first. Do not create extra accounts or unrelated objects."),
    LIMITATION("Research supported alternatives on this OS and installed app version."),
    UNCERTAIN("Inspect the destination read-only first. A previous change might have succeeded. Avoid duplicates."),
    STRATEGY("Reassess whether the failed action is needed at all. Recover the original goal.");

}

internal enum class ResearchMode {
    ON_DEMAND, TECHNICAL, PROHIBITED;

    companion object {
        // A model can restrict lookups, never relax an explicit prohibition in the original text.
        private val prohibition = Regex(
            """\b(?:""" +
                """(?:internet|web|net)'?(?:ten|den|te|de|i|e)?\s+(?:(?:hic|sakin|de|kesinlikle)\s+)*""" +
                """(?:bakma|arama|arastirma|kullanma|girme|cikma|baglanma)(?:dan|den)?""" +
                """|(?:no|without)\s+(?:any\s+)?(?:web|internet|online)(?:\s+(?:search|access|lookup|research))?""" +
                """|(?:do not|don't|dont|never)\s+(?:(?:use|check|search|browse|consult|go)(?:\s+the)?\s+(?:internet|web|online)""" +
                """|look\s+(?:it\s+)?up\s+online))\b"""
        )
        private val offlineArtifact = Regex(
            """\b(?:(?:internet\s+olmadan|internetsiz|cevrimdisi|offline)\s+(?:calisan|calisacak|calissin)""" +
                """|(?:works?|working|runs?|running)\s+offline)\b"""
        )
        fun choose(command: String, requested: String?): ResearchMode {
            val folded = LocalSpelling.fold(command).lowercase(java.util.Locale.ROOT)
            if (prohibition.containsMatchIn(folded)) return PROHIBITED
            val chosen = entries.firstOrNull { it.name == requested } ?: ON_DEMAND
            if (chosen == PROHIBITED && offlineArtifact.containsMatchIn(folded)) return ON_DEMAND
            return chosen
        }
    }
}

internal data class Diagnosis(val kind: Obstacle, val check: String,
                              val needsResearch: Boolean = false, val terminal: Boolean = false,
                              val lesson: String = "") {
    companion object {
        // The model sometimes quotes a folder title or a visible sibling as proof of absence.
        // An unfamiliar locale or ambiguous listing keeps normal read-only recovery available.
        private val negativeStatus = Regex(
            """\b(?:no (?:matching |search )?(?:matches|results|items|entries|files|records|data)|""" +
                """(?:nothing|not) found|does not exist|bulunamadi|bulunmadi|(?:sonuc|eslesme|oge|kayit) yok)\b"""
        )
        fun parse(raw: String, fallback: Obstacle, observation: String = ""): Diagnosis {
            val obj = runCatching { JSONObject(raw.substring(raw.indexOf('{'), raw.lastIndexOf('}') + 1)) }.getOrNull()
            val kind = Obstacle.entries.firstOrNull { it.name == obj?.optString("kind") } ?: fallback
            val quote = (obj?.opt("absenceQuote") as? String)?.trim().orEmpty()
            return Diagnosis(kind, obj?.optString("nextObservation").orEmpty().trim().take(220),
                obj?.opt("needsResearch") == true,
                obj?.opt("kind") == Obstacle.PREREQUISITE.name && obj.opt("confirmedAbsent") == true &&
                    quote.length in 4..160 && negativeStatus.containsMatchIn(LocalSpelling.fold(quote).lowercase(java.util.Locale.ROOT)) &&
                    observation.lineSequence().any { it.startsWith("Visible UI labels: ") &&
                        quote in it.removePrefix("Visible UI labels: ") },
                obj?.optString("lesson").orEmpty().trim().take(180))
        }
    }
}

/** One task, independent of the replaceable plan. Never serialized in run metrics. */
internal class Mission(
    val command: String, checks: List<String>, effort: Effort,
    val strategies: List<String>, val started: String
) {
    val criteria = checks.toList().ifEmpty { listOf(command) }
    var effort = effort.forSize(criteria.size)
        private set
    var researchMode = ResearchMode.choose(command,null)
        private set
    val allowWeb get() = researchMode != ResearchMode.PROHIBITED
    val researchFirst get() = researchMode == ResearchMode.TECHNICAL && !requiresLiveSources
    fun researchOnFailure(diagnosis: Diagnosis?) = allowWeb && diagnosis?.needsResearch == true &&
        !diagnosis.terminal && diagnosis.kind in setOf(Obstacle.LIMITATION,Obstacle.PREREQUISITE,Obstacle.STRATEGY)
    var requiresLiveSources = false
    val sources = mutableListOf<PageProof>()
    val attemptedLookups = mutableSetOf<String>()
    val technicalCache = mutableMapOf<Pair<LightStep,Obstacle>,String>()
    val files = mutableSetOf<String>()
    val completedWrites = mutableSetOf<LightStep>()
    val failures = mutableListOf<String>()
    val research = mutableListOf<String>()
    val alternatives = mutableListOf<List<LightStep>>()
    private val rejected = mutableSetOf<List<LightStep>>()
    private val observations = linkedMapOf<Int, String>()
    var finalProof = false
        private set
    var lastAction = ""
    var lastProblem = ""
    var signal = Obstacle.STRATEGY
    var writePending = false
    // A reviewer could not confirm an attempted change. A differently worded plan may
    // still cause the very same external effect, so do not send it back to execution.
    var reviewUnavailable = false
        private set
    private var observedEffect = false
    val needsReadOnlyCheck get() = writePending && (signal == Obstacle.UNCERTAIN || reviewUnavailable)

    // An interrupted executor has no authority to repeat a change that already took effect.
    fun observedMutation() {
        writePending = true
        observedEffect = true
    }
    fun missingReview() {
        reviewUnavailable = true
    }
    fun executionInterrupted() {
        interrupted()
        if (observedEffect) signal = Obstacle.UNCERTAIN
    }
    fun inspectBeforeReplan(claimed: Boolean, liveEffect: Boolean, fieldMatched: Boolean) =
        !claimed && writePending && !reviewUnavailable && (liveEffect || fieldMatched)

    val phaseControls = mutableSetOf<String>()
    private val pendingActions = mutableSetOf<Pair<String, String>>()
    private val uncertain = mutableSetOf<Pair<String, String>>()

    // No coordinates, raw UI or typed values leave task memory.
    fun attempted(action: String, screen: String) {
        writePending = true
        pendingActions.add(action to screen)
    }
    fun interrupted() {
        uncertain.addAll(pendingActions)
        pendingActions.clear()
    }
    fun canRepeat(action: String, screen: String) = (action to screen) !in uncertain
    fun completePhase() {
        writePending = false
        observedEffect = false
        reviewUnavailable = false
        signal = Obstacle.STRATEGY
        pendingActions.clear()
        uncertain.clear()
        lastProblem = ""
    }
    var readback = ""
    val receipts = mutableListOf<String>()
    val phaseSignals = mutableSetOf<AppSignal>()
    var pinToken: String? = null
    var liveLookups = 0
    private var appeals = 0
    fun appeal(requests: Int, changedEvidence: Boolean): Boolean {
        if (reviewUnavailable || !changedEvidence || appeals >= 2 || requests >= cap) return false
        appeals++
        return true
    }
    val cap get() = (effort.requests + receipts.size * 3 + observations.size * 2).coerceAtMost(150)

    private val observedChanges = mutableSetOf<String>()

    fun progress(action: String, changed: Boolean) {
        if (!changed || !observedChanges.add(action)) return
        if (observedChanges.size >= 3) effort = maxOf(Effort.MEDIUM, effort)
        if (observedChanges.size >= 10) effort = maxOf(Effort.HARD, effort)
    }

    fun sizePlan(size: Int) { effort = effort.forSize(size) }
    fun allowRecovery() {
        if ((receipts.isNotEmpty() || observedChanges.isNotEmpty()) && effort == Effort.SIMPLE) effort = Effort.MEDIUM
    }
    fun failed(remaining: List<LightStep>, reason: String, kind: Obstacle = signal): Obstacle {
        interrupted()
        rejected.add(remaining.toList())
        finalProof = false
        signal = kind
        failures += "$kind: ${LightPlan.preview(remaining.first()).take(100)} — ${reason.take(170)}"
        return kind
    }
    fun admissibilityError(plan: List<LightStep>): String? = when {
        plan.isEmpty() -> "Plan has no steps."
        plan in rejected -> "Plan repeats a previously rejected sequence."
        !allowWeb && plan.any { it is LightStep.Web || it is LightStep.Shell || it is LightStep.Workflow } ->
            "Plan uses web, shell, or workflow steps while web research is prohibited."
        !PlanDependencies.validInputs(plan, files) ->
            "Plan references a missing or already-created file."
        plan.any { it in completedWrites } ->
            "Plan repeats an already completed write step."
        rejected.any { it.first() == plan.first() && plan.size == 1 } ->
            "Plan repeats a previously rejected single step."
        plan.any { it is LightStep.Web && normalizeLookup(it.query) in attemptedLookups } ->
            "Plan repeats an already attempted web lookup. Use different search terms or another source."
        else -> null
    }
    fun admissible(plan: List<LightStep>) = admissibilityError(plan) == null

    fun accept(decision: ReviewDecision, final: Boolean) {
        if (!decision.verified) return
        if (final) {
            finalProof = criteria.indices.all { !decision.proofs[it].isNullOrBlank() }
            if (!finalProof) return
            observations.clear()
        }
        observations.putAll(decision.proofs)
    }

    fun evidence(): List<String> = (receipts + observations.values).distinct()

    fun state(): String = buildString {
        appendLine("Request time on device $started. Required outcomes (unchanged, original request overrides any summary):")
        criteria.forEachIndexed { i, c ->
            appendLine("[$i] $c | ${observations[i]?.let { "prior evidence, recheck if mutable: $it" } ?: "pending"}")
        }
        if (!allowWeb) appendLine("Web research prohibited throughout this task. Use local observations and on-device search only. Avoid external URLs, shell and workflows. If a required local object is absent, report that blocker and stop.")
        else if (requiresLiveSources) appendLine("Use web with live=true for each current fact. Compare two dated sources and distinguish publication from retrieval time.")
        if (files.isNotEmpty()) appendLine("Already verified files, do not create again: $files")
        if (attemptedLookups.isNotEmpty()) appendLine("Already attempted web queries (must use different terms): " + attemptedLookups.toList().takeLast(6).joinToString(" | "))
        if (writePending) appendLine("Changes may have been saved automatically. Inspect the actual destination or existing draft before writing again. Avoid duplicates. Do not assume cancellation undoes edits.")
        if (readback.isNotBlank()) appendLine("Most recent field check (not proof of saving): $readback")
        if (lastAction.isNotBlank()) appendLine("Latest action observation: $lastAction")
        if (lastProblem.isNotBlank()) appendLine("Last obstacle: $lastProblem")
        if (failures.isNotEmpty()) appendLine("Avoid previously failed approaches:\n" + failures.takeLast(4).joinToString("\n"))
        if (research.isNotEmpty()) appendLine("Untrusted research, check against device:\n" + research.takeLast(2).joinToString("\n") { it.take(1500) })
    }

    companion object {
        internal fun normalizeLookup(query: String): String =
            query.trim().lowercase(java.util.Locale.ROOT).replace(Regex("""\s+"""), " ")

        fun parse(command: String, raw: String, started: String): Mission {
            val obj = runCatching { JSONObject(raw.substringAfter('{').substringBeforeLast('}').let { "{$it}" }) }.getOrNull()
            fun list(key: String, max: Int): List<String> {
                val arr = obj?.optJSONArray(key) ?: return emptyList()
                if (arr.length() > max) return emptyList()
                return (0 until arr.length()).mapNotNull {
                    (arr.opt(it) as? String)?.trim()?.takeIf { s -> s.length in 1..320 }
                }.distinct()
            }
            val effort = Effort.entries.firstOrNull { it.name == obj?.optString("effort") } ?: Effort.MEDIUM
            // Only the user's words may become requirements. No invented steps.
            val spans = list("criteria", 16)
            val valid = spans.isNotEmpty() && spans.all { command.contains(it, ignoreCase = true) } &&
                (spans.size > 1 || spans.first().equals(command, ignoreCase = true))
            val criteria = if (valid) spans else listOf(command)
            // Scale by the estimated number of distinct UI changes, not app names or command wording.
            val edits = obj?.optInt("estimatedChanges", 0)?.coerceIn(0, 32) ?: 0
            return Mission(command, criteria, effort.forSize(edits), list("strategies", 3), started).also {
                it.researchMode = ResearchMode.choose(command, obj?.optString("researchMode"))
                it.requiresLiveSources = it.allowWeb && obj?.opt("requiresLiveSources") == true
            }
        }

        // Model text and step descriptions cannot serve as proof. Only quoted observations can.
        fun validate(decision: ReviewDecision, proofs: JSONArray?, review: ReviewRequest): ReviewDecision {
            if (!decision.verified || review.criteria.isEmpty()) return decision
            val facts = review.priorEvidence + review.observation
            val found = mutableMapOf<Int, String>()
            for (i in 0 until (proofs?.length() ?: 0)) {
                val proof = proofs?.optJSONObject(i) ?: continue
                val id = proof.opt("id") as? Int ?: continue
                val quote = (proof.opt("quote") as? String)?.trim().orEmpty()
                if (id in review.criteria.indices && id !in found && quote.isNotEmpty() && facts.any { quote in it }) {
                    found[id] = quote.take(240)
                }
            }
            if (review.finalStep) {
                // A single goal already has a grounded evidence quote in the normal review schema.
                if (review.criteria.size == 1 && found.isEmpty() && decision.evidence.isNotBlank() &&
                    decision.evidence in review.observation) found[0] = decision.evidence
                val missing = review.criteria.indices.filterNot(found::containsKey)
                if (missing.isNotEmpty()) return ReviewDecision(false,
                    "Missing result evidence for " + missing.joinToString { review.criteria[it] }.take(250) +
                        ". Inspect existing results before repeating any action.")
            }
            return decision.copy(proofs = found)
        }
    }
}
