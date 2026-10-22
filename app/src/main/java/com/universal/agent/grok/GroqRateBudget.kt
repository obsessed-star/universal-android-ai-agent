package com.universal.agent.grok

import kotlinx.coroutines.delay
import okhttp3.Headers

/** Shared between tasks: starting again must not ignore the last server cooldown. */
object GroqRateBudget {
    private data class Budget(val recordedAt:Long, val notBefore: Long, val remaining: Long?, val limit:Long?, val resetAt: Long, val requestResetAt:Long)
    private val budgets = mutableMapOf<String, Budget>()
    @Synchronized fun clear(model:String) {budgets.remove(model)}
    @Synchronized fun waitMillis(model: String, estimatedTokens: Long, now: Long): Long {
        val budget = budgets[model] ?: return 0
        var tokenReadyAt=0L
        if(budget.remaining!=null && now<budget.resetAt && estimatedTokens>0) {
            // TPM is a replenishing budget. Wait for this request's deficit, not a full bucket.
            val limit=budget.limit
            tokenReadyAt=if(limit!=null && limit>0 && estimatedTokens<=limit) {
                val replenished=(now-budget.recordedAt).coerceAtLeast(0)*limit/60_000.0
                val deficit=estimatedTokens-budget.remaining-replenished
                if(deficit>0) minOf(budget.resetAt,now+kotlin.math.ceil(deficit*60_000/limit).toLong()+100) else 0L
            } else if(budget.remaining<estimatedTokens) budget.resetAt else 0L
        }
        return (maxOf(budget.notBefore, tokenReadyAt,budget.requestResetAt) - now).coerceAtLeast(0)
    }
    suspend fun awaitTurn(model: String, estimatedTokens: Long, onWait: (Long) -> Unit) {
        val wait = waitMillis(model, estimatedTokens, System.currentTimeMillis())
        if(wait > 0) { onWait((wait + 999) / 1000); delay(wait) }
    }
    @Synchronized fun record(model: String, headers: Headers, status: Int, now: Long = System.currentTimeMillis()) {
        // Rejected generations can still consume tokens. Trust their complete quota
        // headers, but do not erase a known budget on a headerless validation error.
        if(status !in 200..299 && status!=429 &&
            (headers["x-ratelimit-remaining-tokens"]?.toLongOrNull()==null ||
             headers["x-ratelimit-limit-tokens"]?.toLongOrNull()==null ||
             headers["x-ratelimit-reset-tokens"].isNullOrBlank())) return
        val retry = if(status == 429) retryAfterMillis(headers,now) else 0L
        val reset = durationMillis(headers["x-ratelimit-reset-tokens"].orEmpty())
        val requestsExhausted=headers["x-ratelimit-remaining-requests"]?.toLongOrNull()==0L
        budgets[model] = Budget(now,now + retry, headers["x-ratelimit-remaining-tokens"]?.toLongOrNull(),
            headers["x-ratelimit-limit-tokens"]?.toLongOrNull(),now + reset,
            if(requestsExhausted) now+durationMillis(headers["x-ratelimit-reset-requests"].orEmpty()) else 0L)
    }
    fun retryAfterMillis(headers:Headers,now:Long=System.currentTimeMillis()):Long {
        val numeric=headers["retry-after"]?.toDoubleOrNull()?.takeIf { it.isFinite() && it>=0 }
        if(numeric!=null) return kotlin.math.ceil(numeric*1000).toLong().coerceIn(1,86_400_000)
        val date=runCatching {java.time.ZonedDateTime.parse(headers["retry-after"],java.time.format.DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli()-now}.getOrNull()
        if(date!=null) return date.coerceIn(1,86_400_000)
        val reset=durationMillis(headers["x-ratelimit-reset-tokens"].orEmpty())
        val requestReset=if(headers["x-ratelimit-remaining-requests"]=="0") durationMillis(headers["x-ratelimit-reset-requests"].orEmpty()) else 0L
        return maxOf(reset,requestReset,1000L)
    }
    fun durationMillis(value: String): Long {
        val pieces = Regex("([0-9]+(?:\\.[0-9]+)?)(ms|h|m|s)").findAll(value)
        return pieces.sumOf { it.groupValues[1].toDouble() * when(it.groupValues[2]) { "h" -> 3_600_000; "m" -> 60_000; "s" -> 1000; else -> 1 } }.toLong().coerceIn(0, 86_400_000)
    }
}
