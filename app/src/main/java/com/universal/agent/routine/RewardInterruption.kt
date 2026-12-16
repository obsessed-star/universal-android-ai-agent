package com.universal.agent.routine

import com.universal.agent.core.*
import com.universal.agent.security.CheckoutGuard
import org.json.JSONObject

/** Screens with a recognized covering layer cannot use targets from beneath it. */
internal object RewardInterruption {
    fun blocked(screen: JSONObject): Boolean {
        val rows=screen.optJSONArray("nodes") ?: return true
        return PromotionDismissal.announcement(rows,screen.optInt("width"),screen.optInt("height")) ||
            GameInterruptionDismissal.foregroundInvitation(screen) ||
            RewardReceiptDismissal.drawReceiptHeading(screen)!=null ||
            screen.rows().any { fold(it.optString("text")).contains("gecersiz versiyon") ||
                RewardReceiptDismissal.observedHeading(it.optString("text")) ||
                it.optBoolean("modal") || it.optBoolean("isModal") } ||
            RewardReceiptDismissal.candidate(screen)!=null || ExitConfirmationDismissal.exitPrompt(screen) ||
            ExitConfirmationDismissal.mobileDataPrompt(screen)
    }

    fun select(session: PipelineSession, screen: JSONObject, candidates: Map<Detector, JSONObject>): Pair<Detector,JSONObject>? {
        if(!PipelineSession.usable(screen)) return null
        for(id in session.spec.interrupts) {
            val rule=session.spec.steps.single { it.id==id }
            val a=candidates[rule.detector] ?: continue
            if(session.match(rule.detector,screen)?.id != id ||
                CheckoutGuard.actionRejection(rule.detector.action,a,screen)!=null ||
                FreeRewardGuard.rejection(DailyGoal.text,rule.detector.action,a,screen)!=null) continue
            return rule.detector to a
        }
        return null
    }
}
