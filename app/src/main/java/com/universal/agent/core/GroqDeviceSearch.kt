package com.universal.agent.core

import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okio.BufferedSink
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Accepts an approved, app-built device question. No screen data or Android tools are attached. */
internal class GroqDeviceSearch(private val client: OkHttpClient = transport) {
    class Unverified : IllegalStateException("Couldn't verify Groq search results.")

    companion object {
        const val MODEL = "openai/gpt-oss-20b"
        private const val ENDPOINT = "https://api.groq.com/openai/v1/chat/completions"
        private const val MAX_BYTES = 256L * 1024
        private val transport by lazy {
            OkHttpClient.Builder().callTimeout(35, TimeUnit.SECONDS).readTimeout(35, TimeUnit.SECONDS)
                .followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false).build()
        }
    }

    suspend fun search(key: String, prompt: String): String {
        require(key.startsWith("gsk_") && key.length in 5..256 && key.all { it.code in 33..126 }) {
            "Check your Groq API key."
        }
        require(prompt.isNotBlank() && prompt.length <= 4096) { "Invalid search request." }
        val payload = JSONObject().put("model", MODEL)
            .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", prompt)))
            .put("tools", JSONArray().put(JSONObject().put("type", "browser_search")))
            .put("tool_choice", "required").put("reasoning_effort", "low").put("max_completion_tokens", 1024)
            .put("stream", false).toString().toByteArray(Charsets.UTF_8)
        val body = object : RequestBody() {
            override fun contentType() = "application/json".toMediaType()
            override fun contentLength() = payload.size.toLong()
            // Block HTTP follow-ups that could submit the same paid search twice.
            override fun isOneShot() = true
            override fun writeTo(sink: BufferedSink) { sink.write(payload) }
        }
        val request = Request.Builder().url(ENDPOINT).header("Authorization", "Bearer $key").post(body).build()
        return suspendCancellableCoroutine { continuation ->
            continuation.context[com.universal.agent.core.ProviderCallCounter]?.record()
            val call = client.newCall(request)
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                private fun fail(message: String) = continuation.resumeWithException(IllegalStateException(message))

                override fun onFailure(call: Call, e: IOException) = fail("Couldn't reach Groq search.")

                override fun onResponse(call: Call, response: Response) {
                    if (response.code != 200) {
                        response.close()
                        return fail("Groq search failed (HTTP ${response.code}).")
                    }
                    val text = runCatching {
                        response.use {
                            val data = checkNotNull(it.body)
                            check(data.contentType()?.subtype == "json" && !data.source().request(MAX_BYTES + 1))
                            decode(JSONObject(data.string()))
                        }
                    }.getOrNull()
                    if (text == null) continuation.resumeWithException(Unverified()) else continuation.resume(text)
                }
            })
        }
    }

    private fun decode(response: JSONObject): String {
        val choices = response.getJSONArray("choices")
        require(choices.length() == 1)
        val choice = choices.getJSONObject(0)
        val message = choice.getJSONObject("message")
        require(choice.getString("finish_reason") == "stop" && message.getString("role") == "assistant")
        require(message.isNull("refusal") && message.isNull("tool_calls") && message.isNull("function_call"))
        // Only the provider's server-side trace counts. Reasoning, citations and answer text cannot prove a search.
        val trace = message.getJSONArray("executed_tools")
        require((0 until trace.length()).any { hasSearchResult(trace.getJSONObject(it)) })
        return (message.get("content") as String).trim().also { require(it.length in 1..8192) }
    }

    private fun hasSearchResult(tool: JSONObject): Boolean {
        if (!tool.isNull("error")) return false
        val kind = tool.optString("type")
        val name = tool.optString("name")
        if (name !in setOf("browser.search", "browser_search") && kind !in setOf("browser_search", "browser.search")) return false
        val output = (tool.opt("output") as? String)?.trim().orEmpty()
        if (output.isNotEmpty() && !output.startsWith("error", true)) return true
        fun hasSource(results: JSONArray?): Boolean = results != null && (0 until results.length()).any {
            val url = results.optJSONObject(it)?.opt("url") as? String
            url != null && (url.startsWith("https://") || url.startsWith("http://"))
        }
        return hasSource(tool.optJSONArray("browser_results")) || hasSource(tool.optJSONObject("search_results")?.optJSONArray("results"))
    }
}
