package com.universal.agent.grok

/** Only models/endpoints offered as free. Account billing on other providers is not assumed. */
internal object QuotaFallbackPolicy {
    val order = listOf("gemini", "zai", "typhoon", "openrouter")
    fun isFree(provider: String, model: String): Boolean = when(provider) {
        "gemini" -> model in setOf(
            GeminiCloud.GEMMA_4_31B,
            GeminiCloud.GEMMA_4_26B,
            GeminiCloud.GEMMA_3_27B,
            GeminiCloud.MODEL,
            GeminiCloud.LITE_MODEL,
            GeminiCloud.LEGACY_MODEL
        )
        "zai" -> model == ZaiCloud.FREE_MODEL || model == ZaiCloud.FREE_TEXT_MODEL
        "typhoon" -> model in OrbitModels.options(provider)
        "openrouter" -> model.endsWith(":free") && model in OrbitModels.options(provider)
        else -> false
    }
}
