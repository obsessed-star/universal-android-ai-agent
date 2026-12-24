package com.universal.agent.routine

import android.content.ActivityNotFoundException
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.universal.agent.core.AgentState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class Change(val question: String, val detail: String, val accept: String, val success: String) {
    IMPORT("Use this reward routine?",
        "If the JSON passes validation, it will replace your current routine. Use only trusted files. The task will not start automatically.",
        "Validate and load", "New reward routine saved."),
    RESET("Restore the default routine?",
        "Zerage will delete its imported copy and keep the original file unchanged.",
        "Restore default", "Default reward routine restored."),
    CLEAR("Delete replay recordings?",
        "This permanently deletes saved game screenshots, text and actions. Your recording preference stays the same.",
        "Delete recordings", "Replay recordings deleted.")
}

@Composable
internal fun RoutineControls() {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val running by AgentState.running.collectAsState()
    var recording by remember { mutableStateOf(RoutineFiles.recording(context)) }
    var imported by remember { mutableStateOf<Boolean?>(null) }
    var selected by remember { mutableStateOf<Uri?>(null) }
    var pending by remember { mutableStateOf<Change?>(null) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    val enabled = !running && !busy
    LaunchedEffect(context) {
        imported = withContext(Dispatchers.IO) { RoutineFiles.imported(context) }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            selected = uri
            pending = Change.IMPORT
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("MLBB reward routine", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
        Text(when (imported) {
            true -> "Using the imported JSON routine."
            false -> "Using the default Zerage routine."
            null -> "Checking routine…"
        })
        if (running) Text("Stop the task before changing the routine or recording settings.")
        OutlinedButton(enabled = enabled, onClick = {
            try {
                picker.launch(arrayOf("application/json", "text/plain", "application/octet-stream"))
            } catch (_: ActivityNotFoundException) {
                status = "Could not open the file picker."
            }
        }) { Text("Choose routine (JSON, up to 64 KiB)") }
        if (imported == true) {
            OutlinedButton(enabled = enabled, onClick = { pending = Change.RESET }) { Text("Restore default") }
        }
        Text("Replay recordings store game screenshots, recognized text and actions on this phone only. They may include player names.")
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(
                value = recording, role = Role.Switch, enabled = enabled,
                onValueChange = {
                    RoutineFiles.setRecording(context, it)
                    recording = it
                    status = if (it) "Zerage will record future reward tasks." else "Recording is off. Previous recordings are still available."
                }
            ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Record locally for replay tests", Modifier.weight(1f))
            Switch(checked = recording, onCheckedChange = null, enabled = enabled)
        }
        OutlinedButton(enabled = enabled, onClick = { pending = Change.CLEAR }) { Text("Delete replay recordings") }
        if (status.isNotBlank()) Text(status, Modifier.semantics { liveRegion = LiveRegionMode.Polite })
    }

    pending?.let { change ->
        fun dismiss() {
            pending = null
            selected = null
        }
        AlertDialog(
            onDismissRequest = { dismiss() },
            title = { Text(change.question) },
            text = { Text(change.detail) },
            dismissButton = { TextButton(onClick = { dismiss() }) { Text("Cancel") } },
            confirmButton = {
                TextButton(enabled = enabled, onClick = {
                    val uri = selected
                    dismiss()
                    busy = true
                    status = "Working…"
                    scope.launch {
                        try {
                            imported = withContext(Dispatchers.IO) {
                                check(!AgentState.running.value)
                                when (change) {
                                    Change.IMPORT -> {
                                        val raw = RoutineFiles.readDocument(context, checkNotNull(uri))
                                        check(!AgentState.running.value)
                                        RoutineFiles.importRaw(context, raw)
                                    }
                                    Change.RESET -> RoutineFiles.reset(context)
                                    Change.CLEAR -> RoutineFiles.clearRecordings(context)
                                }
                                RoutineFiles.imported(context)
                            }
                            status = change.success
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            status = if (change == Change.IMPORT)
                                "Could not load the routine. Check the file permissions, JSON format and size."
                            else "Could not complete the action. Try again."
                        } finally {
                            busy = false
                        }
                    }
                }) { Text(change.accept) }
            }
        )
    }
}
