package com.universal.agent.grok
import org.json.JSONObject

/** Provider admission cost can exceed reported usage; learn only explicit TPM request counts. */
object GroqQuotaEstimate {
    fun quotaKind(body:String):String {
        val text=runCatching {JSONObject(body).optJSONObject("error")?.optString("message").orEmpty()}.getOrDefault("")
        return Regex("\\((TPD|RPD|TPM|ITPM|OTPM|RPM)\\)",RegexOption.IGNORE_CASE).find(text)?.groupValues?.get(1)?.uppercase(java.util.Locale.ROOT).orEmpty()
    }
    private val scales=mutableMapOf<String,Double>()
    @Synchronized fun estimate(key:String,base:Long):Long=kotlin.math.ceil(base*(scales[key] ?: 1.0)).toLong()
    @Synchronized fun learn(key:String,base:Long,requested:Long) {
        if(base<=0 || requested<=0) return
        val needed=(requested.toDouble()/base*1.02).coerceIn(1.0,8.0)
        scales[key]=maxOf(scales[key] ?: 1.0,needed)
    }
    @Synchronized fun clear(key:String) {scales.remove(key)}
    data class TokenLimit(val limit:Long,val used:Double,val requested:Long,val inputOnly:Boolean,val outputOnly:Boolean=false)
    fun tokenLimit(body:String):TokenLimit? {
        val error=runCatching {JSONObject(body).optJSONObject("error")}.getOrNull() ?: return null
        val text=error.optString("message")
        val kind=Regex("\\((ITPM|OTPM|TPM)\\)",RegexOption.IGNORE_CASE).find(text)?.groupValues?.get(1) ?: return null
        val match=Regex("Limit\\s+([0-9]+),(?:\\s*Used\\s+([0-9]+(?:\\.[0-9]+)?),)?\\s*Requested\\s+~?([0-9]+)",RegexOption.IGNORE_CASE).find(text) ?: return null
        val limit=match.groupValues[1].toLongOrNull() ?: return null
        val used=match.groupValues[2].takeIf {it.isNotBlank()}?.toDoubleOrNull() ?: 0.0
        val requested=match.groupValues[3].toLongOrNull() ?: return null
        if(limit !in 1..1_000_000 || requested !in 1..1_000_000 || !used.isFinite() || used<0) return null
        return TokenLimit(limit,used,requested,kind.equals("ITPM",true),kind.equals("OTPM",true))
    }
    fun requestedTokens(body:String):Long=tokenLimit(body)?.requested ?: 0
}
