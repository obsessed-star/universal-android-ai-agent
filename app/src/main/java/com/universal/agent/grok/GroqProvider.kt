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
    private val key: String,
    private val model: String,
    private val beforeRequest: () -> Unit = {},
    private val baseUrl: String = "https://api.groq.com/openai/v1",
    private val client: OkHttpClient = OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS).readTimeout(55, TimeUnit.SECONDS).callTimeout(65, TimeUnit.SECONDS).retryOnConnectionFailure(false).build(),
    private val onWait: (Long) -> Unit = {}
) : AiProvider {
    @Volatile private var active: Call? = null
    private var nextEstimate = 4000L
    override suspend fun awaitReady() { GroqRateBudget.awaitTurn(model,nextEstimate,onWait) }
    override fun cancel() { active?.cancel() }
    override suspend fun models(): List<String> {
        val data = request("/models", null).getJSONArray("data")
        return (0 until data.length()).map { data.getJSONObject(it).getString("id") }.sorted()
    }
    override suspend fun respond(input: JSONArray, tools: JSONArray, instructions: String, toolChoice: Any): JSONObject {
        require(key.isNotBlank()) { "Groq API anahtarı girilmemiş. console.groq.com anahtarını kaydedin." }
        require(!key.startsWith("xai-")) { "xAI anahtarı Groq için kullanılamaz" }
        require(!model.startsWith("grok-")) { "Grok modeli Groq'da kullanılamaz. Groq model listesinden seçim yapın." }
        val choice = if(toolChoice is JSONObject) JSONObject().put("type", "function").put("function", JSONObject().put("name", toolChoice.getString("name"))) else toolChoice
        val messages = GroqProtocol.messages(input, instructions)
        com.universal.agent.core.AgentState.debugLedger.value = messages.getJSONObject(0).optString("content").substringAfter("Executed tool receipts in order", "").take(1000)
        val body = JSONObject().put("model", model).put("messages", messages).put("tools", GroqProtocol.tools(tools))
            .put("tool_choice", choice).put("parallel_tool_calls", false).put("max_completion_tokens", 1000).put("temperature", 0)
        nextEstimate=body.toString().length / 3L + 1000
        GroqRateBudget.awaitTurn(model,nextEstimate,onWait)
        beforeRequest()
        return GroqProtocol.normalize(request("/chat/completions", body))
    }
    private suspend fun request(path: String, payload: JSONObject?): JSONObject = suspendCancellableCoroutine { cont ->
        val builder = Request.Builder().url(baseUrl + path).header("Authorization", "Bearer $key").header("Content-Type", "application/json")
        if(payload != null) builder.post(payload.toString().toRequestBody("application/json".toMediaType()))
        val call = client.newCall(builder.build()); active = call; cont.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) { if(cont.isActive) cont.resumeWithException(IOException("Groq bağlantısı kesildi veya zaman aşımı oldu. Otomatik tekrar yapılmadı.")) }
            override fun onResponse(call: Call, response: Response) {
                response.use {
                    try {
                        val text = response.body?.string().orEmpty()
                        check(text.length <= 3_000_000) { "Groq yanıtı çok büyük" }
                        if(payload != null) GroqRateBudget.record(model, response.headers, response.code)
                        if(!response.isSuccessful) {
                            val retry = response.header("retry-after")?.toDoubleOrNull()?.let { " Yaklaşık ${kotlin.math.ceil(it).toLong()} saniye sonra yeniden başlatabilirsin." }.orEmpty()
                            error(errorMessage(response.code, text) + if(response.code == 429) retry else "")
                        }
                        val json = JSONObject(text)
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
                code == "tool_use_failed" -> "Model geçerli araç çağrısı üretemedi. llama-3.3-70b-versatile modelini deneyin."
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
