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
internal fun CloudTaskApproval(provider: String, command: String, dismiss: () -> Unit, submit: (String) -> Unit) {
    val context = LocalContext.current
    val apps = remember(context, command) {
        val manager = context.packageManager
        manager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            .map { AppScope.Target(it.activityInfo.packageName, it.loadLabel(manager).toString()) }
            .distinctBy(AppScope.Target::pkg)
            .filterNot { it.pkg == context.packageName }
            .sortedBy { it.label.lowercase() }
    }
    val resolution = remember(command, apps) { AppScope.resolve(command, apps) }
    val direct = (resolution as? AppScope.Resolution.Clear)?.target
    val choice = resolution as? AppScope.Resolution.Choose
    val candidates = choice?.candidates.orEmpty()
    val unavailable = (resolution as? AppScope.Resolution.Unavailable)?.labels.orEmpty() + choice?.unavailable.orEmpty()
    var query by remember(command) { mutableStateOf("") }
    var selected by remember(command, resolution) { mutableStateOf<AppScope.Target?>(null) }
    val target = direct ?: selected
    val visible = if (candidates.isNotEmpty()) candidates else apps.filter {
        !CloudPrivacy.blockedPackage(it.pkg) && (it.pkg.contains(query, true) || it.label.contains(query, true))
    }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(direct?.let { "Hedef: ${it.label}" } ?: if (candidates.isNotEmpty())
            "Hangi uygulamayı kastettin?" else if (unavailable.isNotEmpty()) "Hedef kullanılamıyor" else "Uygulama belli değil") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Orbit yalnızca onayladığın uygulamada çalışır. Komut ve izin verilen ekran metni $provider servisine gönderilir.")
                if (unavailable.isNotEmpty()) Text("Bu görevde kullanılamayan hedef: ${unavailable.joinToString()}.")
                if (choice != null) {
                    if (candidates.isEmpty()) {
                        Text("Uygulamayı komuta ekleyebilir veya buradan seçebilirsin.")
                        if (apps.isNotEmpty()) OutlinedTextField(query, { query = it.take(60); selected = null },
                            label = { Text("Uygulama ara") }, singleLine = true)
                        else Text("Bu görev için kullanılabilir uygulama bulunamadı.")
                    }
                    LazyColumn(Modifier.heightIn(max = 220.dp)) {
                        items(visible, key = { it.pkg }) { app ->
                            TextButton(onClick = { selected = app }, modifier = Modifier.fillMaxWidth()) {
                                Text(if (selected == app) "✓ ${app.label}" else app.label)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (target != null) TextButton(onClick = { submit(target.pkg) }) { Text("Bu görevi onayla") }
        },
        dismissButton = { TextButton(onClick = dismiss) { Text("Vazgeç") } }
    )
}
