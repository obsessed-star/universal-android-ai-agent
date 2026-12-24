package com.universal.agent.grok

import org.json.JSONObject

/** Typhoon Chat Completions uses native functions and text-only planning. */
internal object TyphoonCloud {
    const val ID = "typhoon"
    const val BASE_URL = "https://api.opentyphoon.ai/v1"
    const val MODEL = "typhoon-v2.5-30b-a3b-instruct"

    fun acceptsKey(value: String) = value.isNotBlank() && value.none(Char::isWhitespace) &&
        listOf("gsk_", "xai-", "sk-or-v1-", "sk-proj-").none { value.startsWith(it) }

    fun request(body: JSONObject): JSONObject {
        require(body.getString("model") in OrbitModels.options(ID))
        val result = JSONObject(body.toString())
        if (result.has("max_completion_tokens")) result.put("max_tokens", result.remove("max_completion_tokens"))
        result.remove("reasoning_effort")
        result.remove("parallel_tool_calls")
        // Typhoon documents native tools and prompt-based JSON, not schema-constrained decoding.
        result.remove("tool_choice")
        result.remove("response_format")
        val messages = result.getJSONArray("messages")
        for (index in 0 until messages.length()) {
            val message = messages.getJSONObject(index)
            val parts = message.optJSONArray("content") ?: continue
            val text = (0 until parts.length()).joinToString("\n") { partIndex ->
                val part = parts.getJSONObject(partIndex)
                check(part.optString("type") == "text") { "Typhoon is text-only in Zerage." }
                part.getString("text")
            }
            message.put("content", text)
        }
        return result
    }

    fun error(status: Int): String = when (status) {
        401 -> "Typhoon rejected the saved API key (401)."
        403 -> "This Typhoon account cannot access the selected model (403)."
        429 -> "Typhoon quota or rate limit reached (429)."
        402 -> "Typhoon credit or plan limit reached (402)."
        else -> "Typhoon request failed (HTTP $status). No new phone action ran."
    }
}
