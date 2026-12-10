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
import com.universal.agent.security.CloudPrivacy

@Composable
internal fun CloudTaskApproval(provider: String, dismiss: () -> Unit, submit: (String) -> Unit) {
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf<String?>(null) }
    val apps = remember(context) {
        val manager = context.packageManager
        manager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            .map { it.activityInfo.packageName to it.loadLabel(manager).toString() }
            .distinctBy { it.first }
            .filterNot { it.first == context.packageName || CloudPrivacy.blockedPackage(it.first) }
            .sortedBy { it.second.lowercase() }
    }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text("Görev için uygulama seç") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Orbit bu görevde yalnızca seçtiğin uygulamayı kullanır. Komut ve izin verilen ekran metni $provider servisine gönderilir.")
                OutlinedTextField(query, { query = it.take(60) }, label = { Text("Uygulama ara") }, singleLine = true)
                LazyColumn(Modifier.heightIn(max = 220.dp)) {
                    items(apps.filter { (pkg, label) -> pkg.contains(query, true) || label.contains(query, true) }, key = { it.first }) { (pkg, label) ->
                        TextButton(onClick = { selected = pkg }, modifier = Modifier.fillMaxWidth()) {
                            Text(if (selected == pkg) "✓ $label" else label)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(enabled = selected != null, onClick = { selected?.let(submit) }) { Text("Bu görevi onayla") } },
        dismissButton = { TextButton(onClick = dismiss) { Text("Vazgeç") } }
    )
}
