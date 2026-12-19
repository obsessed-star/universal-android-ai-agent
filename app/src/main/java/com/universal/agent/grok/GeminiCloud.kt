package com.universal.agent.grok

import org.json.JSONObject

internal object GeminiCloud {
    const val ID = "gemini"
    const val BASE_URL = "https://generativelanguage.googleapis.com/v1beta/openai"
    const val MODEL = "gemini-3.8-flash"
    const val LITE_MODEL = "gemini-3.5-flash-lite"
    const val LEGACY_MODEL = "gemini-2.5-flash"
    const val PRO_MODEL = "gemini-2.5-pro"
    const val GEMMA_4_31B = "gemma-4-31b-it"
    const val GEMMA_4_26B = "gemma-4-26b-a4b-it"
    const val GEMMA_3_27B = "gemma-3-27b-it"
    val MODELS = listOf(GEMMA_4_31B, LITE_MODEL, GEMMA_4_26B, GEMMA_3_27B, MODEL, LEGACY_MODEL, PRO_MODEL)

    fun acceptsKey(value: String): Boolean =
        (value.startsWith("AIza") || value.startsWith("AQ.")) &&
            value.length >= 20 &&
            value.none(Char::isWhitespace)

    fun request(body: JSONObject): JSONObject {
        val model = body.getString("model")
        require(model in MODELS) { "Unsupported Gemini model: $model" }
        val result = JSONObject(body.toString())
        if (result.has("max_completion_tokens")) {
            result.put("max_tokens", result.remove("max_completion_tokens"))
        }
        result.remove("parallel_tool_calls")
        result.remove("reasoning_effort")
        if (result.optJSONObject("response_format")?.optString("type") == "json_schema") {
            result.put("response_format", JSONObject().put("type", "json_object"))
        }
        return result
    }

    fun normalizeToolArguments(response: JSONObject) {
        val choices = response.optJSONArray("choices") ?: return
        for (i in 0 until choices.length()) {
            val calls = choices.optJSONObject(i)?.optJSONObject("message")?.optJSONArray("tool_calls") ?: continue
            for (j in 0 until calls.length()) {
                val call = calls.optJSONObject(j)?.optJSONObject("function") ?: continue
                (call.opt("arguments") as? JSONObject)?.let { call.put("arguments", it.toString()) }
            }
        }
    }

    fun error(status: Int, body: String = ""): String {
        val rawMessage = runCatching {
            val root = JSONObject(body)
            val errObj = root.optJSONObject("error") ?: root.optJSONArray("error")?.optJSONObject(0)
            errObj?.optString("message").orEmpty()
        }.getOrDefault("").trim()
        val message = rawMessage
            .replace(Regex("(?:AIza|AQ\\.)[A-Za-z0-9._-]+"), "[redacted]")
            .take(200)
        val detailTag = if (message.isNotBlank()) " • $message" else ""
        return when (status) {
            401, 403 -> "Gemini rejected the saved API key ($status)$detailTag"
            429 -> "Gemini quota or rate limit reached (429)$detailTag"
            400 -> "Gemini rejected the request (400)$detailTag"
            else -> "Gemini request failed (HTTP $status)$detailTag"
        }
    }
}
