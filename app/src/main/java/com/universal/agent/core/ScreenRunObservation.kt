package com.universal.agent.core

import com.universal.agent.control.AgentAccessibilityService
import kotlinx.coroutines.delay
import org.json.JSONObject

/** Reads the foreground screen; does not issue actions or invoke a provider. */
internal class ScreenRunObservation(private val service:AgentAccessibilityService) {
    var rewardTextOnly=false

    suspend fun await(previous:JSONObject?=null): JSONObject {
        var announced = false
        while(service.agentInForeground()) {
            if(!announced) { AgentState.log("Görev bekliyor • Göreve dön düğmesiyle hedef uygulamaya dön. Bu sırada API isteği yapılmaz."); announced = true }
            delay(80)
        }
        return ScreenSettler.await(previous,read={
            if(service.agentInForeground()) await() else service.observe(forceVisual=true)
        },pause={delay(it)},clock={android.os.SystemClock.elapsedRealtime()})
            .also { markRewardMode(it,rewardTextOnly) }
    }

    companion object {
        // The setting belongs to this run, not to a single loop frame. Mark the
        // independently captured post-action OCR frame too; never bless other scenes.
        internal fun markRewardMode(screen:JSONObject,enabled:Boolean):JSONObject =
            screen.put("rewardTextOnly",enabled && com.universal.agent.routine.PipelineSession.usable(screen))
    }
}
