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
        title = { Text("Sunucu bağlantısı") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("İsteğe bağlı deneme bağlantısı. Tanınan komutlar telefonda kalır. Diğer komutlar için önce metni göndermeni, sonra önerilen adımları onaylamanı isteriz.")
                Text("Ekip sunucusu isteğe bağlıdır. Boş bırakırsan Orbit kayıtlı Groq anahtarını kullanabilir. Komut metni yalnızca onayınla gönderilir.")
                OutlinedTextField(site, { site = it.take(220) }, label={Text("HTTPS site adresi")},singleLine=true)
                OutlinedTextField(code, { code = it.trim().take(65) }, label={Text("Eşleştirme kodu")},
                    singleLine=true, visualTransformation=PasswordVisualTransformation())
                if (error) Text("Site adresini ve 64 haneli kodu kontrol et.", color=MaterialTheme.colorScheme.error)
                if (settings.plannerSite.isNotBlank()) TextButton(onClick={settings.clearPlanner();saved()}) {
                    Text("Bağlantıyı kaldır")
                }
            }
        },
        confirmButton = { TextButton(onClick = {
            if (runCatching { settings.savePlanner(site, code) }.isSuccess) saved() else error = true
        }) { Text("Kaydet") } },
        dismissButton = { TextButton(onClick=dismiss) { Text("Vazgeç") } }
    )
}
