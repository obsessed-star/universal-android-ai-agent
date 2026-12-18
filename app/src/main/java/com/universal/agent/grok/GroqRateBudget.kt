package com.universal.agent.grok

import kotlinx.coroutines.delay
import okhttp3.Headers
import org.json.JSONArray
import org.json.JSONObject

/** Shared between tasks: starting again must not ignore the last server cooldown. */
object GroqRateBudget {
    private data class Budget(val recordedAt:Long, val notBefore: Long, val remaining: Long?, val limit:Long?, val resetAt: Long, val requestResetAt:Long)
    private val budgets = mutableMapOf<String, Budget>()
    @Synchronized fun snapshot(now:Long=System.currentTimeMillis()):String {
        val rows=JSONArray()
        budgets.filterValues {maxOf(it.notBefore,it.resetAt,it.requestResetAt)>now}.entries.toList().takeLast(256).forEach {(id,b)->
            rows.put(JSONArray(listOf(id,b.recordedAt,b.notBefore,b.remaining ?: JSONObject.NULL,
                b.limit ?: JSONObject.NULL,b.resetAt,b.requestResetAt)))
        }
        return JSONObject().put("version",1).put("budgets",rows).toString()
    }
    @Synchronized fun restore(saved:String,now:Long=System.currentTimeMillis()) {
        if(saved.isBlank() || saved.length>128000) return
        runCatching {
            val root=JSONObject(saved)
            if(root.optInt("version")!=1) return
            val rows=root.getJSONArray("budgets")
            if(rows.length()>256) return
            for(i in 0 until rows.length()) {
                val row=rows.optJSONArray(i) ?: continue
                if(row.length()!=7) continue
                val id=row.optString(0)
                if(id.length !in 1..512) continue
                val recorded=row.optLong(1,-1);val notBefore=row.optLong(2,-1)
                val reset=row.optLong(5,-1);val requests=row.optLong(6,-1)
                if(recorded !in 0..now || listOf(notBefore,reset,requests).any {it<0 || it>now+86_400_000} ||
                    maxOf(notBefore,reset,requests)<=now) continue
                val remaining=if(row.isNull(3)) null else row.optLong(3,-1)
                val limit=if(row.isNull(4)) null else row.optLong(4,-1)
                if(remaining?.let {it !in 0..100_000_000}==true || limit?.let {it !in 1..100_000_000}==true) continue
                if((budgets[id]?.recordedAt ?: -1)<recorded)
                    budgets[id]=Budget(recorded,notBefore,remaining,limit,reset,requests)
            }
        }
    }
    @Synchronized fun clear(model:String) {budgets.remove(model);budgets.remove("$model#ITPM");budgets.remove("$model#OTPM")}
    @Synchronized fun waitMillis(model: String, estimatedTokens: Long, now: Long,estimatedOutputTokens:Long=0): Long {
        return maxOf(waitFor(budgets[model],estimatedTokens,now),waitFor(budgets["$model#ITPM"],estimatedTokens,now),waitFor(budgets["$model#OTPM"],estimatedOutputTokens,now))
    }
    private fun waitFor(budget:Budget?,estimatedTokens:Long,now:Long):Long {
        if(budget==null) return 0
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
    suspend fun awaitTurn(model: String, estimatedTokens: Long, onWait: (Long) -> Unit,estimatedOutputTokens:Long=0) {
        val wait = waitMillis(model, estimatedTokens, System.currentTimeMillis(),estimatedOutputTokens)
        if(wait > 0) { onWait((wait + 999) / 1000); delay(wait) }
    }
    @Synchronized fun record(model: String, headers: Headers, status: Int, now: Long = System.currentTimeMillis(), estimatedTokens:Long=0) {
        // Rejected generations can still consume tokens. Trust their complete quota
        // headers, but do not erase a known budget on a headerless validation error.
        if(status !in 200..299 && status!=429 &&
            (headers["x-ratelimit-remaining-tokens"]?.toLongOrNull()==null ||
             headers["x-ratelimit-limit-tokens"]?.toLongOrNull()==null ||
             headers["x-ratelimit-reset-tokens"].isNullOrBlank())) return
        if(status in 200..299 && estimatedTokens>0) budgets["$model#ITPM"]?.let {input->
            val limit=input.limit ?: return@let
            val replenished=(now-input.recordedAt).coerceAtLeast(0)*limit/60_000.0
            val remaining=(minOf(limit.toDouble(),(input.remaining ?: 0)+replenished)-estimatedTokens).coerceAtLeast(0.0).toLong()
            budgets["$model#ITPM"]=Budget(now,0,remaining,limit,now+kotlin.math.ceil((limit-remaining)*60_000.0/limit).toLong(),0)
        }
        val retry = if(status == 429) retryAfterMillis(headers,now) else 0L
        val reset = durationMillis(headers["x-ratelimit-reset-tokens"].orEmpty())
        val requestsExhausted=headers["x-ratelimit-remaining-requests"]?.toLongOrNull()==0L
        budgets[model] = Budget(now,now + retry, headers["x-ratelimit-remaining-tokens"]?.toLongOrNull(),
            headers["x-ratelimit-limit-tokens"]?.toLongOrNull(),now + reset,
            if(requestsExhausted) now+durationMillis(headers["x-ratelimit-reset-requests"].orEmpty()) else 0L)
    }
    @Synchronized fun recordTokenError(model:String,body:String,now:Long=System.currentTimeMillis()) {
        val details=GroqQuotaEstimate.tokenLimit(body) ?: return
        if(!details.inputOnly && !details.outputOnly) return
        val remaining=(details.limit-details.used).coerceAtLeast(0.0).toLong()
        budgets[model+(if(details.outputOnly) "#OTPM" else "#ITPM")]=Budget(now,0,remaining,details.limit,
            now+kotlin.math.ceil(details.used*60_000/details.limit).toLong(),0)
    }
    @Synchronized fun recordOutputUsage(model:String,tokens:Long,now:Long=System.currentTimeMillis()) {
        if(tokens<=0) return
        val budget=budgets["$model#OTPM"] ?: return
        val limit=budget.limit ?: return
        val replenished=(now-budget.recordedAt).coerceAtLeast(0)*limit/60_000.0
        val remaining=(minOf(limit.toDouble(),(budget.remaining ?: 0)+replenished)-tokens).coerceAtLeast(0.0).toLong()
        budgets["$model#OTPM"]=Budget(now,0,remaining,limit,now+kotlin.math.ceil((limit-remaining)*60_000.0/limit).toLong(),0)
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
