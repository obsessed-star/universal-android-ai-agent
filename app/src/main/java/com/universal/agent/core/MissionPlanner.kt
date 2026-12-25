package com.universal.agent.core

import android.os.SystemClock
import com.universal.agent.storage.CloudWorkflowClient
import com.universal.agent.storage.LearnedWorkflowStore
import com.universal.agent.storage.SecureSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Both initial and replacement plans go through this gate. Backups are hints after
 * a state change, never blindly replayed from the beginning. */
internal class MissionPlanner(
    private val settings: SecureSettings, private val run: TaskRun,
    private val store: LearnedWorkflowStore, private val active: () -> Unit
) {
    private val remote = RemotePlan()
    val unavailable get() = remote.planUnavailable.isNotBlank()
    var submittedForReview = false
        private set

    private fun request() {
        active()
        run.requests++
        settings.requests++
    }

    suspend fun begin(command: String, device: String, research: String, started: String): Mission {
        request()
        val mission = try {
            withTimeoutOrNull(18_000L) { remote.analyzeGoal(settings, command, device, research, started) }
        } catch (e: CancellationException) { throw e }
          catch (_: Exception) { null }
        return (mission ?: Mission.parse(command, "", started)).also {
            run.mission = it
            if (research.isNotBlank()) it.research.add(research)
            run.event("goal_analysis", SystemClock.elapsedRealtime(),
                "${it.effort}/${it.criteria.size}${if (it.requiresLiveSources) "/live" else ""}")
        }
    }

    suspend fun select(
        device: String,
        recovery: String = "",
        pending: List<LightStep> = emptyList(),
        installedPackages: List<String> = emptyList()
    ): List<LightStep>? {
        val mission = checkNotNull(run.mission)
        if (run.workflowsEnabled && mission.allowWeb && settings.cloudWorkflowSyncEnabled && settings.cloudWorkflowUrl.isNotBlank()) {
            val fetched = withTimeoutOrNull(3_500L) {
                withContext(Dispatchers.IO) {
                    CloudWorkflowClient.search(settings.cloudWorkflowUrl, installedPackages, mission.command)
                }
            }.orEmpty()
            val mergedCount = store.mergeRemote(fetched)
            if (mergedCount > 0) {
                AgentState.log("Synced $mergedCount micro-workflow(s) from Cloudflare D1")
                run.event("cloud_wf_sync", SystemClock.elapsedRealtime(), mergedCount.toString())
            }
        }
        val learned = if (run.workflowsEnabled && mission.allowWeb) store.plannerSummary() else ""
        val initial = recovery.isBlank()
        val candidates = mutableListOf<List<LightStep>>()
        val previous = mission.alternatives.firstOrNull()?.joinToString(" / ") { LightPlan.preview(it) }.orEmpty().take(1800)
        suspend fun propose(hint: String, repair: Boolean = false) {
            request()
            val proposed = withTimeoutOrNull(20_000L) {
                remote.planHybrid(settings, mission.command, learned, deviceContext = device,
                    pending = if (repair) pending else emptyList(),
                    replanContext = if (initial) "" else "$recovery\n$hint",
                    prePlanResearch = mission.state() + "\nRoute to consider if feasible: " + hint +
                        remote.planError.takeIf { it.isNotBlank() }?.let { "\nCorrect previous response: $it" }.orEmpty())
            }
            if (proposed == null) {
                if (remote.planError.isBlank() && !unavailable) {
                    mission.lastProblem = "Planner timed out before returning a valid plan."
                }
                return
            }
            val plan = if (repair) PlanDependencies.repair(proposed, pending) ?: run {
                mission.lastProblem = "Repair plan did not cleanly precede pending steps."
                return
            } else proposed
            if (plan.any { it is LightStep.Workflow } && (!run.workflowsEnabled || !mission.allowWeb)) {
                mission.lastProblem = "Saved workflows are disabled or web access is prohibited."
                return
            }
            val checked = if (plan.any { it is LightStep.Workflow })
                remote.verifyWorkflowSelections(settings, mission.command, plan, store, ::request) else plan
            val grounded = checked.map { if (it is LightStep.Web) it.copy(live = mission.requiresLiveSources) else it }
            if (mission.requiresLiveSources && mission.sources.isEmpty() && grounded.none { it is LightStep.Web }) {
                mission.lastProblem = "A fresh public fact requires a live web lookup before any output."
                return
            }
            val inadmissible = mission.admissibilityError(grounded)
            if (inadmissible != null) {
                mission.lastProblem = inadmissible
                AgentState.log("Plan candidate rejected locally: $inadmissible")
                return
            }
            if (grounded !in candidates) candidates.add(grounded)
        }
        val routes = mission.strategies.distinctBy { it.trim().lowercase() }.take(mission.effort.candidates)
        val repair = !initial && pending.isNotEmpty()
        if (initial) {
            propose(routes.firstOrNull() ?: "Simplest complete solution")
        } else if (repair) {
            propose("Return ONLY the replacement for the failed phase. Zerage will automatically append the pending steps. Preserve their inputs.", true)
        } else {
            propose("Adapt unused alternative to current state if appropriate: $previous")
        }
        repeat(3) { attempt ->
            active()
            if (candidates.isEmpty() && unavailable) {
                mission.lastProblem = remote.planUnavailable
                run.event("plan_generation", SystemClock.elapsedRealtime(), "unavailable")
                return null
            }
            val decision = if (candidates.isEmpty()) null else withTimeoutOrNull(20_000L) {
                submittedForReview = true
                remote.reviewPlanBeforeExecution(settings, mission.command, device,
                    mission.research.lastOrNull().orEmpty(), candidates.first(), candidates.drop(1),
                    mission.state() + "\n" + recovery, ::request)
            }
            if (candidates.isNotEmpty() && decision == null) {
                // A missing verdict is not a rejection. Changing the plan cannot fix the reviewer.
                mission.lastProblem = "Plan review unavailable or invalid. No revised action was executed."
                run.event("plan_critic", SystemClock.elapsedRealtime(), "unavailable")
                return null
            }
            val selected = decision?.takeIf { it.approved }?.let { candidates.getOrNull(it.choice) }
            run.event("plan_critic", SystemClock.elapsedRealtime(), if (selected == null) "rejected" else "approved")
            if (selected != null) {
                active()
                mission.lastProblem = ""
                mission.sizePlan(selected.size)
                if (initial) {
                    mission.alternatives.addAll(candidates.filter { it != selected })
                } else if (mission.alternatives.isNotEmpty()) mission.alternatives.removeAt(0)
                run.event("plan_choice", SystemClock.elapsedRealtime(), "${decision.choice}/${candidates.size}")
                return selected
            }
            val problem = decision?.critique?.takeIf { it.isNotBlank() }
                ?: mission.lastProblem.takeIf { candidates.isEmpty() && it.isNotBlank() }
                ?: if (candidates.isEmpty()) remote.planError.ifBlank { "No usable candidate" } else "Missing or invalid review"
            AgentState.log("Plan review: " + IndependentVerifier.clean(problem, 200))
            mission.lastProblem = IndependentVerifier.clean(problem, 200)
            if (attempt < 2) {
                val rejected = candidates.firstOrNull()?.joinToString { LightPlan.preview(it) }.orEmpty().take(1800)
                candidates.clear()
                if (mission.allowWeb && run.requests + 4 < mission.cap) {
                    val findings = withTimeoutOrNull(18_000L) {
                        remote.researchWithWebSynthesis(settings, device, mission.command,
                            failedPreview = rejected.take(360), failureReason = mission.lastProblem,
                            onApiRequest = ::request)
                    }
                    if (!findings.isNullOrBlank()) mission.research.add(findings)
                    run.event("critic_research", SystemClock.elapsedRealtime(),
                        if (findings.isNullOrBlank()) "empty" else "web")
                }
                val nextRoute = if (initial) routes.getOrNull(attempt + 1) else previous
                val revisePrefix = if (rejected.isNotBlank()) "Revise $rejected. " else "Previous plan was unusable. "
                propose(revisePrefix + "Return the entire remaining plan including any pending steps. " +
                    (decision?.critique ?: problem) +
                    nextRoute?.takeIf { it.isNotBlank() }?.let { " Consider this alternative if feasible: $it" }.orEmpty())
            }
        }
        return null
    }
}
