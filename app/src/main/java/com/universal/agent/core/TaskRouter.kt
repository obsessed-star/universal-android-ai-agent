package com.universal.agent.core

/** Pure route selection. An explicit app scope never grants access to other Android packages. */
internal data class TaskRoute(
    val steps: List<LightStep>?, val localRewardRun: Boolean, val askPlanner: Boolean, val usesCloud: Boolean, val rejectList: Boolean
)

internal object TaskRouter {
    fun resolve(command: String, targetPackage: String?, workflow: SettingsWorkflow?, allowLocalRewards: Boolean,
                allowTextPlan: Boolean, cloud: Boolean, cloudReady: Boolean, plannerReady: Boolean,
                groqFirst: Boolean = false): TaskRoute {
        val localRewardRun = allowLocalRewards && !targetPackage.isNullOrBlank() && TaskMemory.requiresRewardReceipt(command)
        val alwaysUseAiPlanner = (allowTextPlan || groqFirst) && !cloud && targetPackage == null && workflow == null && plannerReady
        if (alwaysUseAiPlanner) {
            return TaskRoute(steps = null, localRewardRun = false, askPlanner = true, usesCloud = false, rejectList = false)
        }
        val steps = when {
            workflow != null -> workflow.sections.map { LightStep.Settings(it) }
            targetPackage == null -> LightPlan.parse(command)
            targetPackage == ChromeTask.PACKAGE -> ChromeTask.request(command)?.let { listOf(LightStep.Chrome(it)) }
            else -> null
        }
        val badList = !plannerReady && targetPackage == null && workflow == null && steps == null && LightPlan.expectsCompleteLocalPlan(command)
        val usesCloud = cloud && !badList && steps == null && (!localRewardRun || cloudReady)
        val askPlanner = !badList && allowTextPlan && !cloud && steps == null && targetPackage == null && workflow == null &&
            plannerReady && RemotePlan.eligible(command)
        return TaskRoute(steps, localRewardRun, askPlanner, usesCloud, badList)
    }
}
