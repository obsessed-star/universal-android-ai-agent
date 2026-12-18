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
internal fun CloudTaskApproval(provider: String, command: String, dismiss: () -> Unit, groqFallback: Boolean = false, appHint: com.universal.agent.core.GroqAppHint? = null, reviewedHandoff: Boolean = false, imageModel: String? = null, visionAvailable: Boolean = false, imageEnabled: Boolean = false, submit: (String,Boolean,Boolean,Boolean) -> Unit) {
    val context = LocalContext.current
    val apps = remember(context, command) {
        val manager = context.packageManager
        manager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            .map { AppScope.Target(it.activityInfo.packageName, it.loadLabel(manager).toString()) }
            .distinctBy(AppScope.Target::pkg)
            .filterNot { it.pkg == context.packageName }
            .sortedBy { it.label.lowercase() }
    }
    val resolution = remember(command, apps, groqFallback, appHint) {
        val explicitSettings = groqFallback && (
            com.universal.agent.core.ScopedSettingsSurface.fromCommand(command) != null ||
            Regex("(?i)^in settings,? under ").containsMatchIn(command.trim()) &&
            com.universal.agent.core.ScopedAppNavigation.requestedSettingsAnchor(command) != null)
        val scopedSearch = (com.universal.agent.core.ScopedSearchCommand.parse(command) ?:
            com.universal.agent.core.ScopedReversibleChange.parse(command)?.let { com.universal.agent.core.ScopedSearchCommand.Request(it.app,it.item) })
            .takeIf { groqFallback }
        val requestedChange = com.universal.agent.core.ScopedAppChange.parse(command).takeIf { groqFallback }
        if (requestedChange != null) {
            apps.singleOrNull { it.pkg == com.universal.agent.core.ScopedAppChange.MESSAGES }
                ?.let { AppScope.Resolution.Clear(it) } ?: AppScope.Resolution.Unavailable(listOf("Google Messages"))
        } else if (scopedSearch != null) {
            val targets = apps.filter { it.label.equals(scopedSearch.app, true) || it.pkg.equals(scopedSearch.app, true) }
                .filterNot { CloudPrivacy.blockedPackage(it.pkg) }
            when(targets.size) {
                0 -> AppScope.Resolution.Unavailable(listOf(scopedSearch.app))
                1 -> AppScope.Resolution.Clear(targets.single())
                else -> AppScope.Resolution.Choose(targets)
            }
        } else if (explicitSettings) apps.singleOrNull { it.pkg == "com.android.settings" }
            ?.let { AppScope.Resolution.Clear(it) } ?: AppScope.resolve(command, apps)
        else AppScope.resolve(command, apps, if (groqFallback) appHint else null)
    }
    val direct = (resolution as? AppScope.Resolution.Clear)?.target
    val choice = resolution as? AppScope.Resolution.Choose
    val candidates = choice?.candidates.orEmpty()
    val unavailable = (resolution as? AppScope.Resolution.Unavailable)?.labels.orEmpty() + choice?.unavailable.orEmpty()
    var query by remember(command) { mutableStateOf("") }
    var selected by remember(command, resolution) { mutableStateOf<AppScope.Target?>(null) }
    val target = direct ?: selected
    val general = reviewedHandoff && target?.pkg?.let { com.universal.agent.core.ReviewedAppControl.eligible(command,it) } == true
    var automatic by remember(command,target?.pkg,provider) { mutableStateOf(false) }
    var reuseImages by remember(command,target?.pkg,provider,imageModel) { mutableStateOf(false) }
    var liveLayout by remember(command,target?.pkg,provider,imageModel) { mutableStateOf(false) }
    val imageScope = target != null && imageModel != null &&
        (groqFallback || general) && com.universal.agent.core.ScopedAppChange.parse(command)==null &&
        com.universal.agent.core.ScopedReversibleChange.parse(command)==null
    val visible = if (candidates.isNotEmpty()) candidates else apps.filter {
        !CloudPrivacy.blockedPackage(it.pkg) && (it.pkg.contains(query, true) || it.label.contains(query, true))
    }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(direct?.let { "App: ${it.label}" } ?: if (candidates.isNotEmpty())
            "Which app did you mean?" else if (unavailable.isNotEmpty()) "App unavailable" else "Choose an app") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val appChange = com.universal.agent.core.ScopedAppChange.parse(command).takeIf { groqFallback }
                val reversible = com.universal.agent.core.ScopedReversibleChange.parse(command).takeIf { groqFallback }
                if (reversible != null)
                    Text("Change: ${reversible.effect.name.lowercase().replace('_',' ')} · ${reversible.item}. " +
                        "$provider receives the command and relevant control labels only, not screenshots or other item contents.")
                else if (appChange != null)
                    Text("Block ${appChange.target} in Google Messages. $provider receives the command and only relevant control labels, not message bodies or screenshots. No spam report.")
                else if (groqFallback && com.universal.agent.core.ScopedSearchCommand.parse(command) != null)
                    Text("Orbit will enter only the exact query you wrote in the approved app's search field. Your command and permitted screen text go to $provider. With a compatible model, Orbit can show one screenshot for you to review before sending it.")
                else if (general) {
                    Text("Orbit stays in this app. $provider receives your command and permitted screen text. Screenshots and consequential actions still need separate review.")
                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Checkbox(checked=automatic,onCheckedChange={automatic=it})
                        Text("Automatically run routine steps for this task")
                    }
                }
                else if (groqFallback) Text("No built-in task matched. $provider can work inside one app you approve. " +
                    "It can read and navigate. Your command and permitted screen text go to $provider. With a compatible model, Orbit can show one screenshot for you to review before sending it.")
                else Text("Orbit will work only in the app you approve. It will send your command and any permitted screen text to $provider.")
                if (imageScope && !visionAvailable)
                    Text("Image upload is unavailable with $provider ($imageModel). This task uses text.")
                else if (imageScope && !imageEnabled)
                    Text("Image analysis is off for $provider ($imageModel). This task uses text.")
                else if (imageScope) {
                    Row(verticalAlignment=androidx.compose.ui.Alignment.CenterVertically) {
                        Checkbox(checked=reuseImages,onCheckedChange={reuseImages=it;if(it)liveLayout=false})
                        Text("Reuse an approved, unchanged screenshot in this task")
                    }
                    Text("${target?.label} → $provider ($imageModel). New screenshot content requires a separate preview.")
                    if (general) Row(verticalAlignment=androidx.compose.ui.Alignment.CenterVertically) {
                        Checkbox(checked=liveLayout,onCheckedChange={liveLayout=it;if(it)reuseImages=false})
                        Text("Share changing masked layouts for this task (control outlines only; no screen pixels or text)")
                    }
                }
                if (unavailable.isNotEmpty()) Text("Unavailable for this task: ${unavailable.joinToString()}.")
                if (choice != null) {
                    if (candidates.isEmpty()) {
                        Text("Name the app in your command or select it here.")
                        if (apps.isNotEmpty()) OutlinedTextField(query, { query = it.take(60); selected = null },
                            label = { Text("Search apps") }, singleLine = true)
                        else Text("No apps are available for this task.")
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
            if (target != null) TextButton(onClick = { submit(target.pkg,general && automatic,imageScope && visionAvailable && imageEnabled && reuseImages,
                    general && imageScope && visionAvailable && imageEnabled && liveLayout) }) { Text(if (groqFallback) "Continue with $provider" else "Approve task") }
        },
        dismissButton = { TextButton(onClick = dismiss) { Text("Cancel") } }
    )
}
