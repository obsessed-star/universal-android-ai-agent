package com.universal.agent.core

import com.universal.agent.grok.AiProvider
import com.universal.agent.grok.ProviderFactory
import com.universal.agent.storage.SecureSettings
import kotlinx.coroutines.CancellationException

/** A run owns its provider and request budget. Local actions never prepare a cloud provider. */
internal class ScreenModel(
    private val settings: SecureSettings, private val run: TaskRun,
    private val usesCloud: Boolean, private val localRewardRun: Boolean, private val requestBudget: Int,
    providerOverride: AiProvider?, private val quotaObserver: suspend () -> Boolean,
    private val bindProvider: (AiProvider?) -> Unit
) {
    private var taskProvider = providerOverride
    val ready get() = taskProvider != null
    init {
        providerOverride?.setQuotaWaitObserver(quotaObserver)
        bindProvider(providerOverride)
    }

    suspend fun providerForDecision(): AiProvider? {
        if (!usesCloud || run.requests >= requestBudget) return null
        taskProvider?.let { return it }
        val prepared = try {
            ProviderFactory.prepare(settings, beforeRequest = {
                check(run.requests < requestBudget) { "Deneme istek sınırına ulaşıldı; görev tamamlanmadı" }
                run.requests++
                settings.requests += 1
            })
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
