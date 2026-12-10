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
                feedback = e.localizedMessage ?: "Akış işlemi tamamlanamadı"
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
                    feedback = "Geçersiz veya desteklenmeyen akış dosyası"
                } finally {
                    busy = false
                }
            }
        }
    }
    val exportFile = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri: Uri? ->
        val entry = exporting
        exporting = null
        if (uri != null && entry != null) work("Akış dışa aktarıldı") {
            checkNotNull(context.contentResolver.openOutputStream(uri, "wt")).use {
                it.write(entry.export().toByteArray(Charsets.UTF_8))
            }
        }
    }
    val exportFeedback = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) work("Geri bildirim dışa aktarıldı") {
            checkNotNull(context.contentResolver.openOutputStream(uri, "wt")).use {
                it.write(feedbackStore.export().toByteArray(Charsets.UTF_8))
            }
        }
    }
    AlertDialog(
        onDismissRequest = { if (!busy) dismiss() },
        title = { Text("Yerel iş akışları") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val steps = draft
                if (steps == null) {
                    Button(enabled = !busy && !running, onClick = { WorkflowRecording.start(); dismiss() }) { Text("Kayda başla") }
                    Text("Kayıt, doğrulanan Android Ayarlar adımlarını saklar. Ardından buradan kaydedip tekrar çalıştırabilirsin.")
                } else {
                    Text("Kayıt • ${steps.size}/${SettingsWorkflow.MAX_STEPS} adım")
                    if (steps.isNotEmpty()) Text(steps.joinToString(" → ", transform = LocalTaskPlanner::label))
                    OutlinedTextField(name, { if (it.length <= 60) name = it }, label = { Text("Akış adı") }, singleLine = true)
                    Row {
                        TextButton(enabled = !busy && !running && steps.isNotEmpty() && name.isNotBlank(), onClick = {
                            val savedSteps = steps.toList()
                            val savedName = name
                            work("Akış kaydedildi", WorkflowRecording::clear) { store.save(SettingsWorkflow.create(savedName, savedSteps)) }
                        }) { Text("Kaydet") }
                        TextButton(enabled = !busy && !running, onClick = WorkflowRecording::clear) { Text("Taslağı bırak") }
                    }
                }
                TextButton(enabled = !busy && !running, onClick = { importFile.launch(arrayOf("application/json")) }) { Text("İçe aktar") }
                entries.forEach { workflow ->
                    HorizontalDivider()
                    Text(workflow.name, style = MaterialTheme.typography.titleSmall)
                    Text(workflow.sections.joinToString(" → ", transform = LocalTaskPlanner::label))
                    Row {
                        TextButton(enabled = !busy && !running, onClick = {
                            dismiss()
                            AgentController.startWorkflow(context, workflow)
                        }) { Text("Çalıştır") }
                        TextButton(enabled = !busy, onClick = {
                            exporting = workflow
                            exportFile.launch("orbit-workflow.json")
                        }) { Text("Dışa aktar") }
                        TextButton(enabled = !busy, onClick = { deleting = workflow }) { Text("Sil") }
                    }
                }
                val recent = remember(running) { TaskRunStore(context).recent().take(5) }
                if (recent.isNotEmpty()) {
                    HorizontalDivider()
                    Text("Son çalışma sonuçları", style = MaterialTheme.typography.titleSmall)
                    recent.forEach { run ->
                        val result = TaskResult.entries.firstOrNull { it.name == run.optString("result") }?.label.orEmpty()
                        Text("$result • ${run.optLong("durationMs")} ms • ${run.optInt("apiRequests")} API isteği")
                    }
                }
                HorizontalDivider()
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Switch(checked = feedbackConsent, onCheckedChange = {
                        feedbackStore.enabled = it
                        feedbackConsent = it
                    })
                    Text("Yerel onay verisi toplamaya izin ver")
                }
                Text("Yalnızca onay türü ve bilinen Ayarlar adımları saklanır. $feedbackSize kayıt.")
                if (feedbackSize > 0) Row {
                    TextButton(enabled = !busy, onClick = { exportFeedback.launch("orbit-review-feedback.json") }) { Text("Veriyi dışa aktar") }
                    TextButton(enabled = !busy, onClick = { deleteFeedback = true }) { Text("Veriyi sil") }
                }
                if (feedback.isNotBlank()) Text(feedback)
            }
        },
        confirmButton = { TextButton(enabled = !busy, onClick = dismiss) { Text("Kapat") } }
    )
    if (deleteFeedback) AlertDialog(
        onDismissRequest = { deleteFeedback = false },
        title = { Text("Onay verisini sil") },
        text = { Text("$feedbackSize yerel geri bildirim kaydı silinecek.") },
        confirmButton = { TextButton(onClick = {
            feedbackStore.delete()
            feedbackSize = 0
            deleteFeedback = false
        }) { Text("Sil") } },
        dismissButton = { TextButton(onClick = { deleteFeedback = false }) { Text("Vazgeç") } }
    )
    incoming?.let { entry ->
        AlertDialog(
            onDismissRequest = { incoming = null },
            title = { Text("Akışı içe aktar") },
            text = { Text(entry.name + "\n" + entry.sections.joinToString(" → ", transform = LocalTaskPlanner::label)) },
            confirmButton = { TextButton(onClick = {
                incoming = null
                work("Akış içe aktarıldı") { store.save(SettingsWorkflow.create(entry.name, entry.sections)) }
            }) { Text("Kaydet") } },
            dismissButton = { TextButton(onClick = { incoming = null }) { Text("Vazgeç") } }
        )
    }
    deleting?.let { entry ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Akışı sil") },
            text = { Text(entry.name) },
            confirmButton = { TextButton(onClick = {
                deleting = null
                work("Akış silindi") { store.delete(entry.id) }
            }) { Text("Sil") } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Vazgeç") } }
        )
    }
}
