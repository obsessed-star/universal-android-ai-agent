package com.universal.agent.storage

import android.content.Context
import com.universal.agent.core.SettingsWorkflow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

/** App-private, schema-validated store. Persisted entries contain no active permissions. */
class WorkflowStore(context: Context) {
    private val prefs = context.getSharedPreferences("local_workflows_v1", Context.MODE_PRIVATE)

    fun list(): List<SettingsWorkflow> = prefs.all.values.mapNotNull { value ->
        (value as? String)?.let { runCatching { SettingsWorkflow.read(it.toByteArray(Charsets.UTF_8)) }.getOrNull() }
    }.sortedBy { it.name }

    fun save(workflow: SettingsWorkflow) {
        check(prefs.contains(workflow.id.toString()) || prefs.all.size < 30) { "You can save up to 30 workflows." }
        check(prefs.edit().putString(workflow.id.toString(), workflow.export()).commit()) { "Could not save the workflow." }
    }

    fun clear() { prefs.edit().clear().apply() }

    fun delete(id: UUID) {
        check(prefs.edit().remove(id.toString()).commit()) { "Could not delete the workflow." }
    }
}

internal object WorkflowRecording {
    private val state = MutableStateFlow<List<String>?>(null)
    val draft = state.asStateFlow()
    fun start() { state.value = emptyList() }
    fun clear() { state.value = null }
    fun verified(section: String) {
        val steps = state.value ?: return
        if (steps.size < SettingsWorkflow.MAX_STEPS) state.value = steps + section
    }
}
