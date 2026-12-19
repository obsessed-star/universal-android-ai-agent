package com.universal.agent.core

import com.universal.agent.grok.AiProvider
import com.universal.agent.grok.ProviderFactory
import com.universal.agent.storage.SecureSettings
import kotlinx.coroutines.CancellationException

/** A run owns its provider and request budget. Local actions never prepare a cloud provider. */
internal class ScreenModel(
    private val settings: SecureSettings, private val run: TaskRun,
    private val usesCloud: Boolean, private val localRewardRun: Boolean, private val requestBudget: Int,
    providerOverride: AiProvider?, private val modelOverride: String?, private val quotaObserver: suspend () -> Boolean,
    private val beforeSend: () -> Unit = {},
    private val maxAdmissionWaitMillis: Long = 45_000L,
    private val bindProvider: (AiProvider?) -> Unit
) {
    private var taskProvider = providerOverride
    private var billingSettings = settings
    private var quotaSwitched = false
    val providerLabel get() = billingSettings.providerLabel
    val ready get() = taskProvider != null
    private val initialProvider = settings.providerId
    private val initialModel = settings.model
    val canRequestScopedImage get() = !quotaSwitched && settings.providerId == initialProvider &&
        settings.model == initialModel && settings.cloudConsent && settings.billingConfirmed &&
        ProviderFactory.visionSupported(settings)
    val imageRecipient get() = "${settings.providerLabel} ($initialModel)"
    init {
        providerOverride?.setQuotaWaitObserver(quotaObserver)
        bindProvider(providerOverride)
    }

    fun quotaBackup(): SecureSettings? = if (quotaSwitched || run.requests >= requestBudget) null
        else settings.quotaFallback(setOf(billingSettings.providerId),appScope=true)

    fun switchToQuotaBackup(next: SecureSettings) {
        check(!quotaSwitched && next.providerId != billingSettings.providerId && next.eligibleQuotaBackup(appScope=true))
        taskProvider?.cancel()
        taskProvider = null
        bindProvider(null)
        billingSettings = next
        quotaSwitched = true
    }

    suspend fun providerForDecision(): AiProvider? {
        if(quotaSwitched) check(billingSettings.eligibleQuotaBackup(appScope=true)) { "Quota backup access was turned off." }
        if (!usesCloud || run.requests >= requestBudget) return null
        taskProvider?.let { return it }
        val prepared = try {
            val countRequest = {
                beforeSend()
                check(run.requests < requestBudget) { "Request limit reached. Task incomplete." }
                run.requests++
                billingSettings.requests += 1
            }
            if (quotaSwitched || modelOverride == null) ProviderFactory.createForModel(billingSettings, billingSettings.model, countRequest, maximumAdmissionWaitMillis = maxAdmissionWaitMillis)
            else ProviderFactory.createForModel(billingSettings, modelOverride, countRequest, maximumAdmissionWaitMillis = maxAdmissionWaitMillis)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!localRewardRun) throw e
            return null
        }
        prepared.setQuotaWaitObserver(quotaObserver)
        taskProvider = prepared
        bindProvider(prepared)
        return prepared
    }
}
