package com.universal.agent.grok

import org.json.JSONObject

internal object OpenRouterNemotron {
    const val ID = "openrouter"
    const val BASE_URL = "https://openrouter.ai/api/v1"
    const val MODEL = "nvidia/nemotron-3.5-super-vl:free"
    fun request(body: JSONObject): JSONObject {
        val model=body.getString("model")
        require(model in OrbitModels.options(ID) && model.endsWith(":free"))
        val result = JSONObject(body.toString())
        if (result.has("max_completion_tokens")) result.put("max_tokens", result.remove("max_completion_tokens"))
        result.remove("reasoning_effort")
        result.remove("parallel_tool_calls")
        result.put("reasoning", JSONObject().put("exclude", true).also {
            if(model==MODEL) it.put("enabled",false) else it.put("effort","low")
        })
        result.put("provider", JSONObject().put("require_parameters", false).put("allow_fallbacks", false))
        return result
    }
}
