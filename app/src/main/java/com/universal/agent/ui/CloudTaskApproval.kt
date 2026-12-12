package com.universal.agent.ui

import android.content.Intent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.universal.agent.core.ChromeTask
import com.universal.agent.security.CloudPrivacy

@Composable
internal fun CloudTaskApproval(provider: String, command: String, dismiss: () -> Unit, submit: (String) -> Unit) {
    val context = LocalContext.current
    var query by remember(command) { mutableStateOf("") }
    val eligible = remember(context) {
        val manager = context.packageManager
        manager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            .map { it.activityInfo.packageName to it.loadLabel(manager).toString() }
            .distinctBy { it.first }
            .filterNot { it.first == context.packageName || CloudPrivacy.blockedPackage(it.first) }
            .sortedBy { it.second.lowercase() }
    }
    val suggestChrome = remember(command) { BrowserSuggestion.matches(command) }
    val apps = remember(eligible, suggestChrome) {
        if (suggestChrome) eligible.sortedBy { it.first != ChromeTask.PACKAGE } else eligible
    }
    val initial = apps.firstOrNull()?.first?.takeIf { suggestChrome && it == ChromeTask.PACKAGE }
    var selected by remember(command, initial) { mutableStateOf(initial) }
    val visible = apps.filter { (pkg, label) -> pkg.contains(query, true) || label.contains(query, true) }
    val approvedTarget = selected?.takeIf { pkg -> visible.any { it.first == pkg } }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(if (approvedTarget == ChromeTask.PACKAGE) "Seçili tarayıcı • Chrome" else "Görev için uygulama seç") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Orbit bu görevde yalnızca seçtiğin uygulamayı kullanır. Komut ve izin verilen ekran metni $provider servisine gönderilir.")
                if (suggestChrome && initial == null) Text("Chrome kullanılamıyor. Başka bir uygulama seçebilir veya vazgeçebilirsin.")
                OutlinedTextField(query, { query = it.take(60) }, label = { Text("Uygulama ara") }, singleLine = true)
                LazyColumn(Modifier.heightIn(max = 220.dp)) {
                    items(visible, key = { it.first }) { (pkg, label) ->
                        TextButton(onClick = { selected = pkg }, modifier = Modifier.fillMaxWidth()) {
                            Text(if (selected == pkg) "✓ $label" else label)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(enabled = approvedTarget != null, onClick = { approvedTarget?.let(submit) }) { Text("Bu görevi onayla") } },
        dismissButton = { TextButton(onClick = dismiss) { Text("Vazgeç") } }
    )
}
