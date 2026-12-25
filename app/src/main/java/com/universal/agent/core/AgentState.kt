package com.universal.agent.core

import com.universal.agent.storage.ChatHistoryStore
import com.universal.agent.storage.ChatMessage
import com.universal.agent.storage.ChatThread
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

object AgentState {
    val debugProviderError = MutableStateFlow("")
    val debugProviderMetrics = MutableStateFlow("{}")
    val debugSchemaFailure = MutableStateFlow("{}")
    val debugTaskEvidence = MutableStateFlow("{}")
    private var journal: com.universal.agent.storage.SecureSettings? = null
    private var chatStore: ChatHistoryStore? = null

    val threads = MutableStateFlow<List<ChatThread>>(emptyList())
    val activeThreadId = MutableStateFlow<String?>(null)
    val activeMessages = MutableStateFlow<List<ChatMessage>>(emptyList())

    fun clearLocalState() {
        journal = null
        chatStore = null
        completion.value = null
        history.value = emptyList()
        lastCommand.value = ""
        status.value = "Ready • Start a task"
        api.value = "Not tested yet"
        debugLedger.value = ""
        debugPlan.value = ""
        debugSchemaFailure.value = "{}"
        threads.value = emptyList()
        activeThreadId.value = null
        activeMessages.value = emptyList()
    }

    fun attach(context: android.content.Context) {
        if (journal != null) return
        val appContext = context.applicationContext
        val storage = com.universal.agent.storage.SecureSettings(appContext)
        val chats = ChatHistoryStore(appContext)
        val savedThreads = chats.load()
        threads.value = savedThreads
        val saved = runCatching { org.json.JSONObject(storage.readTaskRecord()) }.getOrNull()
        if (history.value.isEmpty() && saved != null) {
            val lines = saved.optJSONArray("history") ?: org.json.JSONArray()
            history.value = (0 until lines.length()).map { lines.getString(it) }
            status.value = saved.optString("status", status.value)
            lastCommand.value = saved.optString("goal")
            completion.value = if (lastCommand.value.isNotBlank()) TaskCompletion.recover(
                saved.optString("result"), status.value, saved.optBoolean("running")
            ) else null
            completion.value?.let { status.value = it.summary }
        }
        if (savedThreads.isNotEmpty() && activeThreadId.value == null && lastCommand.value.isNotBlank()) {
            val latest = savedThreads.first()
            activeThreadId.value = latest.id
            activeMessages.value = latest.messages
        }
        chatStore = chats
        journal = storage
        persist()
    }

    fun persist() {
        runCatching {
            journal?.saveTaskRecord(
                org.json.JSONObject()
                    .put("goal", lastCommand.value.take(3000))
                    .put("running", running.value)
                    .put("status", (completion.value?.summary ?: status.value).take(2000))
                    .put("result", completion.value?.result?.name)
                    .put("history", org.json.JSONArray(history.value.take(40).map { it.take(1000) }))
                    .toString()
            )
        }
    }

    private fun saveThreads(updated: List<ChatThread>) {
        val sorted = updated.sortedByDescending { it.updatedAt }.take(30)
        threads.value = sorted
        runCatching { chatStore?.save(sorted) }
    }

    fun recordUserMessage(text: String) {
        val cleaned = text.trim()
        if (cleaned.isBlank()) return
        val now = System.currentTimeMillis()
        val msg = ChatMessage(
            id = UUID.randomUUID().toString().take(8),
            role = "user",
            text = cleaned,
            timestamp = now
        )
        val existingId = activeThreadId.value
        val existingThread = existingId?.let { id -> threads.value.firstOrNull { it.id == id } }
        val updatedThread = if (existingThread != null) {
            existingThread.copy(updatedAt = now, messages = existingThread.messages + msg)
        } else {
            val title = cleaned.replace(Regex("\\s+"), " ").take(42)
            ChatThread(
                id = UUID.randomUUID().toString().take(8),
                title = title,
                updatedAt = now,
                messages = listOf(msg)
            )
        }
        activeThreadId.value = updatedThread.id
        activeMessages.value = updatedThread.messages
        val others = threads.value.filterNot { it.id == updatedThread.id }
        saveThreads(listOf(updatedThread) + others)
    }

    fun startNewChat() {
        activeThreadId.value = null
        activeMessages.value = emptyList()
        clearTaskView()
    }

    fun selectChat(threadId: String) {
        val thread = threads.value.firstOrNull { it.id == threadId } ?: return
        activeThreadId.value = thread.id
        activeMessages.value = thread.messages
        completion.value = null
        lastCommand.value = thread.messages.lastOrNull { it.role == "user" }?.text.orEmpty()
        history.value = thread.messages.lastOrNull { it.role == "assistant" }?.details.orEmpty()
        status.value = thread.messages.lastOrNull { it.role == "assistant" }?.text ?: "Ready • Start a task"
        persist()
    }

    fun deleteChat(threadId: String) {
        val remaining = threads.value.filterNot { it.id == threadId }
        saveThreads(remaining)
        if (activeThreadId.value == threadId) startNewChat()
    }

    fun recentChatContext(maxMessages: Int = 4): String =
        activeMessages.value.takeLast(maxMessages).joinToString("\n") { msg ->
            "${msg.role}: ${msg.text.replace(Regex("\\s+"), " ").take(240)}"
        }

    internal val completion = MutableStateFlow<TaskCompletion?>(null)
    internal fun complete(result: TaskResult, summary: String = status.value) {
        val done = TaskCompletion(result, summary)
        completion.value = done
        val threadId = activeThreadId.value ?: return
        val thread = threads.value.firstOrNull { it.id == threadId } ?: return
        val now = System.currentTimeMillis()
        val msg = ChatMessage(
            id = UUID.randomUUID().toString().take(8),
            role = "assistant",
            text = summary,
            status = done.title,
            details = history.value.take(25),
            timestamp = now
        )
        val updatedThread = thread.copy(updatedAt = now, messages = thread.messages + msg)
        activeMessages.value = updatedThread.messages
        val others = threads.value.filterNot { it.id == updatedThread.id }
        saveThreads(listOf(updatedThread) + others)
    }

    fun clearTaskView() {
        completion.value = null
        lastCommand.value = ""
        history.value = emptyList()
        status.value = "Ready • Start a task"
        persist()
    }

    val lastCommand = MutableStateFlow("")
    val connected = MutableStateFlow(false)
    val running = MutableStateFlow(false)
    val status = MutableStateFlow("Ready • Start a task")
    val api = MutableStateFlow("Not tested yet")
    val mcp = MutableStateFlow("Off • Local connections only")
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
