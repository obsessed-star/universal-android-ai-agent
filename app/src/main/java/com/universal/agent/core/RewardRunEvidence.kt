package com.universal.agent.core

import android.os.SystemClock
import com.universal.agent.routine.*
import kotlinx.coroutines.delay
import org.json.JSONObject

/** Rechecks targets against the fresh frame and commits only proven navigation. */
internal class RewardRunEvidence(
    private val command:String, private val run:TaskRun,
    private val observation:ScreenRunObservation, private val actions:ScreenRunActions
) {
    fun canUseRewardProposal(pipeline:PipelineSession, proposal:RewardProposal, rule:Rule?,
        screen:JSONObject, current:JSONObject, target:JSONObject?, coverage:JSONObject,
        rewards:LocalRewardActions, navigation:LocalRewardNavigation, interruptions:GameInterruptionDismissal):Boolean {
        val fresh=RewardProposal(command,current,coverage,rewards,navigation,interruptions,pipeline)
        if(fresh.coveringLayer && (!proposal.coveringLayer || fresh.detector!=proposal.detector ||
                fresh.arguments?.optString("id")!=proposal.arguments?.optString("id"))) return false
        if(proposal.coveringLayer && !fresh.coveringLayer) return false
        if(proposal.shopReturn) return fresh.shopReturn
        if(rule!=null && RewardArrival.isNavigation(rule.detector)) {
            val intended=RewardArrival.expected(rule.detector,screen,target) ?: return false
            val id=fresh.arguments?.optString("id").orEmpty()
            val node=com.universal.agent.control.UiElements.find(current.getJSONArray("nodes"),id)
            return fresh.detector==rule.detector && RewardArrival.expected(rule.detector,current,node)==intended
        }
        return true
    }

    suspend fun settleRewardArrival(pipeline:PipelineSession, detector:Detector, before:JSONObject,
        initial:JSONObject, target:JSONObject?):JSONObject {
        var after=initial
        for(wait in pipeline.spec.retryMs) {
            if(!PipelineSession.usable(after) || after.optInt("windowId")!=before.optInt("windowId") ||
                RewardArrival.evidence(detector,before,after,target)!=RewardArrival.Evidence.NO_EVIDENCE) break
            delay(wait)
            after=observation.await()
            actions.requireTargetPackage(after)
            actions.rejectRestrictedScreen(after)
        }
        return after
    }

    fun updateRewardArrival(rule:Rule, screen:JSONObject, after:JSONObject, target:JSONObject?,
        accepted:Boolean, proof:Boolean, name:String, recorded:JSONObject, route:JSONObject?,
        category:JSONObject?, point:Pair<Int,Int>?, navigation:LocalRewardNavigation, coverage:RewardCoverage) {
        val expected=RewardArrival.expected(rule.detector,screen,target)
        run.event("navigationTarget",SystemClock.elapsedRealtime(),expected?.kind?.name ?: "UNRECOGNIZED")
        val evidence=RewardArrival.evidence(rule.detector,screen,after,target)
        run.event("navigationEvidence",SystemClock.elapsedRealtime(),if(!accepted) "ACTION_REJECTED" else evidence.name)
        if(proof) {
            expected?.let {
                coverage.recordVerifiedLocalRoot(it.kind)
                if (it.kind==RewardArrival.Kind.EVENTS) coverage.beginVerifiedEventEntry()
            }
            if(category!=null && point!=null) coverage.recordOuterNavigation(screen,after,point.first,point.second)
            coverage.observe(after)
            coverage.recordNavigation(name,recorded,screen)
            navigation.record(name,recorded,screen,coverage.context())
        } else if(RewardArrival.shouldDefer(evidence) && route!=null) {
            navigation.deferUnverifiedArrival(route,screen,after,coverage.context(),accepted)
        }
    }
}
