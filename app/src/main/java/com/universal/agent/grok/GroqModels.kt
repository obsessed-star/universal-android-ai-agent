package com.universal.agent.grok

object GroqModels {
    val toolModels = listOf("openai/gpt-oss-120b", "openai/gpt-oss-20b", "llama-3.3-70b-versatile", "llama-3.1-8b-instant", "qwen/qwen3.8-27b", "qwen/qwen3.6-27b", "moonshotai/kimi-k2-instruct-0905", "moonshotai/kimi-k2-instruct")
    fun recommend(available: List<String>): String = toolModels.firstOrNull { it in available }
        ?: error("No verified model with tool support was found for this account. Check your provider's model permissions.")
}
