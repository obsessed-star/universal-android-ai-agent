package com.universal.agent.grok

object GroqModels {
    const val QWEN = "qwen/qwen3.8-27b"
    val toolModels = listOf(QWEN)
    fun recommend(available: List<String>): String = QWEN.takeIf { it in available }
        ?: error("Qwen 3.8 27B is unavailable on this Groq account. No other model was used.")
}
