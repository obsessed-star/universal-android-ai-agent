package com.universal.agent.storage

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.UUID

data class RecordedAction(
    val tool: String,
    val argsJson: String,
    val targetText: String = "",
    val targetViewId: String = "",
    val targetSequence: List<String> = emptyList()
) {
    fun toJson(): JSONObject = JSONObject()
        .put("tool", tool)
        .put("argsJson", argsJson)
        .put("targetText", targetText)
        .put("targetViewId", targetViewId)
        .also { obj ->
            if (targetSequence.isNotEmpty()) {
                obj.put("targetSequence", JSONArray().apply { targetSequence.forEach { put(it) } })
            }
        }

    companion object {
        fun fromJson(obj: JSONObject): RecordedAction {
            val seqArr = obj.optJSONArray("targetSequence")
            val seq = if (seqArr != null) {
                (0 until seqArr.length()).mapNotNull { i -> seqArr.optString(i).takeIf { it.isNotBlank() } }
            } else {
                emptyList()
            }
            return RecordedAction(
                tool = obj.getString("tool"),
                argsJson = obj.optString("argsJson", "{}"),
                targetText = obj.optString("targetText", ""),
                targetViewId = obj.optString("targetViewId", ""),
                targetSequence = seq
            )
        }
    }
}

data class LearnedWorkflow(
    val id: String,
    val name: String,
    val appPackage: String,
    val appLabel: String,
    val goalKey: String,
    val screenWidth: Int,
    val screenHeight: Int,
    val actions: List<RecordedAction>,
    val useCount: Int = 1,
    val updatedAt: Long = System.currentTimeMillis(),
    val status: String = STATUS_VERIFIED,
    val failCount: Int = 0,
    val templateGoal: String = "",
    val paramSpecs: List<String> = emptyList()
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("name", name)
        .put("appPackage", appPackage)
        .put("appLabel", appLabel)
        .put("goalKey", goalKey)
        .put("screenWidth", screenWidth)
        .put("screenHeight", screenHeight)
        .put("useCount", useCount)
        .put("updatedAt", updatedAt)
        .put("status", status)
        .put("failCount", failCount)
        .put("actions", JSONArray().apply { actions.forEach { put(it.toJson()) } })
        .also { obj ->
            if (templateGoal.isNotBlank()) obj.put("templateGoal", templateGoal)
            if (paramSpecs.isNotEmpty()) {
                obj.put("paramSpecs", JSONArray().apply { paramSpecs.forEach { put(it) } })
            }
        }

    companion object {
        const val STATUS_CANDIDATE = "candidate"
        const val STATUS_VERIFIED = "verified"

        fun fromJson(raw: String): LearnedWorkflow {
            val obj = JSONObject(raw)
            val arr = obj.optJSONArray("actions") ?: JSONArray()
            val list = (0 until arr.length()).mapNotNull { i ->
                arr.optJSONObject(i)?.let(RecordedAction::fromJson)
            }
            val specsArr = obj.optJSONArray("paramSpecs")
            val specs = if (specsArr != null) {
                (0 until specsArr.length()).mapNotNull { i -> specsArr.optString(i).takeIf { it.isNotBlank() } }
            } else {
                emptyList()
            }
            return LearnedWorkflow(
                id = obj.getString("id"),
                name = obj.optString("name", ""),
                appPackage = obj.optString("appPackage", ""),
                appLabel = obj.optString("appLabel", ""),
                goalKey = obj.optString("goalKey", ""),
                screenWidth = obj.optInt("screenWidth", 0),
                screenHeight = obj.optInt("screenHeight", 0),
                actions = list,
                useCount = obj.optInt("useCount", 1),
                updatedAt = obj.optLong("updatedAt", 0L),
                status = obj.optString("status", STATUS_VERIFIED).ifBlank { STATUS_VERIFIED },
                failCount = obj.optInt("failCount", 0),
                templateGoal = obj.optString("templateGoal", ""),
                paramSpecs = specs
            )
        }
    }
}

data class WorkflowMatch(
    val workflow: LearnedWorkflow,
    val bindings: Map<String, String> = emptyMap()
)

/** App-private store for automatically learned, reusable multi-step action workflows. */
class LearnedWorkflowStore(context: Context) {
    private val prefs = context.getSharedPreferences("learned_workflows_v1", Context.MODE_PRIVATE)

    fun list(): List<LearnedWorkflow> = prefs.all.values.mapNotNull { value ->
        (value as? String)?.let { runCatching { LearnedWorkflow.fromJson(it) }.getOrNull() }
    }.sortedByDescending { it.updatedAt }

    fun get(id: String): LearnedWorkflow? =
        prefs.getString(id, null)?.let { runCatching { LearnedWorkflow.fromJson(it) }.getOrNull() }

    fun save(workflow: LearnedWorkflow): LearnedWorkflow {
        val normalizedKey = workflow.goalKey.trim().lowercase(Locale.ROOT)
        if (normalizedKey in TOO_GENERIC_KEYS) {
            return workflow
        }
        val existing = list().firstOrNull {
            it.appPackage.equals(workflow.appPackage, ignoreCase = true) && it.goalKey == workflow.goalKey
        }
        val toSave = if (existing != null) {
            if (shouldPreserveExisting(existing, workflow)) {
                return existing
            }
            val promotedStatus = if (existing.status == LearnedWorkflow.STATUS_VERIFIED) {
                LearnedWorkflow.STATUS_VERIFIED
            } else {
                workflow.status
            }
            workflow.copy(
                id = existing.id,
                useCount = existing.useCount + 1,
                updatedAt = System.currentTimeMillis(),
                status = promotedStatus,
                failCount = 0
            )
        } else {
            val all = list()
            if (all.size >= MAX_WORKFLOWS) {
                prefs.edit().remove(all.last().id).apply()
            }
            workflow.copy(
                id = workflow.id.ifBlank { UUID.randomUUID().toString().take(8) },
                updatedAt = System.currentTimeMillis(),
                failCount = 0
            )
        }
        prefs.edit().putString(toSave.id, toSave.toJson().toString()).apply()
        return toSave
    }

    /** Merge remote verified micro-workflows while preserving their cloud IDs for feedback. */
    fun mergeRemote(remoteList: List<LearnedWorkflow>): Int {
        if (remoteList.isEmpty()) return 0
        val currentAll = list()
        val editor = prefs.edit()
        var merged = 0
        for (remote in remoteList) {
            if (remote.id.isBlank() || remote.actions.isEmpty()) continue
            val normalizedKey = remote.goalKey.trim().lowercase(Locale.ROOT)
            if (normalizedKey in TOO_GENERIC_KEYS) continue
            val sameSlot = currentAll.firstOrNull {
                it.id == remote.id || (
                    it.appPackage.equals(remote.appPackage, ignoreCase = true) &&
                        it.goalKey == remote.goalKey &&
                        it.templateGoal == remote.templateGoal
                    )
            }
            if (sameSlot != null && sameSlot.id != remote.id && sameSlot.useCount >= remote.useCount) {
                continue
            }
            if (sameSlot != null && sameSlot.id == remote.id && sameSlot.failCount > 0) {
                continue
            }
            if (sameSlot != null && sameSlot.id != remote.id) {
                editor.remove(sameSlot.id)
            }
            val clean = remote.copy(
                status = LearnedWorkflow.STATUS_VERIFIED,
                failCount = 0,
                updatedAt = if (remote.updatedAt > 0L) remote.updatedAt else System.currentTimeMillis()
            )
            editor.putString(clean.id, clean.toJson().toString())
            merged++
        }
        if (merged > 0) editor.apply()
        return merged
    }

    fun markReplaySuccess(id: String): LearnedWorkflow? {
        val current = get(id) ?: return null
        val updated = current.copy(
            useCount = current.useCount + 1,
            updatedAt = System.currentTimeMillis(),
            status = LearnedWorkflow.STATUS_VERIFIED,
            failCount = 0
        )
        prefs.edit().putString(id, updated.toJson().toString()).apply()
        return updated
    }

    fun markReplayFailure(id: String): Boolean {
        val current = get(id) ?: return false
        val newFail = current.failCount + 1
        return if (newFail >= 2) {
            prefs.edit().remove(id).apply()
            true
        } else {
            val updated = current.copy(failCount = newFail, updatedAt = System.currentTimeMillis())
            prefs.edit().putString(id, updated.toJson().toString()).apply()
            false
        }
    }

    fun incrementUse(id: String) {
        val current = get(id) ?: return
        val updated = current.copy(useCount = current.useCount + 1, updatedAt = System.currentTimeMillis())
        prefs.edit().putString(id, updated.toJson().toString()).apply()
    }

    fun delete(id: String) {
        prefs.edit().remove(id).apply()
    }

    fun clear() {
        prefs.edit().clear().apply()
    }

    fun canonicalGoal(goal: String): String = Companion.canonicalGoal(goal)

    fun eligible(wf: LearnedWorkflow): Boolean {
        val age = System.currentTimeMillis() - wf.updatedAt
        return wf.status == LearnedWorkflow.STATUS_VERIFIED && wf.failCount == 0 &&
            age in 0..(90L * 86_400_000L)
    }

    fun findMatchWithParams(appPackage: String?, appLabel: String?, goal: String): WorkflowMatch? {
        val key = canonicalGoal(goal)
        val sameApp = list().filter { wf ->
            eligible(wf) && if (!appPackage.isNullOrBlank() && wf.appPackage.isNotBlank()) {
                wf.appPackage.equals(appPackage, ignoreCase = true)
            } else {
                (!appPackage.isNullOrBlank() && wf.appPackage.equals(appPackage, ignoreCase = true)) ||
                    (!appLabel.isNullOrBlank() && wf.appLabel.equals(appLabel, ignoreCase = true))
            }
        }
        if (sameApp.isEmpty()) return null
        sameApp.firstOrNull {
            it.goalKey == key && !hasConflictingNumbers(goal, it) && !hasMissingCriticalAction(goal, it)
        }?.let { return WorkflowMatch(it, emptyMap()) }
        val parametricCandidates = sameApp
            .filter { it.templateGoal.isNotBlank() && it.paramSpecs.isNotEmpty() }
            .sortedWith(
                compareByDescending<LearnedWorkflow> { it.status == LearnedWorkflow.STATUS_VERIFIED }
                    .thenByDescending { it.useCount }
            )
        for (wf in parametricCandidates) {
            val bindings = com.universal.agent.core.ParametricWorkflow.match(wf.templateGoal, wf.paramSpecs, goal)
            if (bindings != null) return WorkflowMatch(wf, bindings)
        }
        val targetTokens = key.split(" ").filter { it.isNotBlank() }.toSet()
        if (targetTokens.isEmpty()) return null
        return sameApp
            .filter { it.templateGoal.isBlank() && !hasConflictingNumbers(goal, it) && !hasMissingCriticalAction(goal, it) }
            .mapNotNull { wf ->
                val wfTokens = wf.goalKey.split(" ").filter { it.isNotBlank() }.toSet()
                if (wfTokens.isEmpty()) return@mapNotNull null
                val intersection = targetTokens.intersect(wfTokens).size.toDouble()
                val union = targetTokens.union(wfTokens).size.toDouble()
                val score = if (union > 0) intersection / union else 0.0
                if (score >= 0.80) wf to score else null
            }.maxByOrNull { it.second }?.first?.let { WorkflowMatch(it, emptyMap()) }
    }

    fun findMatch(appPackage: String?, appLabel: String?, goal: String): LearnedWorkflow? =
        findMatchWithParams(appPackage, appLabel, goal)?.workflow

    fun plannerSummary(): String {
        val entries = list()
            .filter(::eligible)
            .sortedByDescending { it.updatedAt }
            .take(25)
        return formatGroupedSummary(entries)
    }

    companion object {
        const val GENERAL_GROUP = "general"
        private const val MAX_WORKFLOWS = 100

        fun formatGroupedSummary(entries: List<LearnedWorkflow>): String {
            if (entries.isEmpty()) return "(none yet)"
            val grouped = entries.groupBy { wf ->
                wf.appPackage.trim().lowercase(Locale.ROOT).ifBlank { GENERAL_GROUP }
            }
            val orderedKeys = grouped.keys.sortedWith(
                compareBy<String> { if (it == GENERAL_GROUP) 1 else 0 }
                    .thenByDescending { key -> grouped[key]?.maxOfOrNull { it.updatedAt } ?: 0L }
                    .thenBy { it }
            )
            return orderedKeys.joinToString("\n") { key ->
                val groupItems = grouped[key].orEmpty()
                val header = if (key == GENERAL_GROUP) {
                    "[General]"
                } else {
                    val label = groupItems.firstOrNull { it.appLabel.isNotBlank() }?.appLabel.orEmpty()
                    if (label.isNotBlank()) "[$label ($key)]" else "[$key]"
                }
                val lines = groupItems.joinToString("\n") { wf ->
                    val templateSuffix = if (wf.templateGoal.isNotBlank()) " | template=${wf.templateGoal}" else ""
                    val actionsSummary = describeActions(wf.actions)
                    "- id=${wf.id} | name=${wf.name}$templateSuffix | actions=$actionsSummary"
                }
                "$header\n$lines"
            }
        }
        internal val TOO_GENERIC_KEYS = setOf("tap", "swipe", "click", "type", "open", "back", "")
        private val NON_ALNUM = Regex("[^a-z0-9 ]+")
        private val SPACES = Regex("\\s+")
        private val MULTI_VIDEO = Regex("""\b(?:[2-9]|1[0-9]|two|three|four|five|twice|iki|uc|dort|bes)\s+(?:more\s+)?videos?\b|\b(?:[2-9]|two|three|iki|uc)\s+videoyu\b|\b(?:twice|iki kez|[2-9]\s*kez|[2-9]\s*times)\b""")
        private val NEXT_VIDEO = Regex("""\b(?:swipe up|next video|next short|skip 1|skip one|sonraki video|sonraki short|yukari kaydir|bir video kaydir|1 more video|one more video)\b""")
        private val SCROLL_DOWN = Regex("""\b(?:scroll down|asagi kaydir)\b""")
        private val OPEN_ONLY = Regex("""^(?:open|launch|start|ac)\s+[a-z0-9 ]{1,30}$""")
        private val STOPWORDS = setOf(
            "the", "and", "for", "that", "this", "with", "into", "from", "make", "sure",
            "only", "step", "more", "then", "bir", "ve", "ile", "icin", "olarak", "daha",
            "to", "on", "in", "at", "of", "is", "be", "it", "up", "a"
        )

        private val NUMBER_TOKEN = Regex("""\d+(?:\.\d+)?""")
        private val CRITICAL_ACTION_VERBS = setOf(
            "install", "download", "delete", "uninstall", "remove", "send", "buy", "pay",
            "run", "execute", "kur", "yukle", "indir", "sil", "gonder"
        )

        fun describeActions(actions: List<RecordedAction>): String {
            if (actions.isEmpty()) return "(empty)"
            val shown = actions.take(6).joinToString(" -> ") { action ->
                when (action.tool) {
                    "tap_sequence" -> {
                        val seq = if (action.targetSequence.isNotEmpty()) {
                            action.targetSequence.joinToString(", ") { entry ->
                                val label = entry.substringAfter('|', "").ifBlank { entry.substringBefore('|') }
                                label.take(18)
                            }
                        } else {
                            "keys"
                        }
                        "tap_sequence([$seq])"
                    }
                    "type_text" -> {
                        val text = runCatching { JSONObject(action.argsJson).optString("text") }.getOrDefault("")
                        "type_text(${text.take(24)})"
                    }
                    "tap", "long_press", "hold_control" -> {
                        val label = action.targetText.ifBlank {
                            action.targetViewId.substringAfter(":id/", action.targetViewId)
                        }.ifBlank { "coords" }
                        "${action.tool}(${label.take(24)})"
                    }
                    else -> action.tool
                }
            }
            return if (actions.size > 6) "$shown -> ..." else shown
        }

        internal fun hasMissingCriticalAction(goal: String, candidate: LearnedWorkflow): Boolean {
            if (candidate.templateGoal.isNotBlank() && candidate.paramSpecs.isNotEmpty()) return false
            val fold = { s: String ->
                s.lowercase(Locale.ROOT)
                    .replace('ı', 'i').replace('ğ', 'g').replace('ü', 'u')
                    .replace('ş', 's').replace('ö', 'o').replace('ç', 'c')
                    .replace(NON_ALNUM, " ")
                    .replace(SPACES, " ")
                    .trim()
            }
            val goalTokens = fold(goal).split(" ").toSet()
            val wfTokens = (fold(candidate.goalKey) + " " + fold(candidate.name)).split(" ").toSet()
            return CRITICAL_ACTION_VERBS.any { it in goalTokens && it !in wfTokens }
        }

        internal fun hasConflictingNumbers(goal: String, candidate: LearnedWorkflow): Boolean {
            if (candidate.templateGoal.isNotBlank() && candidate.paramSpecs.isNotEmpty()) return false
            val goalNums = NUMBER_TOKEN.findAll(goal).map { it.value }.toSet()
            if (goalNums.isEmpty()) return false
            val wfNums = NUMBER_TOKEN.findAll(candidate.goalKey).map { it.value }.toSet()
                .ifEmpty { NUMBER_TOKEN.findAll(candidate.name).map { it.value }.toSet() }
            return wfNums.isNotEmpty() && goalNums != wfNums
        }

        internal fun shouldPreserveExisting(existing: LearnedWorkflow, incoming: LearnedWorkflow): Boolean {
            if (existing.status != LearnedWorkflow.STATUS_VERIFIED || existing.actions.isEmpty()) return false
            if (incoming.status != LearnedWorkflow.STATUS_VERIFIED) return true
            val incomingStartsWithBack = incoming.actions.firstOrNull()?.tool == "press_back"
            val existingStartsWithBack = existing.actions.firstOrNull()?.tool == "press_back"
            return existing.failCount == 0 && existing.useCount >= 2 && incomingStartsWithBack && !existingStartsWithBack
        }

        fun canonicalGoal(goal: String): String {
            val folded = goal.lowercase(Locale.ROOT)
                .replace('ı', 'i').replace('ğ', 'g').replace('ü', 'u')
                .replace('ş', 's').replace('ö', 'o').replace('ç', 'c')
                .replace(NON_ALNUM, " ")
                .replace(SPACES, " ")
                .trim()
            val multiVideo = MULTI_VIDEO.containsMatchIn(folded)
            if (!multiVideo && NEXT_VIDEO.containsMatchIn(folded)) return "swipe up next"
            if (!multiVideo && SCROLL_DOWN.containsMatchIn(folded)) return "scroll down"
            if (OPEN_ONLY.matches(folded)) return "open app"
            return folded.split(" ")
                .filter { (it.length > 1 || it.all(Char::isDigit)) && it !in STOPWORDS }
                .joinToString(" ")
                .ifBlank { folded }
        }
    }
}
