package com.universal.agent.storage

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class ChatMessage(
    val id: String,
    val role: String,
    val text: String,
    val status: String = "",
    val details: List<String> = emptyList(),
    val timestamp: Long = System.currentTimeMillis()
)

data class ChatThread(
    val id: String,
    val title: String,
    val updatedAt: Long,
    val messages: List<ChatMessage>
)

/** Persisted multi-thread chat history stored privately in SharedPreferences. */
class ChatHistoryStore(context: Context) {
    private val prefs = context.getSharedPreferences("zerage_chats_v1", Context.MODE_PRIVATE)

    fun load(): List<ChatThread> = decodeThreads(prefs.getString(KEY_THREADS, "").orEmpty())

    fun save(threads: List<ChatThread>) {
        prefs.edit().putString(KEY_THREADS, encodeThreads(threads)).apply()
    }

    companion object {
        private const val KEY_THREADS = "threads_json"
        private const val MAX_THREADS = 30
        private const val MAX_MESSAGES = 40

        fun encodeThreads(threads: List<ChatThread>): String {
            val arr = JSONArray()
            threads
                .sortedByDescending { it.updatedAt }
                .take(MAX_THREADS)
                .forEach { thread ->
                    val msgs = JSONArray()
                    thread.messages.takeLast(MAX_MESSAGES).forEach { msg ->
                        val detArr = JSONArray().apply { msg.details.take(30).forEach { put(it.take(500)) } }
                        msgs.put(
                            JSONObject()
                                .put("id", msg.id)
                                .put("role", msg.role)
                                .put("text", msg.text.take(3000))
                                .put("status", msg.status.take(60))
                                .put("details", detArr)
                                .put("timestamp", msg.timestamp)
                        )
                    }
                    arr.put(
                        JSONObject()
                            .put("id", thread.id)
                            .put("title", thread.title.take(60))
                            .put("updatedAt", thread.updatedAt)
                            .put("messages", msgs)
                    )
                }
            return arr.toString()
        }

        fun decodeThreads(raw: String): List<ChatThread> = runCatching {
            if (raw.isBlank()) return emptyList()
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val obj = arr.optJSONObject(i) ?: return@mapNotNull null
                val id = obj.optString("id").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val title = obj.optString("title").ifBlank { "Chat" }
                val updatedAt = obj.optLong("updatedAt", 0L)
                val msgArr = obj.optJSONArray("messages") ?: JSONArray()
                val messages = (0 until msgArr.length()).mapNotNull { j ->
                    val m = msgArr.optJSONObject(j) ?: return@mapNotNull null
                    val mid = m.optString("id").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                    val role = m.optString("role").takeIf { it in setOf("user", "assistant") } ?: return@mapNotNull null
                    val detArr = m.optJSONArray("details") ?: JSONArray()
                    val details = (0 until detArr.length()).mapNotNull { k ->
                        detArr.optString(k).takeIf { it.isNotBlank() }
                    }
                    ChatMessage(
                        id = mid,
                        role = role,
                        text = m.optString("text"),
                        status = m.optString("status"),
                        details = details,
                        timestamp = m.optLong("timestamp", 0L)
                    )
                }
                ChatThread(id = id, title = title, updatedAt = updatedAt, messages = messages)
            }.sortedByDescending { it.updatedAt }
        }.getOrDefault(emptyList())
    }
}
