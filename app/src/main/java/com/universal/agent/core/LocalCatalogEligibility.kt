package com.universal.agent.core

import com.universal.agent.routine.RewardArrival

/** Local closure cannot substitute a blank screenshot, a tap, or an unvisited route for proof. */
internal object LocalCatalogEligibility {
    val roots=setOf(RewardArrival.Kind.SHOP,RewardArrival.Kind.MAIL,RewardArrival.Kind.EVENTS)

    fun complete(
        verifiedRoots:Set<RewardArrival.Kind>,
        lobbyClear:Boolean,
        observedNestedClear:Boolean,
        unresolvedMarkers:Int,
        discoveryOverflow:Boolean,
        visibleCategoryStates:List<Boolean>,
        knownMenuEnds:List<Boolean>,
        observedAreaStatuses:List<String>
    ):Boolean = verifiedRoots.containsAll(roots) && lobbyClear && observedNestedClear &&
        unresolvedMarkers==0 && !discoveryOverflow &&
        visibleCategoryStates.size>=2 && visibleCategoryStates.all {it} &&
        knownMenuEnds.size>=visibleCategoryStates.size && knownMenuEnds.all {it} &&
        observedAreaStatuses.isNotEmpty() && observedAreaStatuses.all {it=="exhausted" || it=="conditional"}
}
