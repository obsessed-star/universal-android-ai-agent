package com.universal.agent.core

import org.json.JSONArray
import org.json.JSONObject

/** Task-scoped observations, never a model declaration of successful completion. */
class TaskMemory {
    val rewardCoverage=RewardCoverage()
    private val apps=linkedMapOf<String,JSONObject>()
    private val changes=ArrayDeque<JSONObject>()
    private val rewardReceipts=linkedSetOf<String>()
    private val rewardDetails=linkedMapOf<String,JSONObject>()
    private data class OpenReceipt(val window:Int,val heading:String,val item:String,val wrapped:String,val amount:String,val id:String)
    private var openReceipt:OpenReceipt?=null
    private var receiptSequence=0
    private var proposedPlan=JSONObject()

    fun acceptPlan(name:String,args:JSONObject) {
        val current=args.getString("task_step")
        val remaining=args.getJSONArray("remaining_steps")
        require(current.isNotBlank() && current.length<=400) { "A valid subtask plan is required" }
        require(remaining.length()<=12 && (0 until remaining.length()).all {
            remaining.get(it) is String && remaining.getString(it).isNotBlank() && remaining.getString(it).length<=300
        }) { "Invalid remaining subtasks" }
        require(name!="finish_task" || !args.optBoolean("verified") || remaining.length()==0) { "Cannot report success until all subtasks are verified" }
        proposedPlan=JSONObject().put("currentSubgoal",current).put("remainingAfterCurrent",JSONArray(remaining.toString()))
        args.remove("task_step");args.remove("remaining_steps")
    }

    fun observe(screen:JSONObject) {
        rewardCoverage.observe(screen)
        val pkg=screen.getString("package")
        val nodes=screen.getJSONArray("nodes")
        val visible=(0 until nodes.length()).map(nodes::getJSONObject).filterNot {it.optBoolean("password")}
        val texts=visible.flatMap { listOf(it.optString("text"),it.optString("description")) }
            .filter { it.isNotBlank() && it!="[gizli alan]" }.distinct()
        val remembered=JSONArray();var size=0
        texts.filter { it.trim().trimEnd('!','.').matches(receiptMessage) }
            .forEach { rewardReceipts.add(it.take(160)) }
        // A shared "Congratulations" heading is not the identity of a reward.
        // Retain bounded observed item labels/counts with it, never a model summary.
        val centerReceipt=pkg=="com.mobile.legends" && screen.optString("observationMode")=="on-device OCR"
        val fullDrawReceipt=RewardReceiptDismissal.fullDrawReceipt(screen)
        val observedDrawReceipt=fullDrawReceipt?.title ?: RewardReceiptDismissal.drawReceiptHeading(screen)
        fun insideReceipt(node:JSONObject):Boolean {
            if(node.optBoolean("editable")) return false
            if(!centerReceipt) return true
            val b=node.optJSONArray("bounds") ?: return false
            val w=screen.optInt("width");val h=screen.optInt("height")
            if (RewardReceiptDismissal.observedHeading(node.optString("text")) &&
                (b.optInt(0)+b.optInt(2))/2.0 !in w*.35..w*.65) return false
            return b.optInt(0)>w*.2 && b.optInt(2)<w*.8 &&
                (b.optInt(1)>h*.07 || node.optString("text")==observedDrawReceipt) && b.optInt(3)<h*.85
        }
        val receiptRows=visible.filter(::insideReceipt)
        val receiptTexts=receiptRows.flatMap {listOf(it.optString("text"),it.optString("description"))}
            .filter {it.isNotBlank() && it!="[gizli alan]"}.distinct()
        val receiptHeading=receiptTexts.indexOfFirst {it==observedDrawReceipt || RewardReceiptDismissal.observedHeading(it)}
        val last=openReceipt
        openReceipt=null
        if(receiptHeading>=0) {
            rewardReceipts.add(receiptTexts[receiptHeading].take(160))
            rewardCoverage.observedReceipt(pkg)
            val detail=JSONArray();var receiptSize=0
            for(text in receiptTexts.drop(receiptHeading)) {
                val value=text.take(120)
                if(detail.length()>=16 || receiptSize+value.length>600) break
                detail.put(value);receiptSize+=value.length
            }
            // One result popup can be observed repeatedly while text wraps and the background animates.
            // Only group consecutive OCR frames with the same heading, item and compatible quantity.
            val identity=when {
                fullDrawReceipt!=null -> "$pkg/full-draw/${fullDrawReceipt.quantity}/${fullDrawReceipt.drawProgress}"
                centerReceipt && screen.has("windowId") -> {
                    val window=screen.getInt("windowId")
                    val heading=detail.getString(0)
                    val amount=detail.optString(1).takeIf {it.isNotEmpty() && it.all(Char::isDigit)}.orEmpty()
                    val first=if(amount.isEmpty()) 1 else 2
                    val item=detail.optString(first)
                    val wrapped=item+" "+detail.optString(first+1)
                    val prior=last?.takeIf {
                        window==it.window && item.length>=5 && OcrCaptionIdentity.similar(heading,it.heading) &&
                            (amount.isEmpty() || it.amount.isEmpty() || amount==it.amount) &&
                            (OcrCaptionIdentity.similar(item,it.item) || OcrCaptionIdentity.similar(wrapped,it.item) ||
                                OcrCaptionIdentity.similar(item,it.wrapped))
                    }
                    val id=prior?.id ?: "$pkg/receipt/${++receiptSequence}"
                    openReceipt=OpenReceipt(window,heading,item,wrapped,amount.ifBlank {prior?.amount.orEmpty()},id)
                    id
                }
                else -> pkg+detail.toString()
            }
            val existing=rewardDetails[identity]
            if(existing==null || openReceipt==null ||
                (detail.optString(1).toIntOrNull()!=null && existing.getJSONArray("observedText").optString(1).toIntOrNull()==null))
                rewardDetails[identity]=JSONObject().put("package",pkg).put("observedText",detail)
            while(rewardDetails.size>4) rewardDetails.remove(rewardDetails.keys.first())
        }
        while(rewardReceipts.size>12) rewardReceipts.remove(rewardReceipts.first())
        for(text in texts) {
            val value=text.take(100)
            if(size+value.length>1000 || remembered.length()>=32) break
            remembered.put(value);size+=value.length
        }
        apps.remove(pkg)
        apps[pkg]=JSONObject().put("package",pkg).put("observedText",remembered)
        while(apps.size>6) apps.remove(apps.keys.first())
    }

    fun recordChanges(step:Int,action:String,before:JSONObject,after:JSONObject) {
        val delta=DeviceObservation.changes(before,after)
        if(delta.length()==0) return
        changes.addLast(JSONObject().put("step",step).put("action",action).put("changes",delta))
        while(changes.size>16) changes.removeFirst()
    }

    fun context(currentPackage:String?=null):JSONObject=JSONObject().put("modelProposedPlan",JSONObject(proposedPlan.toString()))
        .put("lastObservedApps",JSONArray(apps.filterKeys { it!=currentPackage }.values.toList())).put("observedStateTransitions",JSONArray(changes.toList()))
        .put("observedRewardReceipts",JSONArray(rewardReceipts.toList()))
        .put("observedRewardDetails",JSONArray(rewardDetails.values.toList()))
        .put("rewardCoverage",rewardCoverage.context())
    fun hasRewardReceipt()=rewardReceipts.isNotEmpty()
    internal fun rewardReceiptIdentities(): Set<String> = rewardDetails.keys.toSet()
    /** Keep the full audit on device; omit duplicate old-screen prose from every request.
     * Every discovered area and status remains in the planner's frontier. */
    fun modelContext(currentPackage:String):JSONObject=context(currentPackage).also { out ->
        val previous=out.getJSONArray("lastObservedApps")
        for(i in 0 until previous.length()) {
            val app=previous.getJSONObject(i)
            val texts=app.getJSONArray("observedText")
            app.put("observedText",JSONArray((0 until minOf(texts.length(),8)).map {texts.getString(it).take(80)}))
        }
        val coverage=out.getJSONObject("rewardCoverage")
        val rows=coverage.getJSONArray("areas")
        coverage.put("columns",JSONArray(listOf("package","area","status")))
        coverage.put("areas",JSONArray((0 until rows.length()).map {i->rows.getJSONArray(i).let {row->
            JSONArray().put(row.getString(0)).put(row.getString(1)).put(row.getString(2))
        }}))
    }
    companion object {
        private val receiptMessage=Regex(
            "(?:ödül(?:ler)? (?:alındı|toplandı)|reward(?:s)? (?:claimed|received|obtained))",
            RegexOption.IGNORE_CASE
        )
        fun requiresClearedRewardBadges(goal:String):Boolean =
            Regex("k[ıi]rm[ıi]z[ıi].{0,40}nokta|red.{0,30}(?:dot|badge)",RegexOption.IGNORE_CASE).containsMatchIn(goal)
        private val singleReward = Regex(
            """\b(?:tek(?:\s+bir)?|1)\s+(?:(?:ücretsiz|bedava|günlük|giriş|etkinlik)\s+){0,2}ödül|\b(?:sadece|yalnızca)\b[^.!?\r\n]{0,100}?\bbir\s+(?:(?:ücretsiz|bedava|günlük|giriş|etkinlik)\s+){0,2}ödül|\b(?:only|just|exactly)\s+one\s+(?:(?:earned|free|daily|login|event)\s+){0,2}reward\b""",
            RegexOption.IGNORE_CASE
        )
        private val noBulk = Regex(
            """(?:hepsini\s+al|t[üu]m[üu]n[üu]\s+al|toplu\s+al)[^.!?\r\n]{0,28}\b(?:basma|kullanma|yok|alma|yapma)\b|\b(?:do not|don't|never)\s+(?:(?:use|tap|press)\s+(?:the\s+)?)?(?:claim|collect)\s+all\b""",
            RegexOption.IGNORE_CASE
        )
        fun singleRewardRequested(goal:String):Boolean = requiresRewardReceipt(goal) && singleReward.containsMatchIn(goal)
        fun bulkRewardExcluded(goal:String):Boolean = singleRewardRequested(goal) || noBulk.containsMatchIn(goal)
        fun requiresRewardCoverage(goal:String):Boolean = requiresRewardReceipt(goal) && !singleRewardRequested(goal) &&
            Regex("g[üu]nl[üu]k|daily|t[üu]m|b[üu]t[üu]n|hepsi|all|[öo]d[üu]ller|rewards",RegexOption.IGNORE_CASE).containsMatchIn(goal)
        fun requiresRewardReceipt(goal:String):Boolean {
            val normalized=goal.lowercase(java.util.Locale.ROOT)
            // "Görev toplama" can be a prohibition: substring matching treated it as "topla".
            // Android ICU rejects Java's (?U) flag. Explicit Unicode letter boundaries work on both.
            val turkishClaim=Regex("(?<![\\p{L}\\p{N}_])(?:topla|toplayın|toplayınız|toplamanı|toplamanızı|toplanmasını|toplamak|al|alın|alınız|almanı|almanızı|alınmasını|almak|alabilir)(?![\\p{L}\\p{N}_])")
            val english=normalized.replace(Regex("\\b(?:(?:do not|don't|never)\\s+(?:collect|claim)|without\\s+(?:collecting|claiming))\\b"),"")
            // Players also say "günlük görevleri topla": collecting completed
            // task rewards is distinct from playing/completing those tasks.
            val collectionSubject=Regex("[öo]d[üu]l|g[öo]rev|etkinlik|reward|\\b(?:daily|quests?|missions?|tasks?|events?)\\b",RegexOption.IGNORE_CASE)
            val dailyAssignments=Regex("g[üu]nl[üu]k\\s+[öo]dev").containsMatchIn(normalized)
            return ((dailyAssignments || collectionSubject.containsMatchIn(normalized)) && turkishClaim.containsMatchIn(normalized)) ||
                (collectionSubject.containsMatchIn(english) && Regex("\\b(?:collect|claim)(?:ing)?\\b").containsMatchIn(english))
        }
    }
}
