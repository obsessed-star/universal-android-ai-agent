package com.universal.agent.grok

import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class GrokProvider(
    private val key: String,
    private val model: String,
    private val beforeRequest: () -> Unit = {},
    private val baseUrl: String = "https://api.x.ai/v1",
    private val client: OkHttpClient = OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS).readTimeout(55, TimeUnit.SECONDS).callTimeout(65, TimeUnit.SECONDS).retryOnConnectionFailure(false).build()
) : AiProvider {
    @Volatile private var active: Call? = null
    override fun cancel() { active?.cancel() }
    override suspend fun models(): List<String> {
        val data = request("/models", null).getJSONArray("data")
        return (0 until data.length()).map { data.getJSONObject(it).getString("id") }.sorted()
    }
    override suspend fun respond(input: JSONArray, tools: JSONArray, instructions: String, toolChoice: Any): JSONObject {
        require(key.isNotBlank()) { "API anahtarı boş" }; require(model.isNotBlank()) { "Model seçilmemiş" }
        beforeRequest()
        val body = JSONObject().put("model", model).put("store", false).put("input", input).put("instructions", instructions)
            .put("tools", tools).put("tool_choice", toolChoice).put("parallel_tool_calls", false).put("max_output_tokens", 1400)
        return request("/responses", body)
    }
    private suspend fun request(path: String, payload: JSONObject?): JSONObject = suspendCancellableCoroutine { cont ->
        val builder = Request.Builder().url(baseUrl + path).header("Authorization", "Bearer $key").header("Content-Type", "application/json")
        if (payload != null) builder.post(payload.toString().toRequestBody("application/json".toMediaType()))
        val call = client.newCall(builder.build()); active = call
        cont.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) { if (cont.isActive) cont.resumeWithException(IOException("Grok bağlantısı kesildi veya zaman aşımına uğradı. İşlem durdu.")) }
            override fun onResponse(call: Call, response: Response) {
                response.use {
                    try {
                        if (!response.isSuccessful) error(errorMessage(response.code))
                        val text = response.body?.string() ?: error("Boş API yanıtı")
                        require(text.length <= 3_000_000) { "API yanıtı çok büyük" }
                        val json = JSONObject(text)
                        if (json.has("error") && !json.isNull("error")) error("Grok hata yanıtı verdi; görev durduruldu")
                        if (cont.isActive) cont.resume(json)
                    } catch (e: Exception) { if (cont.isActive) cont.resumeWithException(e) }
                }
            }
        })
    }
    companion object {
        fun errorMessage(code: Int) = when(code) {
            401 -> "API anahtarı geçersiz veya süresi dolmuş (401)."
            402 -> "Bakiye/kredi yetersiz (402). Ücretli kullanıma geçilmedi; görev durdu."
            403 -> "Model veya API erişimine izin verilmiyor (403)."
            404 -> "Model veya API yolu bulunamadı (404). Model listesini yenileyin."
            429 -> "Kota ya da hız sınırı (429). Otomatik tekrar yapılmadı; görev durdu."
            in 500..599 -> "xAI servisi geçici olarak kullanılamıyor ($code). Görev durdu."
            else -> "Grok isteği reddedildi ($code). Model ve parametreleri kontrol edin."
        }
    }
}
