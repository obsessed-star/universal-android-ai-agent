package com.universal.agent.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.universal.agent.core.AgentController
import com.universal.agent.core.AgentState
import com.universal.agent.core.LocalTaskPlanner
import com.universal.agent.core.SettingsWorkflow
import com.universal.agent.core.TaskResult
import com.universal.agent.storage.TaskRunStore
import com.universal.agent.storage.ReviewFeedbackStore
import com.universal.agent.storage.WorkflowRecording
import com.universal.agent.storage.WorkflowStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun WorkflowLibrary(dismiss: () -> Unit) {
    val context = LocalContext.current
    val feedbackStore = remember(context) { ReviewFeedbackStore(context.applicationContext) }
    var feedbackConsent by remember { mutableStateOf(feedbackStore.enabled) }
    var feedbackSize by remember { mutableIntStateOf(feedbackStore.size()) }
    var deleteFeedback by remember { mutableStateOf(false) }
    val store = remember(context) { WorkflowStore(context.applicationContext) }
    val scope = rememberCoroutineScope()
    val draft by WorkflowRecording.draft.collectAsState()
    val running by AgentState.running.collectAsState()
    var entries by remember { mutableStateOf(store.list()) }
    val learnedStore = remember(context) { com.universal.agent.storage.LearnedWorkflowStore(context.applicationContext) }
    var learnedEntries by remember { mutableStateOf(learnedStore.list()) }
    var name by remember { mutableStateOf("") }
    var feedback by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var exporting by remember { mutableStateOf<SettingsWorkflow?>(null) }
    var deleting by remember { mutableStateOf<SettingsWorkflow?>(null) }
    var incoming by remember { mutableStateOf<SettingsWorkflow?>(null) }

    fun work(success: String, finished: () -> Unit = {}, operation: suspend () -> Unit) {
        busy = true
        scope.launch {
            try {
                withContext(Dispatchers.IO) { operation() }
                entries = withContext(Dispatchers.IO) { store.list() }
                feedback = success
                finished()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                feedback = e.localizedMessage ?: "Could not complete the workflow operation."
            } finally {
                busy = false
            }
        }
    }

    val importFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                busy = true
                try {
                    incoming = withContext(Dispatchers.IO) {
                        checkNotNull(context.contentResolver.openInputStream(uri)).use { input ->
                            val buffer = ByteArray(SettingsWorkflow.MAX_BYTES + 1)
                            var count = 0
                            while (count < buffer.size) {
                                val size = input.read(buffer, count, buffer.size - count)
                                if (size <= 0) break
                                count += size
                            }
                            SettingsWorkflow.read(buffer.copyOf(count))
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    feedback = "Invalid or unsupported workflow file."
                } finally {
                    busy = false
                }
            }
        }
    }
    val exportFile = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri: Uri? ->
        val entry = exporting
        exporting = null
        if (uri != null && entry != null) work("Workflow exported") {
            checkNotNull(context.contentResolver.openOutputStream(uri, "wt")).use {
                it.write(entry.export().toByteArray(Charsets.UTF_8))
            }
        }
    }
    val exportFeedback = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) work("Feedback exported") {
            checkNotNull(context.contentResolver.openOutputStream(uri, "wt")).use {
                it.write(feedbackStore.export().toByteArray(Charsets.UTF_8))
            }
        }
    }
    AlertDialog(
        onDismissRequest = { if (!busy) dismiss() },
        title = { Text("Local workflows") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val options = remember { context.getSharedPreferences("orbit_execution", 0) }
                var aiOnly by remember { mutableStateOf(options.getBoolean("ai_only", false)) }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Switch(checked = aiOnly, enabled = !busy && !running, onCheckedChange = {
                        aiOnly = it
                        options.edit().putBoolean("ai_only", it).apply()
                    })
                    Text("AI only • Skip learned workflows and saved app observations")
                }
                Text("AI only also pauses automatic learning. Existing workflows are kept.")
                var allowed by remember { mutableStateOf(context.checkSelfPermission(android.Manifest.permission.READ_CALENDAR) == android.content.pm.PackageManager.PERMISSION_GRANTED) }
                val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed = it }
                Text("Optional calendar verification • Checks only the exact title and times of a Zerage draft. Android grants calendar read access. No calendar write permission.")
                OutlinedButton(enabled = !busy && !running, onClick = {
                    if (!allowed) permission.launch(android.Manifest.permission.READ_CALENDAR)
                    else context.startActivity(android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + context.packageName)))
                }) { Text(if (allowed) "Manage calendar access" else "Allow calendar verification") }
                val steps = draft
                if (steps == null) {
                    Button(enabled = !busy && !running, onClick = { WorkflowRecording.start(); dismiss() }) { Text("Start recording") }
                    Text("Zerage records verified steps in Android Settings. Return here to save and replay them.")
                } else {
                    Text("Recording • Steps: ${steps.size}/${SettingsWorkflow.MAX_STEPS}")
                    if (steps.isNotEmpty()) Text(steps.joinToString(" → ", transform = LocalTaskPlanner::label))
                    OutlinedTextField(name, { if (it.length <= 60) name = it }, label = { Text("Workflow name") }, singleLine = true)
                    Row {
                        TextButton(enabled = !busy && !running && steps.isNotEmpty() && name.isNotBlank(), onClick = {
                            val savedSteps = steps.toList()
                            val savedName = name
                            work("Workflow saved", WorkflowRecording::clear) { store.save(SettingsWorkflow.create(savedName, savedSteps)) }
                        }) { Text("Save") }
                        TextButton(enabled = !busy && !running, onClick = WorkflowRecording::clear) { Text("Discard draft") }
                    }
                }
                TextButton(enabled = !busy && !running, onClick = { importFile.launch(arrayOf("application/json")) }) { Text("Import") }
                entries.forEach { workflow ->
                    HorizontalDivider()
                    Text(workflow.name, style = MaterialTheme.typography.titleSmall)
                    Text(workflow.sections.joinToString(" → ", transform = LocalTaskPlanner::label))
                    Row {
                        TextButton(enabled = !busy && !running, onClick = {
                            dismiss()
                            AgentController.startWorkflow(context, workflow)
                        }) { Text("Run") }
                        TextButton(enabled = !busy, onClick = {
                            exporting = workflow
                            exportFile.launch("orbit-workflow.json")
                        }) { Text("Export") }
                        TextButton(enabled = !busy, onClick = { deleting = workflow }) { Text("Delete") }
                    }
                }
                if (learnedEntries.isNotEmpty()) {
                    HorizontalDivider()
                    Text("Learned AI workflows (${learnedEntries.size})", style = MaterialTheme.typography.titleSmall)
                    learnedEntries.forEach { wf ->
                        val appLabel = wf.appLabel.ifBlank { wf.appPackage.ifBlank { "Device" } }
                        val actionSummary = wf.actions.joinToString(" → ") { it.tool }
                        val statusLabel = if (wf.status == com.universal.agent.storage.LearnedWorkflow.STATUS_VERIFIED) "Verified" else "Candidate"
                        Text("${wf.name} • $appLabel • $statusLabel • used ${wf.useCount}x", style = MaterialTheme.typography.bodyMedium)
                        Text(actionSummary, style = MaterialTheme.typography.bodySmall)
                        TextButton(enabled = !busy, onClick = {
                            learnedStore.delete(wf.id)
                            learnedEntries = learnedStore.list()
                        }) { Text("Delete") }
                    }
                }
                val recent = remember(running) { TaskRunStore(context).recent().take(5) }
                if (recent.isNotEmpty()) {
                    HorizontalDivider()
                    Text("Recent runs", style = MaterialTheme.typography.titleSmall)
                    recent.forEach { run ->
                        val result = TaskResult.entries.firstOrNull { it.name == run.optString("result") }?.label.orEmpty()
                        val calls = run.optInt("providerCalls",run.optInt("apiRequests"))
                        Text("$result • " + run.optLong("durationMs") + " ms • Model calls $calls")
                        if (run.has("checks")) Text("Reviews " + run.optInt("checks") +
                            " • Appeals resolved " + run.optInt("resolvedAppeals") +
                            " • Replans " + run.optInt("replans"), style=MaterialTheme.typography.bodySmall)
                    }
                }
                HorizontalDivider()
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Switch(checked = feedbackConsent, onCheckedChange = {
                        feedbackStore.enabled = it
                        feedbackConsent = it
                    })
                    Text("Save approval feedback on this device")
                }
                Text("Zerage saves only the approval type and recognized Settings steps. Records: $feedbackSize.")
                if (feedbackSize > 0) Row {
                    TextButton(enabled = !busy, onClick = { exportFeedback.launch("orbit-review-feedback.json") }) { Text("Export feedback") }
                    TextButton(enabled = !busy, onClick = { deleteFeedback = true }) { Text("Delete feedback") }
                }
                if (feedback.isNotBlank()) Text(feedback)
            }
        },
        confirmButton = { TextButton(enabled = !busy, onClick = dismiss) { Text("Close") } }
    )
    if (deleteFeedback) AlertDialog(
        onDismissRequest = { deleteFeedback = false },
        title = { Text("Delete approval feedback?") },
        text = { Text("This will delete all local feedback records ($feedbackSize).") },
        confirmButton = { TextButton(onClick = {
            feedbackStore.delete()
            feedbackSize = 0
            deleteFeedback = false
        }) { Text("Delete") } },
        dismissButton = { TextButton(onClick = { deleteFeedback = false }) { Text("Cancel") } }
    )
    incoming?.let { entry ->
        AlertDialog(
            onDismissRequest = { incoming = null },
            title = { Text("Import workflow") },
            text = { Text(entry.name + "\n" + entry.sections.joinToString(" → ", transform = LocalTaskPlanner::label)) },
            confirmButton = { TextButton(onClick = {
                incoming = null
                work("Workflow imported") { store.save(SettingsWorkflow.create(entry.name, entry.sections)) }
            }) { Text("Save") } },
            dismissButton = { TextButton(onClick = { incoming = null }) { Text("Cancel") } }
        )
    }
    deleting?.let { entry ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Delete workflow?") },
            text = { Text(entry.name) },
            confirmButton = { TextButton(onClick = {
                deleting = null
                work("Workflow deleted") { store.delete(entry.id) }
            }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel") } }
        )
    }
}
