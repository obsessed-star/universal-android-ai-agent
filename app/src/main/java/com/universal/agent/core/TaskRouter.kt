package com.universal.agent.core

/** Pure route selection. An explicit app scope never grants access to other Android packages. */
internal data class TaskRoute(
    val steps: List<LightStep>?, val localRewardRun: Boolean, val askPlanner: Boolean, val usesCloud: Boolean
)

internal object TaskRouter {
    fun resolve(command: String, targetPackage: String?, workflow: SettingsWorkflow?, allowLocalRewards: Boolean,
                allowTextPlan: Boolean, cloud: Boolean, cloudReady: Boolean, plannerReady: Boolean): TaskRoute {
        val localRewardRun = allowLocalRewards && !targetPackage.isNullOrBlank() && TaskMemory.requiresRewardReceipt(command)
        val steps = when {
            workflow != null -> workflow.sections.map { LightStep.Settings(it) }
            targetPackage == null -> LightPlan.parse(command)
            targetPackage == ChromeTask.PACKAGE -> ChromeTask.request(command)?.let { listOf(LightStep.Chrome(it)) }
            else -> null
        }
        val usesCloud = cloud && steps == null && (!localRewardRun || cloudReady)
        val askPlanner = allowTextPlan && !cloud && steps == null && targetPackage == null && workflow == null &&
            plannerReady && RemotePlan.eligible(command)
        return TaskRoute(steps,localRewardRun,askPlanner,usesCloud)
    }
}
