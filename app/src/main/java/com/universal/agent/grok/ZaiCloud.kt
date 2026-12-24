package com.universal.agent.grok

import org.json.JSONObject

internal object ZaiCloud {
    const val ID = "zai"
    const val BASE_URL = "https://api.z.ai/api/paas/v4"
    const val FREE_MODEL = "glm-4.6v-flash"
    const val FREE_TEXT_MODEL = "glm-4.7-flash"
    const val PAID_MODEL = "glm-5.3-flash"
    val MODELS = setOf(FREE_MODEL, FREE_TEXT_MODEL, PAID_MODEL)

    fun acceptsKey(value: String) = value.isNotBlank() && value.none(Char::isWhitespace) &&
        listOf("gsk_", "xai-", "sk-").none { value.startsWith(it) }

    fun request(body: JSONObject): JSONObject {
        val model = body.getString("model")
        require(model in MODELS)
        val result = JSONObject(body.toString())
        val completion = result.remove("max_completion_tokens") as? Number
        val tokens = completion?.toInt() ?: 512
        result.put("max_tokens", if(model == PAID_MODEL) maxOf(tokens,512) else tokens)
        result.remove("parallel_tool_calls")
        result.remove("reasoning_effort")
        val reasoningRequired = model == PAID_MODEL
        result.put("thinking", JSONObject().put("type", if(reasoningRequired) "enabled" else "disabled").put("clear_thinking",true))
        if(reasoningRequired) result.put("reasoning_effort","low")
        val format = result.remove("response_format")
        if(format != null && model == PAID_MODEL) result.put("response_format",JSONObject().put("type","json_object"))
        result.put("do_sample",false)
        result.remove("temperature")
        if((result.optJSONArray("tools")?.length() ?: 0) > 0) result.put("tool_choice","auto") else result.remove("tool_choice")
        val messages = result.getJSONArray("messages")
        for(index in 0 until messages.length()) {
            val message = messages.getJSONObject(index)
            val parts = message.optJSONArray("content") ?: continue
            if(OrbitModels.vision(ID,model)) {
                for(partIndex in 0 until parts.length()) {
                    val part = parts.getJSONObject(partIndex)
                    check(part.optString("type") == "text" ||
                        (part.optString("type") == "image_url" && part.optJSONObject("image_url")?.optString("url")?.startsWith("data:image/")==true))
                }
                continue
            }
            message.put("content",(0 until parts.length()).joinToString("\n") { partIndex ->
                val part = parts.getJSONObject(partIndex)
                check(part.optString("type") == "text") { "Z.ai uses text only in this Zerage version." }
                part.getString("text")
            })
        }
        return result
    }

    fun normalizeToolArguments(response: JSONObject) {
        val choices = response.getJSONArray("choices")
        for(i in 0 until choices.length()) {
            val calls = choices.getJSONObject(i).getJSONObject("message").optJSONArray("tool_calls") ?: continue
            for(j in 0 until calls.length()) {
                val call = calls.getJSONObject(j).getJSONObject("function")
                (call.opt("arguments") as? JSONObject)?.let { call.put("arguments",it.toString()) }
            }
        }
    }

    data class ApiError(val code: String, val message: String) {
        val isInsufficientBalance: Boolean get() = code == "1113"
        val isRateLimit: Boolean get() = !isInsufficientBalance && (
            code in setOf("1302", "1303", "1305") ||
                message.contains("rate", ignoreCase = true) ||
                message.contains("concurrency", ignoreCase = true) ||
                message.contains("too many", ignoreCase = true)
            )
    }

    fun parseError(body: String): ApiError {
        val err = runCatching { JSONObject(body).optJSONObject("error") }.getOrNull()
        val code = err?.opt("code")?.toString().orEmpty().trim().take(40)
        val rawMessage = err?.optString("message").orEmpty().trim()
        val message = rawMessage
            .replace(Regex("(?:gsk_|sk-|xai-)[A-Za-z0-9_-]+"), "[redacted]")
            .take(200)
        return ApiError(code, message)
    }

    fun error(status: Int, body: String = ""): String {
        val apiError = if (body.isNotBlank()) parseError(body) else ApiError("", "")
        val codeTag = if (apiError.code.isNotBlank()) " • code=${apiError.code}" else ""
        val detailTag = if (apiError.message.isNotBlank()) " • ${apiError.message}" else ""
        return when (status) {
            401 -> "Z.ai rejected the saved API key (401$codeTag)."
            403 -> "This Z.ai account cannot access the selected model (403$codeTag)."
            429 -> if (apiError.isInsufficientBalance)
                "Z.ai insufficient balance or no active resource package (429$codeTag)$detailTag"
            else
                "Z.ai rate or concurrency limit reached (429$codeTag)$detailTag"
            else -> "Z.ai request failed (HTTP $status$codeTag). No new phone action ran."
        }
    }
}
