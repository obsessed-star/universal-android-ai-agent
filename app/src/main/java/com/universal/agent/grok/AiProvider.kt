package com.universal.agent.grok

import org.json.JSONArray
import org.json.JSONObject

interface AiProvider {
    fun setQuotaWaitObserver(observer:suspend ()->Boolean) {}
    fun readyWaitMillis(visual:Boolean=false):Long=0L
    suspend fun awaitReady(visual:Boolean=false) {}
    suspend fun tryAlternateQuotaKey():Boolean=false
    suspend fun models(): List<String> = error("This provider cannot list models.")
    suspend fun respond(input: JSONArray, tools: JSONArray, instructions: String, toolChoice: Any = "auto"): JSONObject
    fun cancel()
}

/** Extension point only; no local weights or inference engine is bundled. */
class LocalModelProvider : AiProvider {
    override suspend fun respond(input: JSONArray, tools: JSONArray, instructions: String, toolChoice: Any): JSONObject = error("No local model engine is installed.")
    override fun cancel() = Unit
}
