package com.universal.agent.grok

import org.json.JSONArray
import org.json.JSONObject

interface AiProvider {
    fun setQuotaWaitObserver(observer:suspend ()->Boolean) {}
    fun readyWaitMillis(visual:Boolean=false):Long=0L
    suspend fun awaitReady(visual:Boolean=false) {}
    suspend fun tryAlternateQuotaKey():Boolean=false
    suspend fun models(): List<String> = error("Model listesi bu sağlayıcıda kullanılamıyor")
    suspend fun respond(input: JSONArray, tools: JSONArray, instructions: String, toolChoice: Any = "auto"): JSONObject
    fun cancel()
}

/** Extension point only; no local weights or inference engine is bundled. */
class LocalModelProvider : AiProvider {
    override suspend fun respond(input: JSONArray, tools: JSONArray, instructions: String, toolChoice: Any): JSONObject = error("Yerel model motoru bu sürümde kurulu değil")
    override fun cancel() = Unit
}
