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

/** Native Anthropic Messages transport; Zerage remains responsible for validating and running actions. */
class ClaudeProvider(
    private val apiKey: String,
    private val model: String = MODEL,
    private val beforeRequest: () -> Unit = {},
    private val baseUrl: String = BASE_URL,
    private val client: OkHttpClient = OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(55, TimeUnit.SECONDS).callTimeout(65, TimeUnit.SECONDS)
        .followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false).build()
) : AiProvider {
    @Volatile private var active: Call? = null

    override fun cancel() { active?.cancel() }

    override suspend fun models(): List<String> {
        val data = request("/models", null).getJSONArray("data")
        return (0 until data.length()).map { data.getJSONObject(it).getString("id") }
    }

    suspend fun completeText(prompt: String, instructions: String): String {
        val input = JSONArray().put(JSONObject().put("role", "user").put("content", prompt))
        val reply = normalize(request("/messages", body(input, JSONArray(), instructions, "auto", 160)), emptySet())
        val result = reply.getJSONArray("output").getJSONObject(0)
        require(result.getString("type") == "message") { "Claude returned a non-text response." }
        return result.getJSONArray("content").getJSONObject(0).getString("text")
    }

    override suspend fun respond(input: JSONArray, tools: JSONArray, instructions: String, toolChoice: Any): JSONObject {
        val names = (0 until tools.length()).map { tools.getJSONObject(it).getString("name") }.toSet()
        return normalize(request("/messages", body(input, tools, instructions, toolChoice, 1400)), names)
    }

    private fun body(input: JSONArray, tools: JSONArray, instructions: String, choice: Any, maxTokens: Int): JSONObject {
        val history = GroqProtocol.messages(input, instructions)
        val messages = JSONArray()
        for (i in 1 until history.length()) {
            val item = history.getJSONObject(i)
            val role = if (item.getString("role") == "assistant") "assistant" else "user"
            val blocks = JSONArray()
            if (item.getString("role") == "tool") {
                blocks.put(JSONObject().put("type", "tool_result").put("tool_use_id", item.getString("tool_call_id"))
                    .put("content", item.getString("content")))
            } else {
                val parts = item.optJSONArray("content")
                if (parts == null) {
                    val value = item.opt("content")
                    if (value is String && value.isNotBlank()) blocks.put(text(value))
                } else {
                    for (partIndex in 0 until parts.length()) {
                        val part = parts.getJSONObject(partIndex)
                        when (part.getString("type")) {
                            "text" -> part.getString("text").takeIf { it.isNotBlank() }?.let { blocks.put(text(it)) }
                            "image_url" -> {
                                val url = part.getJSONObject("image_url").getString("url")
                                val image = IMAGE.matchEntire(url) ?: error("Claude requires an inline supported image.")
                                val source = JSONObject().put("type", "base64").put("media_type", image.groupValues[1])
                                    .put("data", image.groupValues[2])
                                blocks.put(JSONObject().put("type", "image").put("source", source))
                            }
                            else -> error("Unsupported content for Claude.")
                        }
                    }
                }
                item.optJSONArray("tool_calls")?.let { calls ->
                    for (callIndex in 0 until calls.length()) {
                        val call = calls.getJSONObject(callIndex)
                        val function = call.getJSONObject("function")
                        blocks.put(JSONObject().put("type", "tool_use").put("id", call.getString("id"))
                            .put("name", function.getString("name")).put("input", JSONObject(function.getString("arguments"))))
                    }
                }
            }
            if (blocks.length() != 0) {
                val previous = messages.optJSONObject(messages.length() - 1)
                if (previous?.optString("role") == role) {
                    val content = previous.getJSONArray("content")
                    for (blockIndex in 0 until blocks.length()) content.put(blocks.get(blockIndex))
                } else {
                    messages.put(JSONObject().put("role", role).put("content", blocks))
                }
            }
        }
        require(messages.length() > 0 && messages.getJSONObject(0).getString("role") == "user") {
            "Claude needs a user message before assistant history."
        }
        val payload = JSONObject().put("model", model).put("max_tokens", maxTokens)
            .put("system", history.getJSONObject(0).getString("content")).put("messages", messages)
        if (tools.length() != 0) {
            val definitions = JSONArray()
            val names = mutableSetOf<String>()
            for (i in 0 until tools.length()) {
                val tool = tools.getJSONObject(i)
                val name = tool.getString("name")
                names += name
                definitions.put(JSONObject().put("name", name).put("description", tool.optString("description"))
                    .put("input_schema", tool.getJSONObject("parameters")))
            }
            val selection = JSONObject()
            when (choice) {
                "required" -> selection.put("type", "any")
                "auto" -> selection.put("type", "auto")
                "none" -> selection.put("type", "none")
                is JSONObject -> {
                    val name = choice.getString("name")
                    require(name in names) { "Requested Claude tool is not available." }
                    selection.put("type", "tool").put("name", name)
                }
                else -> error("Unsupported Claude tool choice.")
            }
            if (choice != "none") selection.put("disable_parallel_tool_use", true)
            payload.put("tools", definitions).put("tool_choice", selection)
        }
        return payload
    }

    private fun normalize(reply: JSONObject, allowed: Set<String>): JSONObject {
        val reason = reply.getString("stop_reason")
        require(reason in setOf("end_turn", "tool_use", "stop_sequence")) { "Claude returned an incomplete or declined response." }
        val parts = reply.getJSONArray("content")
        val strings = mutableListOf<String>()
        var call: JSONObject? = null
        for (i in 0 until parts.length()) {
            val part = parts.getJSONObject(i)
            when (part.getString("type")) {
                "text" -> strings += part.getString("text")
                "tool_use" -> {
                    check(call == null && reason == "tool_use") { "Claude returned more than one action or an inconsistent reply." }
                    val name = part.getString("name")
                    require(name in allowed) { "Claude requested an unoffered action. Nothing ran." }
                    call = JSONObject().put("type", "function_call").put("call_id", part.getString("id"))
                        .put("name", name).put("arguments", part.getJSONObject("input").toString())
                }
            }
        }
        val output = JSONArray()
        if (call != null) output.put(call)
        else {
            require(reason != "tool_use" && strings.any { it.isNotBlank() }) { "Claude returned no usable result." }
            val content = JSONArray().put(JSONObject().put("type", "output_text").put("text", strings.joinToString("\n")))
            output.put(JSONObject().put("type", "message").put("role", "assistant").put("content", content))
        }
        return JSONObject().put("status", "completed").put("output", output)
    }

    private suspend fun request(path: String, data: JSONObject?): JSONObject = suspendCancellableCoroutine { cont ->
        require(acceptsKey(apiKey)) { "Enter a valid Claude API key." }
        val request = Request.Builder().url(baseUrl + path).header("x-api-key", apiKey)
            .header("anthropic-version", "2023-06-01")
        if (data != null) request.post(data.toString().toRequestBody("application/json".toMediaType()))
        cont.context[com.universal.agent.core.ProviderCallCounter]?.record()
        val call = client.newCall(request.build())
        active = call
        cont.invokeOnCancellation { call.cancel() }
        try {
            beforeRequest()
        } catch (e: Exception) {
            call.cancel()
            if (active === call) active = null
            cont.resumeWithException(e)
            return@suspendCancellableCoroutine
        }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (active === call) active = null
                if (cont.isActive) cont.resumeWithException(IOException("Claude disconnected or timed out."))
            }
            override fun onResponse(call: Call, response: Response) {
                try {
                    response.use {
                        if (it.code == 429) throw GroqRateLimitException(GroqRateBudget.retryAfterMillis(it.headers),statusMessage(it.code))
                        if (!it.isSuccessful) error(statusMessage(it.code))
                        val source = it.body?.source() ?: error("Claude returned an empty response.")
                        check(!source.request(MAX_RESPONSE_BYTES + 1)) { "Claude response exceeded Zerage's limit." }
                        val result = JSONObject(source.readUtf8())
                        if (cont.isActive) cont.resume(result)
                    }
                } catch (e: Exception) {
                    val safe = if (e is org.json.JSONException) IllegalStateException("Claude returned invalid JSON.") else e
                    if (cont.isActive) cont.resumeWithException(safe)
                } finally {
                    if (active === call) active = null
                }
            }
        })
    }

    companion object {
        const val ID = "claude"
        const val MODEL = "claude-sonnet-4-6"
        const val BASE_URL = "https://api.anthropic.com/v1"
        private const val MAX_RESPONSE_BYTES = 3_000_000L
        private val IMAGE = Regex("^data:(image/(?:png|jpeg|webp|gif));base64,([A-Za-z0-9+/=]+)$")

        fun acceptsKey(value: String) = value.startsWith("sk-ant-") && value.length > 7 && value.none(Char::isWhitespace)
        private fun text(value: String) = JSONObject().put("type", "text").put("text", value)
        private fun statusMessage(code: Int): String = when (code) {
            401 -> "Claude rejected the saved API key (401)."
            402 -> "Claude credit or plan limit reached (402)."
            403 -> "This Claude account cannot access the selected model (403)."
            404 -> "The selected Claude model or endpoint is unavailable (404)."
            429 -> "Claude quota or rate limit reached (429)."
            else -> "Claude request failed (HTTP $code). No new phone action ran."
        }
    }
}
