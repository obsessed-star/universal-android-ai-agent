package com.universal.agent.core

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object AgentState {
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
    }
}
