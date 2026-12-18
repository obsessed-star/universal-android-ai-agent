package com.universal.agent.core

import com.universal.agent.control.DailySurprisePixels
import com.universal.agent.routine.Detector
import com.universal.agent.routine.rows
import com.universal.agent.routine.PipelineSession
import com.universal.agent.routine.RewardInterruption
import org.json.JSONObject

/** Maps validated, visible game controls to the finite capabilities available to a pipeline. */
internal class RewardProposal(
    command: String, screen: JSONObject, coverage: JSONObject,
    localRewards: LocalRewardActions, localNavigation: LocalRewardNavigation,
    interruptions: GameInterruptionDismissal, session: PipelineSession? = null, enabled: Boolean = true
) {
    val historyReturn = session!=null && RewardHistoryOverlay.visible(screen)
    private val card = if(session!=null) com.universal.agent.control.BangBangCard.target(screen)?.let {
        val args=JSONObject().put("id",it.getString("id"))
        args.takeIf { FreeRewardGuard.rejection(command,"tap",args,screen)==null }
    } else null
    private val interruptCandidates = if(session==null) emptyMap() else buildMap {
        localRewards.promotionCandidate(screen)?.let { put(Detector.PROMOTION,it) }
        RewardReceiptDismissal.candidate(screen)?.let { put(Detector.RECEIPT,it) }
        ExitConfirmationDismissal.candidate(screen)?.let { put(Detector.EXIT,it) }
        interruptions.declineCandidate(command,screen,resetWhenClear=false)?.let { put(Detector.INVITE,it) }
    }
    val coveringLayer = session!=null && (historyReturn || interruptCandidates.isNotEmpty() || RewardInterruption.blocked(screen))
    private val interrupt=if(session==null) null else RewardInterruption.select(session,screen,interruptCandidates)
    private val regular= enabled && !coveringLayer
    val reward=if(regular) localRewards.candidate(command,screen)
        else interrupt?.takeUnless {it.first==Detector.INVITE}?.second
    val resolvedReturn=regular && reward==null && localNavigation.needsResolvedAreaReturn(command,screen,coverage)
    val catalogReturn=resolvedReturn || (regular && reward==null && localNavigation.needsCatalogReturn(command,screen,coverage))
    val localReward=if(catalogReturn) null else reward
    val taskListScroll=if(regular && localReward==null && !catalogReturn) localNavigation.taskListSwipe(command,screen,coverage) else null
    val localRoute=if(card!=null && (interrupt==null || interrupt.first==Detector.RECEIPT)) card else if(regular && localReward==null && taskListScroll==null && !catalogReturn) localNavigation.candidate(command,screen,coverage) else null
    val localScroll=taskListScroll ?: if(regular && localReward==null && localRoute==null && !catalogReturn)
        localNavigation.scrollCandidate(command,screen,coverage) else null
    private val hasProvenCategoryOrigin = session == null || screen.rows().count {
        it.optString("source") == "local-shape" && it.optBoolean("rewardCategoryControl") &&
            it.optBoolean("rewardCategorySelected")
    } == 1
    val localCategory=if(regular && localReward==null && localRoute==null && localScroll==null && !catalogReturn && hasProvenCategoryOrigin)
        localNavigation.outerCandidate(command,screen,coverage) else null
    val exploreOtherRoots=regular && localReward==null && localRoute==null && localScroll==null && localCategory==null && !catalogReturn
    val shopReturn=exploreOtherRoots && localNavigation.canLeaveShop(command,screen)
    val mailDetailReturn=exploreOtherRoots && RewardMailTabs.compensationDetail(screen)
    val mailboxReturn=exploreOtherRoots && !mailDetailReturn && localNavigation.canLeaveMailbox(command,screen,coverage)
    val lobbyReturn=exploreOtherRoots && localNavigation.canReturnToLobby(command,screen,coverage)
    val collectionReturn=exploreOtherRoots && localRewards.canLeaveCollection(command,screen)
    val returnToLobby=historyReturn || lobbyReturn || shopReturn || mailboxReturn || mailDetailReturn || collectionReturn
    val cancelExit=localReward!=null && ExitConfirmationDismissal.candidate(screen)?.optString("id")==localReward.optString("id")
    val acknowledgeReceipt=localReward!=null && RewardReceiptDismissal.candidate(screen)?.optString("id")==localReward.optString("id")
    val closePromotion=localReward!=null && PromotionDismissal.candidate(screen)?.optString("id")==localReward.optString("id")
    val claimShopReward=localReward!=null && localRewards.isFreeShopClaim(command,screen,localReward)
    val declineInterruption=if(!enabled) null else if(session==null) interruptions.declineCandidate(command,screen) else interrupt?.takeIf {it.first==Detector.INVITE}?.second
    val choosingReason=declineInterruption!=null && GameInterruptionDismissal.leavingReasonTarget(screen)?.optString("id")==declineInterruption.optString("id")
    val sendingReason=declineInterruption!=null && GameInterruptionDismissal.leavingReplyAuthorized(command) && GameInterruptionDismissal.sendReasonTarget(screen)?.optString("id")==declineInterruption.optString("id")
    val closingReply=declineInterruption!=null && GameInterruptionDismissal.replyCloseTarget(screen)?.optString("id")==declineInterruption.optString("id")
    val dismissInterruption=enabled && session==null && declineInterruption==null && interruptions.candidate(command,screen)

    val detector = if(historyReturn) Detector.RETURN else if(card!=null && (interrupt==null || interrupt.first==Detector.RECEIPT)) Detector.ROUTE else interrupt?.first ?: when {
        declineInterruption != null -> Detector.INVITE
        dismissInterruption || returnToLobby || catalogReturn -> Detector.RETURN
        closePromotion -> Detector.PROMOTION
        acknowledgeReceipt -> Detector.RECEIPT
        cancelExit || localReward != null && ExitConfirmationDismissal.mobileDataPrompt(screen) -> Detector.EXIT
        localReward?.optString("id") == DailySurprisePixels.BANNER -> Detector.BANNER
        localReward?.optString("id") == DailySurprisePixels.CHEST -> Detector.CHEST
        claimShopReward -> Detector.SHOP
        localReward != null && screen.rows().any {
            it.optString("id") == localReward.optString("id") && it.has("rewardResourceTier")
        } -> Detector.RESOURCE
        localReward != null -> Detector.BULK
        localRoute != null -> Detector.ROUTE
        localCategory != null -> Detector.CATEGORY
        localScroll != null -> Detector.SCROLL
        else -> null
    }
    val arguments = if(historyReturn) JSONObject() else if(card!=null && detector==Detector.ROUTE) card else declineInterruption ?: if (dismissInterruption || catalogReturn || returnToLobby) JSONObject()
        else localReward ?: localRoute ?: localCategory ?: localScroll
}
