package com.universal.agent.core

import org.json.JSONObject

/** OCR can ground real captions; missing icons and ineffective actions still require vision. */
object ScreenImagePolicy {
    // Reward navigation with readable captions uses one planner call. Unclear icons,
    // blocking scenes and ineffective actions still request a fresh approved image.
    fun captureAutomatically(goal:String,screen:JSONObject,ineffectiveAction:Boolean,preferText:Boolean=false):Boolean =
        (!preferText && !TaskMemory.requiresRewardReceipt(goal)) || automaticNeeded(screen,ineffectiveAction)

    fun unidentifiedRewardCoordinate(goal:String,name:String,args:JSONObject,screen:JSONObject,identifiedVisualTarget:Boolean):Boolean =
        TaskMemory.requiresRewardReceipt(goal) && name=="tap" && screen.optString("observationMode")=="on-device OCR" &&
            args.optString("id").isBlank() && !identifiedVisualTarget
    fun focusedRewardTapRequired(goal:String,name:String,args:JSONObject,screen:JSONObject,focusedImage:Boolean):Boolean =
        TaskMemory.requiresRewardReceipt(goal) && name=="tap" && screen.optString("observationMode")=="on-device OCR" &&
            args.optString("id").isBlank() && !focusedImage
    fun automaticNeeded(screen:JSONObject,ineffectiveAction:Boolean):Boolean {
        if(screen.optString("observationMode")!="on-device OCR") return false
        if(ineffectiveAction) return true
        val nodes=screen.optJSONArray("nodes") ?: return true
        val labels=(0 until nodes.length()).map {nodes.getJSONObject(it)}.filter {
            it.optString("source")=="ocr"
        }.map {it.optString("text")}
        val bulk=(0 until nodes.length()).map {nodes.getJSONObject(it)}.filter {
            it.optString("text").trim().lowercase(java.util.Locale.ROOT) in setOf("hepsini al","hepsini ai","tümünü al","claim all","collect all")
        }
        if(bulk.any {it.optString("rewardButtonTone") !in setOf("gold","gray")} &&
            labels.any {Regex("görev|tasks?|quests?|missions?",RegexOption.IGNORE_CASE).containsMatchIn(it)}) return true
        if(labels.any {Regex("ret nedeni|yakındaki oyunculardan|arkadaştan|emin misiniz|are you sure|confirm purchase|izin ver|allow access",RegexOption.IGNORE_CASE).containsMatchIn(it)}) return true
        // A readable mixed shop is not itself a checkout dialog. Text-first mode
        // can inspect its explicit Free caption; local spending/checkout gates remain.
        val mixedFreeShop=labels.size>=5 && labels.any {it.trim().lowercase(java.util.Locale.ROOT) in setOf("ücretsiz","free")}
        if(!mixedFreeShop && labels.any {Regex("satın al|purchase",RegexOption.IGNORE_CASE).containsMatchIn(it)}) return true
        return (0 until nodes.length()).none {
            val node=nodes.getJSONObject(it)
            node.optString("source")=="ocr" && !node.optBoolean("password") && !node.optBoolean("editable") &&
                node.optString("text").any(Char::isLetter)
        }
    }
    fun requiresImageForAction(name:String,args:JSONObject):Boolean =
        name in setOf("tap","long_press") && args.optString("id").isBlank()
}
