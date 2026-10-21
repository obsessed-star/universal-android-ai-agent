package com.universal.agent.grok

import kotlinx.coroutines.delay
import okhttp3.Headers

/** Shared between tasks: starting again must not ignore the last server cooldown. */
object GroqRateBudget {
    private data class Budget(val notBefore: Long, val remaining: Long?, val resetAt: Long)
    private val budgets = mutableMapOf<String, Budget>()
    @Synchronized fun waitMillis(model: String, estimatedTokens: Long, now: Long): Long {
        val budget = budgets[model] ?: return 0
        val tokenWait = if(budget.remaining != null && budget.remaining < estimatedTokens) budget.resetAt else 0
        return (maxOf(budget.notBefore, tokenWait) - now).coerceAtLeast(0)
    }
    suspend fun awaitTurn(model: String, estimatedTokens: Long, onWait: (Long) -> Unit) {
        val wait = waitMillis(model, estimatedTokens, System.currentTimeMillis())
        if(wait > 0) { onWait((wait + 999) / 1000); delay(wait) }
    }
    @Synchronized fun record(model: String, headers: Headers, status: Int, now: Long = System.currentTimeMillis()) {
        val retry = if(status == 429) headers["retry-after"]?.toDoubleOrNull()?.times(1000)?.toLong()?.coerceIn(0, 86_400_000) ?: 60_000 else 8_000L
        val reset = durationMillis(headers["x-ratelimit-reset-tokens"].orEmpty())
        budgets[model] = Budget(now + retry, headers["x-ratelimit-remaining-tokens"]?.toLongOrNull(), now + reset)
    }
    fun durationMillis(value: String): Long {
        val pieces = Regex("([0-9]+(?:\\.[0-9]+)?)(ms|h|m|s)").findAll(value)
        return pieces.sumOf { it.groupValues[1].toDouble() * when(it.groupValues[2]) { "h" -> 3_600_000; "m" -> 60_000; "s" -> 1000; else -> 1 } }.toLong().coerceIn(0, 86_400_000)
    }
}
