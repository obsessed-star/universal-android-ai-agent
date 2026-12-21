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
        require(key.isNotBlank()) { "API key is empty" }; require(model.isNotBlank()) { "No model selected" }
        beforeRequest()
        val body = JSONObject().put("model", model).put("store", false).put("input", input).put("instructions", instructions)
            .put("tools", tools).put("tool_choice", toolChoice).put("parallel_tool_calls", false).put("max_output_tokens", 1400)
        return request("/responses", body)
    }
    private suspend fun request(path: String, payload: JSONObject?): JSONObject = suspendCancellableCoroutine { cont ->
        val builder = Request.Builder().url(baseUrl + path).header("Authorization", "Bearer $key").header("Content-Type", "application/json")
        if (payload != null) builder.post(payload.toString().toRequestBody("application/json".toMediaType()))
        cont.context[com.universal.agent.core.ProviderCallCounter]?.record()
        val call = client.newCall(builder.build()); active = call
        cont.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) { if (cont.isActive) cont.resumeWithException(IOException("Grok disconnected or timed out. Task stopped.")) }
            override fun onResponse(call: Call, response: Response) {
                response.use {
                    try {
                        if (!response.isSuccessful) error(errorMessage(response.code))
                        val text = response.body?.string() ?: error("Empty API response")
                        require(text.length <= 3_000_000) { "API response too large" }
                        val json = JSONObject(text)
                        if (json.has("error") && !json.isNull("error")) error("Grok returned an error. Task stopped.")
                        if (cont.isActive) cont.resume(json)
                    } catch (e: Exception) { if (cont.isActive) cont.resumeWithException(e) }
                }
            }
        })
    }
    companion object {
        fun errorMessage(code: Int) = when(code) {
            401 -> "Invalid or expired API key (401)."
            402 -> "Insufficient credit (402). Task stopped without switching to paid usage."
            403 -> "Model or API access denied (403)."
            404 -> "Model or API endpoint not found (404). Refresh the model list."
            429 -> "Quota or rate limit reached (429). Task stopped without retrying."
            in 500..599 -> "xAI is temporarily unavailable ($code). Task stopped."
            else -> "Grok rejected the request ($code). Check the model and parameters."
        }
    }
}
