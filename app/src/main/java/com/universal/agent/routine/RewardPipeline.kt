package com.universal.agent.routine

import com.universal.agent.core.*
import com.universal.agent.security.CheckoutGuard
import org.json.JSONObject
import java.text.Normalizer
import java.util.Locale

/** Capabilities are supplied by trusted screen adapters. Data files cannot add tools or weaken proof. */
internal enum class Detector(val action: String = "tap", val proof: String = "changed") {
    PROMOTION, RECEIPT, EXIT, INVITE, BANNER(proof = "collection"), CHEST(proof = "reward"),
    BULK(proof = "reward"), SHOP(proof = "reward"), RESOURCE(proof = "reward"),
    ROUTE, CATEGORY, SCROLL("swipe", "scroll"), RETURN("press_back"), BACKDROP("dismiss", "closed")
}

internal fun fold(text: String) = Normalizer.normalize(text, Normalizer.Form.NFD)
    .replace(Regex("\\p{M}+"), "").lowercase(Locale.ROOT).replace('ı','i').trim().replace(Regex("\\s+"), " ")

internal fun JSONObject.rows(): List<JSONObject> {
    val a = optJSONArray("nodes") ?: return emptyList()
    return (0 until a.length()).map(a::getJSONObject)
}

internal data class Rule(
    val id: String, val detector: Detector, val next: Set<String>, val maxHits: Int,
    val any: Set<String>, val all: Set<String>, val none: Set<String>
) {
    fun matches(labels: Set<String>) = (any.isEmpty() || any.any(labels::contains)) &&
        labels.containsAll(all) && none.none(labels::contains)
}

internal class RewardPipeline private constructor(
    val revision: Int, val steps: List<Rule>, val start: Set<String>, val interrupts: List<String>,
    val maxSteps: Int, val dailyTitles: Set<String>, val taskTitles: Set<String>,
    val lobbyOrder: List<String>, val taskEntries: Set<String>, val retryMs: List<Long>
) {
    companion object {
        const val PACKAGE = "com.mobile.legends"
        private fun JSONObject.keysOnly(vararg keys: String) {
            require(keys().asSequence().all { it in keys }) { "Bilinmeyen alan" }
        }
        private fun JSONObject.number(key: String, range: IntRange): Int {
            val n = get(key)
            require(n is Int && n in range) { "Geçersiz sınır" }
            return n
        }
        private fun JSONObject.list(key: String, captions: Boolean = false): Set<String> {
            if (!has(key) && captions) return emptySet()
            val array = getJSONArray(key)
            require(array.length() in 1..48)
            return (0 until array.length()).map {
                val value = array.get(it)
                require(value is String && value.length in 1..80 && value.isNotBlank() && value.none(Char::isISOControl))
                if (captions) fold(value) else value
            }.toSet().also { require(it.size == array.length()) }
        }

        fun parse(raw: String): RewardPipeline {
            StrictJson.check(raw)
            val parser = org.json.JSONTokener(raw)
            val doc = parser.nextValue() as? JSONObject ?: error("JSON nesnesi gerekli")
            require(parser.nextClean() == '\u0000')
            doc.keysOnly("schema","package","revision","maxSteps","start","interrupts","steps","dailyTitles","taskTitles","lobbyOrder","taskEntries","briefRetryMs")
            require(doc.number("schema",1..1) == 1 && doc.get("package") == PACKAGE)
            val start = doc.list("start")
            val interrupts = doc.list("interrupts").toList()
            val data = doc.getJSONArray("steps")
            require(data.length() in 1..48)
            val rules = (0 until data.length()).map { i ->
                val step = data.getJSONObject(i)
                step.keysOnly("id","detect","action","verify","next","maxHits","anyText","allText","noneText")
                val detector = Detector.valueOf(step.get("detect") as String)
                require(step.get("action") == detector.action && step.get("verify") == detector.proof)
                val id = step.get("id") as String
                require(Regex("[a-z][a-z0-9_-]{0,39}").matches(id))
                val edges = if (step.opt("next") == "start") start else step.list("next")
                Rule(id,detector,edges,step.number("maxHits",1..120),step.list("anyText",true),
                    step.list("allText",true),step.list("noneText",true))
            }
            val ids = rules.map { it.id }.toSet()
            require(ids.size == rules.size && ids.containsAll(start + interrupts))
            require(rules.all { ids.containsAll(it.next) })
            require(rules.filter { it.id in interrupts }.all { it.detector in setOf(Detector.PROMOTION, Detector.RECEIPT, Detector.INVITE, Detector.EXIT) })
            val reachable = (start + interrupts).toMutableSet()
            repeat(rules.size) { rules.filter { it.id in reachable }.forEach { reachable.addAll(it.next) } }
            require(reachable == ids && rules.any { it.detector.proof == "reward" })
            val daily = doc.list("dailyTitles",true)
            val panels = doc.list("taskTitles",true)
            require(daily.isNotEmpty() && daily.all { Regex("(?:gunluk sur?priz|daily surprise)[ !.]*").matches(it) })
            require(panels.isNotEmpty() && panels.all { Regex(".*(?:gorev|tasks?|missions?|quests?).*").matches(it) })
            val lobby = doc.list("lobbyOrder",true)
            val entries = doc.list("taskEntries",true)
            require(lobby.isNotEmpty() && lobby.all(LocalRewardNavigation::allowsRoot))
            require(entries.isNotEmpty() && entries.all { Regex("(?:[a-z]+ )?(?:gorevler|tasks|quests|missions)").matches(it) })
            val retries = doc.getJSONArray("briefRetryMs")
            require(retries.length() in 0..3)
            val waits = (0 until retries.length()).map {
                val wait = retries.get(it)
                require(wait is Int && wait in 150..1500)
                wait.toLong()
            }
            return RewardPipeline(doc.number("revision",1..999999),rules,start,interrupts,
                doc.number("maxSteps",1..120),daily,panels,lobby.toList(),entries,waits)
        }
    }
}

/** A transition is committed only after the action and the fresh, independently recognized observation. */
internal class PipelineSession(val spec: RewardPipeline) {
    private var next = spec.start
    private val visits = mutableMapOf<String,Int>()
    private var count = 0
    private val pendingArrivals = linkedSetOf<RewardArrival.Destination>()
    val unconfirmedNavigation: Boolean get() = pendingArrivals.isNotEmpty()
    var unconfirmedClaim = false
        private set
    var receipts = 0
        private set

    fun match(detector: Detector, screen: JSONObject): Rule? {
        if (count >= spec.maxSteps || !usable(screen)) return null
        val texts = screen.rows().filter { it.optString("source") == "ocr" }.map { fold(it.optString("text")) }.toSet()
        val order = if (spec.interrupts.any { id -> spec.steps.any { it.id==id && it.detector==detector } }) spec.interrupts.map { id -> spec.steps.single { it.id==id } } else spec.steps.filter { it.id !in spec.interrupts }
            return order.firstOrNull { it.detector == detector && (it.id in next || it.id in spec.interrupts) &&
                visits.getOrDefault(it.id, 0) < it.maxHits && it.matches(texts)
        }
    }

    fun observe(rule: Rule, before: JSONObject, after: JSONObject, accepted: Boolean, target: JSONObject?): Boolean {
        require(match(rule.detector,before) == rule)
        count++
        visits[rule.id] = visits.getOrDefault(rule.id,0) + 1
        val arrival = RewardArrival.expected(rule.detector,before,target)
        if (arrival != null) pendingArrivals.add(arrival)
        if (!accepted || !usable(after) || before.optInt("windowId",-1) != after.optInt("windowId",-2)) return false
        val changed = signature(before) != signature(after)
        val proof = when {
            RewardArrival.isNavigation(rule.detector) || RewardArrival.isExitProof(arrival) -> RewardArrival.evidence(rule.detector,before,after,target)==RewardArrival.Evidence.DESTINATION_MATCHED
            rule.detector.proof == "collection" -> after.rows().any { it.has("dailySurpriseBadge") } &&
                before.rows().none { it.has("dailySurpriseBadge") }
            rule.detector.proof == "reward" -> target != null && changed && claimEvidence(before,after,target)
            rule.detector.proof == "closed" -> RewardPanelDismissal.verifiedClosed(before,after)
            rule.detector.proof == "scroll" -> changed || !ScreenConsistency.sameProgressContext("swipe",JSONObject(),before,after)
            else -> changed && when (rule.detector) {
                Detector.PROMOTION -> PromotionDismissal.candidate(after) == null ||
                    PromotionDismissal.headline(before) != PromotionDismissal.headline(after)
                Detector.RECEIPT -> RewardReceiptDismissal.candidate(after) == null &&
                    RewardReceiptDismissal.drawReceiptHeading(after) == null &&
                    after.rows().none { RewardReceiptDismissal.observedHeading(it.optString("text")) }
                Detector.EXIT -> ExitConfirmationDismissal.candidate(after) == null
                else -> true
            }
        }
        if (!proof && rule.detector.proof == "reward") unconfirmedClaim = true
        if (proof) {
            if (arrival != null) pendingArrivals.remove(arrival)
            if (rule.detector.proof == "reward" || arrival?.kind==RewardArrival.Kind.BANG_BANG_CARD &&
                com.universal.agent.control.BangBangCard.stage(before)==3 && com.universal.agent.control.BangBangCard.receipt(after)) receipts++
            if (rule.id !in spec.interrupts) next = rule.next
        }
        return proof
    }

    companion object {
        fun usable(s: JSONObject) = s.optString("package") == RewardPipeline.PACKAGE &&
            s.optString("observationMode") == "on-device OCR" && s.has("windowId") &&
            s.rows().any { it.optString("source") == "ocr" && it.optString("text").isNotBlank() } &&
            s.rows().none { it.optBoolean("password") || it.optBoolean("editable") } && !CheckoutGuard.isCheckout(s)

        private fun signature(s: JSONObject) = s.rows().filter { it.optString("source") in setOf("local-shape","ocr") }
            .map { fold(it.optString("text").ifBlank { it.optString("description") }) +
                "/" + it.optBoolean("attentionBadge") + "/" + it.optBoolean("dailySurpriseBadge") }.sorted()

        fun claimEvidence(before: JSONObject, after: JSONObject, target: JSONObject): Boolean {
            val id = target.optString("id").takeIf { it.isNotBlank() } ?: return false
            val bound = before.rows().singleOrNull { it.optString("id") == id } ?: return false
            if (bound.opt("bounds")?.toString() != target.opt("bounds")?.toString() ||
                bound.optString("text") != target.optString("text") || !bound.optBoolean("enabled",true)) return false
            val args = JSONObject().put("id",id)
            if (CheckoutGuard.actionRejection("tap",args,before) != null ||
                FreeRewardGuard.rejection(DailyGoal.text,"tap",args,before) != null) return false
            val prior = TaskMemory().apply { observe(before) }
            val now = TaskMemory().apply { observe(after) }
            if (prior.hasRewardReceipt()) return false
            if (FreeRewardGuard.bulkClaimCaption(bound.optString("text")) && RewardTaskRows.earnedUseIncreased(before, after, bound)) return true
            if (!now.hasRewardReceipt() || now.rewardReceiptIdentities().isEmpty()) return false
            if (RewardReceiptDismissal.fullDrawReceipt(after) != null) return true
            // Ticker announcements about another player's reward are outside the center heading.
            val draw = RewardReceiptDismissal.drawReceiptHeading(after)
            if (after.rows().none { n ->
                val b = n.optJSONArray("bounds")
                val title = n.optString("text")
                b != null && (RewardReceiptDismissal.observedHeading(title) || title == draw) &&
                    (b.optInt(0)+b.optInt(2)) / 2.0 in after.optInt("width")*.35..after.optInt("width")*.65 &&
                    b.optInt(1) in (after.optInt("height")*.03).toInt()..(after.optInt("height")*.37).toInt()
            }) return false
            val oldLabels = before.rows().map { fold(it.optString("text")) }.toSet()
            val excluded = setOf("tamam","ok","okay","kullan","use","confirm","onayla","devam","continue","kapat","close","evet")
            return after.rows().any { n ->
                val text = n.optString("text")
                val label = fold(text).trimEnd('!','.',' ',',',':')
                val box = n.optJSONArray("bounds")
                n.optString("source") == "ocr" && !n.optBoolean("focusedLocalText") &&
                    !RewardReceiptDismissal.observedHeading(text) && label !in oldLabels && label !in excluded && !Regex("""\b(?:fps|ms|ping|hz|kapat|onayla|tamam|continue)\b""").containsMatchIn(label) &&
                    (label.count(Char::isLetter) >= 3 || label.matches(Regex("x?[1-9][0-9]{0,6}"))) &&
                    box != null && box.optInt(0) > after.optInt("width")*.2 && box.optInt(2) < after.optInt("width")*.8 &&
                    box.optInt(1) > after.optInt("height")*.12 && box.optInt(3) < after.optInt("height")*.85
            }
        }
    }
}
