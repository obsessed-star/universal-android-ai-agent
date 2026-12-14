package com.universal.agent.core

import com.universal.agent.control.DailySurprisePixels
import com.universal.agent.routine.Detector
import com.universal.agent.routine.rows
import org.json.JSONObject

/** Maps validated, visible game controls to the finite capabilities available to a pipeline. */
internal class RewardProposal(
    command: String, screen: JSONObject, coverage: JSONObject,
    localRewards: LocalRewardActions, localNavigation: LocalRewardNavigation,
    interruptions: GameInterruptionDismissal
) {
    val reward=localRewards.candidate(command,screen)
    val resolvedReturn=reward==null && localNavigation.needsResolvedAreaReturn(command,screen,coverage)
    val catalogReturn=resolvedReturn || (reward==null && localNavigation.needsCatalogReturn(command,screen,coverage))
    val localReward=if(catalogReturn) null else reward
    val taskListScroll=if(localReward==null && !catalogReturn) localNavigation.taskListSwipe(command,screen,coverage) else null
    val localRoute=if(localReward==null && taskListScroll==null && !catalogReturn) localNavigation.candidate(command,screen,coverage) else null
    val localScroll=taskListScroll ?: if(localReward==null && localRoute==null && !catalogReturn)
        localNavigation.scrollCandidate(command,screen,coverage) else null
    val localCategory=if(localReward==null && localRoute==null && localScroll==null && !catalogReturn)
        localNavigation.outerCandidate(command,screen) else null
    val exploreOtherRoots=localReward==null && localRoute==null && localScroll==null && localCategory==null && !catalogReturn
    val shopReturn=exploreOtherRoots && localNavigation.canLeaveShop(command,screen)
    val mailboxReturn=exploreOtherRoots && localNavigation.canLeaveMailbox(command,screen,coverage)
    val lobbyReturn=exploreOtherRoots && localNavigation.canReturnToLobby(command,screen,coverage)
    val collectionReturn=exploreOtherRoots && localRewards.canLeaveCollection(command,screen)
    val returnToLobby=lobbyReturn || shopReturn || mailboxReturn || collectionReturn
    val cancelExit=localReward!=null && ExitConfirmationDismissal.candidate(screen)?.optString("id")==localReward.optString("id")
    val acknowledgeReceipt=localReward!=null && RewardReceiptDismissal.candidate(screen)?.optString("id")==localReward.optString("id")
    val closePromotion=localReward!=null && PromotionDismissal.candidate(screen)?.optString("id")==localReward.optString("id")
    val claimShopReward=localReward!=null && localRewards.isFreeShopClaim(command,screen,localReward)
    val declineInterruption=interruptions.declineCandidate(command,screen)
    val choosingReason=declineInterruption!=null && GameInterruptionDismissal.leavingReasonTarget(screen)?.optString("id")==declineInterruption.optString("id")
    val sendingReason=declineInterruption!=null && GameInterruptionDismissal.leavingReplyAuthorized(command) && GameInterruptionDismissal.sendReasonTarget(screen)?.optString("id")==declineInterruption.optString("id")
    val closingReply=declineInterruption!=null && GameInterruptionDismissal.replyCloseTarget(screen)?.optString("id")==declineInterruption.optString("id")
    val dismissInterruption=declineInterruption==null && interruptions.candidate(command,screen)

    val detector = when {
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
    val arguments = declineInterruption ?: if (dismissInterruption || catalogReturn || returnToLobby) JSONObject()
        else localReward ?: localRoute ?: localCategory ?: localScroll
}
