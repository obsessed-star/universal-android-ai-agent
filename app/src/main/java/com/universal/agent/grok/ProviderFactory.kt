package com.universal.agent.grok

import com.universal.agent.storage.SecureSettings

object ProviderFactory {
    suspend fun prepare(settings: SecureSettings, beforeRequest: () -> Unit = {}): AiProvider {
        if(settings.providerId == "groq") {
            val available = create(settings).models()
            check(settings.model in available) { "The selected Groq model is unavailable. Zerage did not switch models." }
        }
        return create(settings, beforeRequest)
    }
    fun create(settings: SecureSettings, beforeRequest: () -> Unit = {}): AiProvider =
        createForModel(settings, settings.model, beforeRequest)

    internal fun createForModel(settings: SecureSettings, model: String, beforeRequest: () -> Unit,
                                maximumAdmissionWaitMillis:Long?=null): AiProvider =
        if(settings.providerId == "groq") GroqProvider(settings.readKey(), model.also { require(it in OrbitModels.options("groq")) }, beforeRequest,
            initialQuotaState=settings.groqQuotaState,onQuotaUpdated={settings.groqQuotaState=it},
            maximumAdmissionWaitMillis=maximumAdmissionWaitMillis,
            onWait = { seconds -> com.universal.agent.core.AgentState.log("Groq rate limit. Waiting ${seconds} seconds. Tap Stop to cancel.") },
            visionModel=model.takeIf {OrbitModels.vision("groq", it)},
            fallbackKeys=settings.readBackupKeys(),onQuotaKeyChanged={ next->
                settings.activateGroqKey(next)
                com.universal.agent.core.AgentState.log("Groq switched to an available saved key and kept existing quota timers.")
            })
        else if(settings.providerId == GeminiCloud.ID) {
            require(model in OrbitModels.options(GeminiCloud.ID))
            val key = settings.readKey()
            require(GeminiCloud.acceptsKey(key)) { "Check your Gemini API key." }
            GroqProvider(key, model, beforeRequest, baseUrl = GeminiCloud.BASE_URL,
                onWait = { seconds -> com.universal.agent.core.AgentState.log("Gemini rate limit. Waiting ${seconds}s. Tap Stop to cancel.") },
                visionModel = model.takeIf { OrbitModels.vision("gemini", it) },
                maximumAdmissionWaitMillis = maximumAdmissionWaitMillis ?: 30_000, gemini = true)
        } else if(settings.providerId == OpenRouterNemotron.ID) {
            require(model in OrbitModels.options(OpenRouterNemotron.ID))
            GroqProvider(settings.readKey(), model, beforeRequest, baseUrl = OpenRouterNemotron.BASE_URL,
                visionModel = model.takeIf { OrbitModels.vision("openrouter", it) }, maximumAdmissionWaitMillis = 30_000, openRouter = true)
        } else if(settings.providerId == TyphoonCloud.ID) {
            require(model in OrbitModels.options(TyphoonCloud.ID))
            GroqProvider(settings.readKey(), model, beforeRequest, baseUrl = TyphoonCloud.BASE_URL,
                maximumAdmissionWaitMillis = maximumAdmissionWaitMillis ?: 30_000, typhoon = true)
        } else if(settings.providerId == ZaiCloud.ID) {
            require(model in ZaiCloud.MODELS)
            val key = settings.readKey()
            require(ZaiCloud.acceptsKey(key)) { "Check your Z.ai API key." }
            GroqProvider(key, model, beforeRequest, baseUrl = ZaiCloud.BASE_URL,
                onWait = { seconds -> com.universal.agent.core.AgentState.log("Z.ai rate limit. Waiting ${seconds}s. Tap Stop to cancel.") },
                visionModel = model.takeIf { OrbitModels.vision("zai", it) },
                maximumAdmissionWaitMillis = maximumAdmissionWaitMillis ?: 30_000, zai = true)
        } else if(settings.providerId == ClaudeProvider.ID) {
            ClaudeProvider(settings.readKey(), model.also {require(it in OrbitModels.options("claude"))}, beforeRequest)
        } else GrokProvider(settings.readKey(), settings.model, beforeRequest)
    fun visionSupported(settings: SecureSettings) = OrbitModels.vision(settings.providerId,settings.model)
}
