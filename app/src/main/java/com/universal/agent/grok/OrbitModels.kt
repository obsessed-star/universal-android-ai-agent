package com.universal.agent.grok

/** Explicit provider-scoped model choices: never cross providers or substitute another model. */
internal object OrbitModels {
    fun options(provider: String): List<String> = when(provider) {
        "gemini" -> GeminiCloud.MODELS
        "groq" -> listOf(GroqModels.QWEN, "openai/gpt-oss-120b")
        "openrouter" -> listOf(OpenRouterNemotron.MODEL, "openai/gpt-oss-120b:free")
        "typhoon" -> listOf(TyphoonCloud.MODEL, "typhoon-v2.1-12b-instruct")
        "zai" -> listOf(ZaiCloud.FREE_MODEL, ZaiCloud.FREE_TEXT_MODEL, ZaiCloud.PAID_MODEL)
        "claude" -> listOf(ClaudeProvider.MODEL, "claude-haiku-5-5")
        else -> emptyList()
    }

    fun vision(provider: String,model: String) = when(provider) {
        "gemini" -> model in options(provider)
        "groq" -> model == GroqModels.QWEN
        "openrouter" -> model == OpenRouterNemotron.MODEL
        "zai" -> model in setOf(ZaiCloud.FREE_MODEL,ZaiCloud.PAID_MODEL)
        "claude" -> model in options(provider)
        "xai" -> true
        else -> false
    }
}
