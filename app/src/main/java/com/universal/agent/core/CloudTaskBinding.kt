package com.universal.agent.core

import com.universal.agent.storage.SecureSettings

/** Identifies both the saved selection and this request's provider. Never writes preferences. */
internal data class CloudTaskBinding(
    val primary: String,
    val primaryModel: String,
    val provider: String = primary,
    val model: String = primaryModel
) {
    fun matches(primaryNow: String, primaryModelNow: String, providerModelNow: String, allowed: Boolean): Boolean =
        allowed && primary == primaryNow && primaryModel == primaryModelNow && model == providerModelNow

    fun appSettings(configured: SecureSettings, fromPlanner: Boolean = true): SecureSettings? {
        if (configured.providerId != primary || configured.model != primaryModel) return null
        if (!fromPlanner) return configured.takeIf { provider==primary && matches(it.providerId,it.model,it.model,it.agentReady) }
        if (!configured.groqTextReady) return null
        val effective = if (provider == primary) configured else configured.forProvider(provider)
        val allowed = if (provider == primary) effective.directGroqAvailableForResearch
            else effective.eligibleQuotaBackup(appScope = true)
        return effective.takeIf { matches(configured.providerId, configured.model, it.model, allowed) }
    }
}
