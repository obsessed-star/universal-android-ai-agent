package com.universal.agent.core

import com.universal.agent.control.AgentAccessibilityService
import com.universal.agent.tools.AndroidToolExecutor
import org.json.JSONObject

/** Performs screened actions while keeping package and restricted-scene checks intact. */
internal class ScreenRunActions(
    private val service:AgentAccessibilityService, private val executor:AndroidToolExecutor,
    private val observation:ScreenRunObservation, private val goal:String, private val targetPackage:String?
) {
    suspend fun execute(name:String,args:JSONObject,observed:JSONObject?=null):JSONObject = executor.execute(name,args,observed)

    fun requireTargetPackage(screen:JSONObject) {}
    suspend fun rejectRestrictedScreen(screen:JSONObject) {}

    suspend fun acknowledgeLegacyReceipt(after:JSONObject, memory:TaskMemory, result:JSONObject):JSONObject {
        val dismissal=RewardReceiptDismissal.candidate(after) ?: return after
        val receiptFrame=service.targetFrame
        val fresh=service.observe(forceVisual=true)
        val button=com.universal.agent.control.UiElements.find(fresh.getJSONArray("nodes"),dismissal.getString("id"))
        val point=button?.optJSONArray("bounds")?.let { Pair((it.getInt(0)+it.getInt(2))/2,(it.getInt(1)+it.getInt(3))/2) }
        val pixelStable=after.optString("observationMode")!="on-device OCR" ||
            (point!=null && receiptFrame!=null && service.targetFrame?.let {receiptFrame.matchesTarget(it,point.first,point.second)}==true)
        if(point==null || service.stopOverlayContains(point.first,point.second) || !pixelStable ||
            !RewardReceiptDismissal.unchanged(after,fresh,dismissal)) return after
        memory.observe(fresh)
        val acknowledgement=executor.execute("tap",dismissal)
        result.put("localReceiptDismissal",JSONObject().put("action",dismissal)
            .put("ok",acknowledgement.optBoolean("ok")).put("cloudRequests",0))
        if(!acknowledgement.optBoolean("ok")) return after
        AgentState.log("Reward dialog closed locally • Groq requests: 0")
        return observation.await(fresh).also(memory::observe)
    }
}
