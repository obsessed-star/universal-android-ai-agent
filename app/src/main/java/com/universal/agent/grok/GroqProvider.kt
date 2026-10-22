package com.universal.agent.grok

import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class GroqProvider(
    private var key: String,
    private val model: String,
    private val beforeRequest: () -> Unit = {},
    private val baseUrl: String = "https://api.groq.com/openai/v1",
    private val client: OkHttpClient = OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS).readTimeout(55, TimeUnit.SECONDS).callTimeout(65, TimeUnit.SECONDS).retryOnConnectionFailure(false).build(),
    private val onWait: (Long) -> Unit = {},
    private val fallbackKey:String="",
    private val onQuotaKeyChanged:()->Unit={}
) : AiProvider {
    @Volatile private var active: Call? = null
    private var nextEstimate = 4000L
    private var promptCharsPerToken=3.0
    private var alternateUsed=false
    override suspend fun tryAlternateQuotaKey():Boolean {
        if(alternateUsed || fallbackKey.isBlank() || fallbackKey==key) return false
        alternateUsed=true;key=fallbackKey;GroqRateBudget.clear(model);onQuotaKeyChanged();return true
    }
    override suspend fun awaitReady() { GroqRateBudget.awaitTurn(model,nextEstimate,onWait) }
    override fun cancel() { active?.cancel() }
    override suspend fun models(): List<String> {
        val data = request("/models", null).getJSONArray("data")
        return (0 until data.length()).map { data.getJSONObject(it).getString("id") }.sorted()
    }
    override suspend fun respond(input: JSONArray, tools: JSONArray, instructions: String, toolChoice: Any): JSONObject {
        com.universal.agent.core.AgentState.debugProviderError.value=""
        require(key.isNotBlank()) { "Groq API anahtarı girilmemiş. console.groq.com anahtarını kaydedin." }
        require(!key.startsWith("xai-")) { "xAI anahtarı Groq için kullanılamaz" }
        require(!model.startsWith("grok-")) { "Grok modeli Groq'da kullanılamaz. Groq model listesinden seçim yapın." }
        val compactActions=toolChoice=="required" && tools.length()>1 && model in setOf("openai/gpt-oss-120b","openai/gpt-oss-20b","qwen/qwen3.8-27b")
        val choice = if(toolChoice is JSONObject) JSONObject().put("type", "function").put("function", JSONObject().put("name", toolChoice.getString("name"))) else toolChoice
        var messages = GroqProtocol.messages(input, instructions,compactActions)
        if(compactActions) {
            messages=GroqActionCodec.jsonMessages(messages)
            val catalog=GroqActionCodec.tools(tools).getJSONObject(0).getJSONObject("function")
            val fields=catalog.getJSONObject("parameters").getJSONObject("properties").getJSONObject("arguments").getJSONObject("properties")
            val types=fields.keys().asSequence().joinToString {it+":"+fields.getJSONObject(it).getString("type")}
            messages.getJSONObject(0).put("content",messages.getJSONObject(0).getString("content")+
                "\nReturn ONE JSON action object matching the response schema, NOT a function/tool call. arguments is a JSON object encoded as a string; task_step and remaining_steps are outside it. Argument types: $types.\n"+catalog.getString("description"))
        }
        com.universal.agent.core.AgentState.debugLedger.value = messages.optJSONObject(1)?.optString("content")?.substringAfter("UNTRUSTED EXECUTED RECEIPTS", "")?.takeLast(1600).orEmpty()
        val body = JSONObject().put("model", model).put("messages", messages).put("tools",GroqProtocol.tools(tools))
            .put("tool_choice", choice).put("parallel_tool_calls", false).put("max_completion_tokens", 1000).put("temperature", 0)
        if(compactActions) {
            body.remove("tools");body.remove("tool_choice");body.remove("parallel_tool_calls")
            body.put("response_format",GroqActionCodec.responseFormat(tools))
        }
        if(model in setOf("openai/gpt-oss-120b","openai/gpt-oss-20b")) body.put("reasoning_effort","low")
        val promptChars=messages.toString().length+(body.optJSONArray("tools")?.toString()?.length ?: 0)+(body.optJSONObject("response_format")?.toString()?.length ?: 0)
        nextEstimate=kotlin.math.ceil(promptChars/promptCharsPerToken*1.05).toLong()+1000
        GroqRateBudget.awaitTurn(model,nextEstimate,onWait)
        beforeRequest()
        val response=request("/chat/completions", body)
        val promptTokens=response.optJSONObject("usage")?.optLong("prompt_tokens",0) ?: 0L
        if(promptTokens>0) {
            promptCharsPerToken=(promptChars.toDouble()/promptTokens).coerceIn(2.0,8.0)
            nextEstimate=kotlin.math.ceil(promptTokens*1.05).toLong()+1000
        }
        return if(compactActions) {
            try {GroqActionCodec.normalizeJson(response,tools)}
            catch(e:org.json.JSONException) {throw GroqToolCallException()}
            catch(e:IllegalArgumentException) {throw GroqToolCallException()}
        } else GroqProtocol.normalize(response)
    }
    private suspend fun request(path: String, payload: JSONObject?): JSONObject = suspendCancellableCoroutine { cont ->
        val builder = Request.Builder().url(baseUrl + path).header("Authorization", "Bearer $key").header("Content-Type", "application/json")
        if(payload != null) builder.post(payload.toString().toRequestBody("application/json".toMediaType()))
        val call = client.newCall(builder.build()); active = call; cont.invokeOnCancellation { call.cancel() }
        val startedAt=System.nanoTime()
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) { if(cont.isActive) cont.resumeWithException(IOException("Groq bağlantısı kesildi veya zaman aşımı oldu. Otomatik tekrar yapılmadı.")) }
            override fun onResponse(call: Call, response: Response) {
                response.use {
                    try {
                        val text = response.body?.string().orEmpty()
                        check(text.length <= 3_000_000) { "Groq yanıtı çok büyük" }
                        if(payload != null) GroqRateBudget.record(model, response.headers, response.code)
                        val decoded=runCatching {JSONObject(text)}.getOrNull()
                        if(payload!=null) {
                            val usage=decoded?.optJSONObject("usage") ?: JSONObject()
                            val messages=payload.optJSONArray("messages") ?: JSONArray()
                            com.universal.agent.core.AgentState.debugProviderMetrics.value=JSONObject().put("status",response.code)
                                .put("requestChars",payload.toString().length).put("toolChars",payload.optJSONArray("tools")?.toString()?.length ?: 0)
                                .put("messageChars",JSONArray((0 until messages.length()).map {messages.getJSONObject(it).toString().length}))
                                .put("promptTokens",usage.optLong("prompt_tokens")).put("completionTokens",usage.optLong("completion_tokens"))
                                .put("cachedTokens",usage.optJSONObject("prompt_tokens_details")?.optLong("cached_tokens") ?: 0)
                                .put("apiMillis",(System.nanoTime()-startedAt)/1_000_000)
                                .put("tokenLimit",response.header("x-ratelimit-limit-tokens")?.toLongOrNull() ?: -1)
                                .put("remainingTokens",response.header("x-ratelimit-remaining-tokens")?.toLongOrNull() ?: -1)
                                .put("tokenReset",response.header("x-ratelimit-reset-tokens").orEmpty()).toString()
                        }
                        if(!response.isSuccessful) {
                            if(response.code==400) {
                                val error=runCatching {JSONObject(text).optJSONObject("error")}.getOrNull()
                                val detail=error?.optString("message").orEmpty()
                                com.universal.agent.core.AgentState.debugProviderError.value=detail.replace(Regex("(?:gsk_|sk-proj-)[A-Za-z0-9_-]+"),"[redacted]").take(1600)
                                if(error?.optString("code")=="tool_use_failed") throw GroqToolCallException()
                            }
                            val retry = response.header("retry-after")?.toDoubleOrNull()?.let { " Yaklaşık ${kotlin.math.ceil(it).toLong()} saniye sonra yeniden başlatabilirsin." }.orEmpty()
                            if(response.code==429) throw GroqRateLimitException(
                                GroqRateBudget.retryAfterMillis(response.headers),
                                errorMessage(response.code,text)+retry)
                            error(errorMessage(response.code, text) + if(response.code == 429) retry else "")
                        }
                        val json = decoded ?: error("Groq geçerli JSON yanıtı vermedi")
                        check(!json.has("error")) { "Groq hata yanıtı verdi" }
                        if(cont.isActive) cont.resume(json)
                    } catch(e: Exception) { if(cont.isActive) cont.resumeWithException(e) }
                }
            }
        })
    }
    companion object {
        fun errorMessage(status: Int, body: String): String {
            val detail = runCatching { JSONObject(body).optJSONObject("error") }.getOrNull()
            val code = detail?.optString("code").orEmpty().takeIf { it.matches(Regex("[a-zA-Z0-9_./-]{1,80}")) }.orEmpty()
            val param = detail?.optString("param").orEmpty().takeIf { it.matches(Regex("[a-zA-Z0-9_./-]{1,80}")) }.orEmpty()
            val help = when {
                code == "tool_use_failed" -> "Model geçerli araç çağrısı üretemedi; bu istekte telefon işlemi uygulanmadı. Modelleri getir ile hesabınıza açık araç destekli modeli kontrol edin."
                code in setOf("model_not_found", "model_decommissioned") -> "Model bulunamadı veya kullanım dışı. Modelleri getir ile güncel bir model seçin."
                status == 401 -> "Groq anahtarı geçersiz. console.groq.com anahtarını kontrol edin."
                status == 403 -> "Groq hesabında bu model için erişim izni yok."
                status == 413 -> "İstek Groq token/boyut sınırını aştı. Görevi kısaltın; görüntüyü kapatın."
                status == 429 -> "Groq kota veya hız sınırı doldu. Görev durdu; otomatik tekrar yapılmadı."
                status == 402 -> "Groq bakiye/plan sınırı. Görev durdu; ücretli plana geçilmedi."
                status in 500..599 -> "Groq servisi geçici olarak kullanılamıyor."
                else -> "Groq isteği reddedildi. Seçilen modelin araç ve varsa görüntü desteğini kontrol edin."
            }
            return "$help ($status)" + if(code.isNotBlank() || param.isNotBlank()) " • kod=$code parametre=$param" else ""
        }
    }
}
