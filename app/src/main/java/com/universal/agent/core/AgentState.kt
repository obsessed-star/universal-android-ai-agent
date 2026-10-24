package com.universal.agent.core

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object AgentState {
    val debugProviderError = kotlinx.coroutines.flow.MutableStateFlow("")
    val debugProviderMetrics = kotlinx.coroutines.flow.MutableStateFlow("{}")
    val debugSchemaFailure = kotlinx.coroutines.flow.MutableStateFlow("{}")
    val debugTaskEvidence = kotlinx.coroutines.flow.MutableStateFlow("{}")
    private var journal: com.universal.agent.storage.SecureSettings? = null
    fun clearLocalState() { journal=null;history.value=emptyList();lastCommand.value="";status.value="Hazır • Bir görev başlatın";api.value="Henüz test edilmedi";debugLedger.value="";debugPlan.value="";debugSchemaFailure.value="{}" }
    fun attach(context: android.content.Context) {
        if(journal!=null) return
        val storage=com.universal.agent.storage.SecureSettings(context.applicationContext)
        val saved=runCatching { org.json.JSONObject(storage.readTaskRecord()) }.getOrNull()
        if(history.value.isEmpty() && saved!=null) {
            val lines=saved.optJSONArray("history") ?: org.json.JSONArray()
            history.value=(0 until lines.length()).map { lines.getString(it) }
            status.value=saved.optString("status",status.value)
            lastCommand.value=saved.optString("goal")
            if(saved.optBoolean("running")) status.value="Önceki görev süreç kapanınca kesildi; otomatik eylem yapılmadı. Son durum: "+status.value
        }
        journal=storage
        persist()
    }
    fun persist() { runCatching { journal?.saveTaskRecord(org.json.JSONObject().put("goal",lastCommand.value.take(3000)).put("running",running.value).put("status",status.value.take(2000)).put("history",org.json.JSONArray(history.value.take(40).map { it.take(1000) })).toString()) } }
    val lastCommand=MutableStateFlow("")
    val connected = MutableStateFlow(false)
    val running = MutableStateFlow(false)
    val status = MutableStateFlow("Hazır • Bir görev başlatın")
    val api = MutableStateFlow("Henüz test edilmedi")
    val mcp = MutableStateFlow("Kapalı • Yalnızca yerel bağlantı")
    val history = MutableStateFlow<List<String>>(emptyList())
    val debugLedger = MutableStateFlow("")
    val debugPlan = MutableStateFlow("")
    fun log(text: String) {
        status.value = text
        val time = SimpleDateFormat("HH:mm:ss", Locale.ROOT).format(Date())
        history.update { (listOf("$time  $text") + it).take(100) }
        persist()
    }
}
