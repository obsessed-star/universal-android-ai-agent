package com.universal.agent.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.universal.agent.storage.SecureSettings

@Composable
internal fun PlannerPairingDialog(settings: SecureSettings, dismiss: () -> Unit, saved: () -> Unit) {
    var site by remember { mutableStateOf(settings.plannerSite) }
    var code by remember { mutableStateOf("") }
    var error by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text("Server connection") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Recognized commands stay on your device. For other eligible commands, Zerage asks before sending the text and again before running the suggested steps.")
                Text("The team server is optional. Leave these fields blank to let Zerage use your saved Groq key.")
                OutlinedTextField(site, { site = it.take(220) }, label={Text("HTTPS site address")},singleLine=true)
                OutlinedTextField(code, { code = it.trim().take(65) }, label={Text("Pairing code")},
                    singleLine=true, visualTransformation=PasswordVisualTransformation())
                if (error) Text("Check the site address and the 64-character code.", color=MaterialTheme.colorScheme.error)
                if (settings.plannerSite.isNotBlank()) TextButton(onClick={settings.clearPlanner();saved()}) {
                    Text("Disconnect")
                }
            }
        },
        confirmButton = { TextButton(onClick = {
            if (runCatching { settings.savePlanner(site, code) }.isSuccess) saved() else error = true
        }) { Text("Save") } },
        dismissButton = { TextButton(onClick=dismiss) { Text("Cancel") } }
    )
}
