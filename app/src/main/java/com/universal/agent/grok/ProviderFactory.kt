package com.universal.agent.grok

import com.universal.agent.storage.SecureSettings

object ProviderFactory {
    @Volatile private var availableGroqModels:Set<String> = emptySet()
    suspend fun prepare(settings: SecureSettings, beforeRequest: () -> Unit = {}): AiProvider {
        if(settings.providerId == "groq") {
            val available = create(settings).models()
            availableGroqModels=available.toSet()
            if(settings.model !in available) settings.model = GroqModels.recommend(available)
        }
        return create(settings, beforeRequest)
    }
    fun create(settings: SecureSettings, beforeRequest: () -> Unit = {}): AiProvider =
        if(settings.providerId == "groq") GroqProvider(settings.readKey(), settings.model, beforeRequest,
            onWait = { seconds -> com.universal.agent.core.AgentState.log("Groq hız sınırı için ${seconds} saniye bekleniyor • Durdur ile iptal edebilirsin") },
            visionModel="qwen/qwen3.8-27b".takeIf {settings.imageConsent && it in availableGroqModels},
            fallbackKey=settings.readBackupKey(),onQuotaKeyChanged={
                val previous=settings.readKey();val next=settings.readBackupKey()
                settings.saveKey(next);settings.saveBackupKey(previous)
                com.universal.agent.core.AgentState.log("Groq • Diğer kayıtlı anahtara geçildi; bilinen kota süreleri korunuyor")
            })
        else GrokProvider(settings.readKey(), settings.model, beforeRequest)
    fun visionSupported(settings: SecureSettings) = settings.providerId == "xai" || settings.model in setOf("qwen/qwen3.6-27b", "qwen/qwen3.8-27b") ||
        (settings.providerId=="groq" && "qwen/qwen3.8-27b" in availableGroqModels)
}
