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
    IMPORT("Yeni akış kullanılsın mı?",
        "Seçtiğin JSON doğrulanırsa mevcut akışın yerini alacak. Yalnızca güvendiğin dosyaları kullan. Görev kendiliğinden başlamaz.",
        "Doğrula ve yükle", "Yeni ödül akışı kaydedildi."),
    RESET("Standart akışa dönülsün mü?",
        "İçe aktarılan kopya silinecek. Seçtiğin asıl dosya değişmez.",
        "Standart akışa dön", "Standart ödül akışı geri yüklendi."),
    CLEAR("Tekrar kayıtları silinsin mi?",
        "Kaydedilmiş oyun ekranları, metinler ve adımlar kalıcı olarak silinecek. Kayıt tercihin değişmez.",
        "Kayıtları sil", "Tekrar kayıtları silindi.")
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
        Text("MLBB ödül akışı", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
        Text(when (imported) {
            true -> "İçe aktarılan JSON seçili."
            false -> "Orbit’in standart akışı seçili."
            null -> "Akış kontrol ediliyor."
        })
        if (running) Text("Akışı veya kayıt tercihini değiştirmek için önce görevi durdur.")
        OutlinedButton(enabled = enabled, onClick = {
            try {
                picker.launch(arrayOf("application/json", "text/plain", "application/octet-stream"))
            } catch (_: ActivityNotFoundException) {
                status = "Dosya seçici açılamadı."
            }
        }) { Text("Ödül akışı seç (JSON, en fazla 64 KiB)") }
        if (imported == true) {
            OutlinedButton(enabled = enabled, onClick = { pending = Change.RESET }) { Text("Standart akışa dön") }
        }
        Text("Tekrar testi, oyun ekran görüntülerini, okunan metinleri ve yapılan işlemleri yalnızca bu telefona kaydeder. Oyuncu adları da kayda girebilir.")
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(
                value = recording, role = Role.Switch, enabled = enabled,
                onValueChange = {
                    RoutineFiles.setRecording(context, it)
                    recording = it
                    status = if (it) "Sonraki ödül görevleri kaydedilecek." else "Kayıt kapatıldı. Eski kayıtlar duruyor."
                }
            ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Tekrar testi için yerel kayıt", Modifier.weight(1f))
            Switch(checked = recording, onCheckedChange = null, enabled = enabled)
        }
        OutlinedButton(enabled = enabled, onClick = { pending = Change.CLEAR }) { Text("Tekrar kayıtlarını sil") }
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
            dismissButton = { TextButton(onClick = { dismiss() }) { Text("Vazgeç") } },
            confirmButton = {
                TextButton(enabled = enabled, onClick = {
                    val uri = selected
                    dismiss()
                    busy = true
                    status = "İşlem sürüyor."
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
                                "Akış yüklenemedi. Dosya iznini, JSON biçimini ve boyutunu kontrol et."
                            else "İşlem tamamlanamadı. Tekrar dene."
                        } finally {
                            busy = false
                        }
                    }
                }) { Text(change.accept) }
            }
        )
    }
}
