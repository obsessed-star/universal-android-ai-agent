package com.universal.agent.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.universal.agent.ui.QuickGroup.*

internal enum class QuickGroup(val title: String, val hint: String) {
    CHECK("Check my phone", "Results appear here."),
    ADJUST("Text, brightness and sound", "Zerage asks before changing a setting."),
    SETTINGS("Phone settings", "Zerage opens the page. You make any changes."),
    CONNECT("Internet and Bluetooth", "View connection settings without turning anything on or off."),
    PHONE("Home, alarms and calls", "You choose the contact and place the call."),
    MEDIA("Camera and photos", "Photos stay on your phone. Zerage does not share them."),
    WEB("Chrome", "Your current tab may be visible. Chrome sends searches to your search engine."),
    CARE("Health services", "Zerage opens Chrome. You sign in, book appointments and view results.")
}

/** Fixed commands use the same parser, approval and verification as a typed request. */
internal enum class QuickTask(
    val group: QuickGroup,
    val label: String,
    val command: String,
    val exposure: String? = null
) {
    WIFI(CHECK, "Is Wi-Fi on?", "Wi-Fi açık mı?"),
    SPACE(CHECK, "How much storage is free?", "Telefonumda ne kadar boş yer var?"),

    TEXT(ADJUST, "Make text larger", "Yazıları büyüt"),
    KEYBOARD(ADJUST, "Make keyboard letters larger", "Klavye harflerini büyüt"),
    BRIGHTNESS(ADJUST, "Increase screen brightness", "Ekran parlaklığını artır"),
    RING(ADJUST, "Turn up the ringtone", "Zil sesini yükselt"),

    GENERAL(SETTINGS, "Open settings", "Ayarları aç"),
    DISPLAY(SETTINGS, "Open display settings", "Ekran ayarlarını aç"),
    FONT(SETTINGS, "Open font size settings", "Yazı boyutu ayarlarını aç"),
    SOUND(SETTINGS, "Open sound settings", "Ses ayarlarını aç"),
    STORAGE(SETTINGS, "Open storage settings", "Depolama ayarlarını aç"),
    APPS(SETTINGS, "Open app settings", "Uygulama ayarlarını aç"),
    ACCESSIBILITY(SETTINGS, "Open accessibility settings", "Erişilebilirlik ayarlarını aç"),

    INTERNET(CONNECT, "Show internet settings", "İnternet ayarlarını göster"),
    WIFI_SETTINGS(CONNECT, "Open Wi-Fi settings", "Wi-Fi ayarlarını aç"),
    BLUETOOTH(CONNECT, "Open Bluetooth settings", "Bluetooth ayarlarını aç"),

    HOME(PHONE, "Go to the home screen", "Ana ekrana dön"),
    ALARMS(PHONE, "Show alarms", "Alarm listesini aç"),
    CONTACTS(PHONE, "Open contacts", "Kişilerimi aç",
        "Contact names and numbers may appear on screen."),
    VIDEO(PHONE, "Open WhatsApp calls", "WhatsApp'ta görüntülü arama ekranını aç",
        "Chats and call history may appear. Zerage will not place a call."),

    CAMERA(MEDIA, "Open the camera", "Kamerayı aç",
        "The camera preview will open. Zerage will not take a photo."),
    PHOTOS(MEDIA, "Open photos", "Fotoğraflarımı aç",
        "Your private photos may appear on screen."),
    RECENT(MEDIA, "Show my latest photo", "Son çektiğim fotoğrafı paylaşmadan göster"),
    SCREENSHOT(MEDIA, "Take a screenshot", "Ekran görüntüsü al"),

    BROWSER(WEB, "Open Chrome", "Chrome'u aç"),
    TAB(WEB, "Open a new tab in Chrome", "Chrome'da yeni sekme aç"),
    ZOOM(WEB, "Make text larger on this page", "Chrome'da bu sayfadaki yazıyı büyüt"),
    SCROLL(WEB, "Scroll down in Chrome", "Chrome'da sayfayı aşağı kaydır"),
    BACK(WEB, "Go back in Chrome", "Chrome'da önceki sayfaya dön"),
    FIND(WEB, "Find the Turkish word for “appointment” on this page", "Chrome'da sayfada randevu kelimesini bul"),
    SEARCH(WEB, "Search for Samsun Municipality opening hours", "Chrome'da Samsun belediyesi çalışma saatlerini ara"),

    PORTAL(CARE, "Open the MHRS home page", "Chrome'da MHRS ana sayfasını aç"),
    APPOINTMENT(CARE, "Open the MHRS appointments page", "MHRS'de randevu sayfasını aç"),
    HEALTH(CARE, "Open e-Nabız sign-in", "Tahlil sonuçlarımı aç");

    companion object {
        const val CONNECTION_AND_STORAGE = "Is Wi-Fi on? Then show free storage"
        private const val CONNECTION_AND_STORAGE_COMMAND = "Wi-Fi açık mı, sonra boş alanı göster"
        private const val SHIFT_EXAMPLE = "Log shift: 2026-12-15 18:00-02:00, 30 minute break"
        private const val SHIFT_COMMAND = "Vardiya kaydı: 2026-12-15 18:00-02:00, 30 dakika mola"

        fun canonical(input: String): String {
            val phrase = input.trim()
            return when {
                phrase.equals(CONNECTION_AND_STORAGE, ignoreCase = true) -> CONNECTION_AND_STORAGE_COMMAND
                phrase.equals(SHIFT_EXAMPLE, ignoreCase = true) -> SHIFT_COMMAND
                phrase.startsWith("Read aloud:", ignoreCase = true) -> "Sesli oku:" + input.substringAfter(':')
                else -> entries.firstOrNull { it.label.equals(phrase, ignoreCase = true) }?.command ?: input
            }
        }

        fun display(input: String): String = when {
            input == CONNECTION_AND_STORAGE_COMMAND -> CONNECTION_AND_STORAGE
            input == SHIFT_COMMAND -> SHIFT_EXAMPLE
            input.startsWith("Sesli oku:") -> "Read aloud:" + input.substringAfter(':')
            else -> entries.firstOrNull { it.command == input }?.label ?: input
        }
    }
}

@Composable
internal fun QuickTasks(onChoose: (String) -> Unit) {
    val focus = LocalFocusManager.current
    var visible by rememberSaveable { mutableStateOf(false) }
    var group by rememberSaveable { mutableStateOf(CHECK) }
    var pending by remember { mutableStateOf<QuickTask?>(null) }
    fun close() {
        visible = false
        pending = null
        group = CHECK
    }
    fun choose(task: QuickTask) {
        if (!visible || (task.exposure != null && pending != task)) return
        close()
        onChoose(task.command)
    }
    FilledTonalButton(
        onClick = { focus.clearFocus(); visible = true },
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)
    ) {
        Text("Choose a quick task", fontSize = 19.sp, lineHeight = 25.sp)
    }
    if (!visible) return
    val review = pending
    if (review != null) {
        AlertDialog(
            onDismissRequest = { pending = null },
            title = { Text(review.label) },
            text = { Text(requireNotNull(review.exposure)) },
            confirmButton = { TextButton(onClick = { choose(review) }) { Text("Open") } },
            dismissButton = { TextButton(onClick = { pending = null }) { Text("Cancel") } }
        )
        return
    }
    val index = group == CHECK
    fun back() { if (index) close() else group = CHECK }
    Dialog(onDismissRequest = { back() }) {
        Surface(
            modifier = Modifier.fillMaxWidth().semantics { paneTitle = group.title },
            shape = MaterialTheme.shapes.extraLarge
        ) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                key(group) {
                    Column(
                        Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            group.title, Modifier.padding(top = 12.dp).semantics { heading() },
                            fontSize = 21.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold
                        )
                        Text(group.hint, fontSize = 17.sp, lineHeight = 24.sp)
                        QuickTask.entries.filter { it.group == group }.forEach { task ->
                            Button(
                                onClick = {
                                    if (task.exposure == null) choose(task) else pending = task
                                },
                                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                                shape = MaterialTheme.shapes.medium,
                                contentPadding = PaddingValues(12.dp)
                            ) {
                                Text(task.label, fontSize = 19.sp, lineHeight = 25.sp)
                            }
                        }
                        if (index) {
                            Text(
                                "More tasks", Modifier.padding(top = 12.dp).semantics { heading() },
                                fontSize = 21.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold
                            )
                            QuickGroup.entries.filter { it != CHECK }.forEach { category ->
                                FilledTonalButton(
                                    onClick = { group = category },
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                                    shape = MaterialTheme.shapes.medium,
                                    contentPadding = PaddingValues(12.dp)
                                ) {
                                    Text(category.title, fontSize = 19.sp, lineHeight = 25.sp)
                                }
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                    }
                }
                HorizontalDivider()
                TextButton(onClick = { back() }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                    Text(if (index) "Cancel" else "Back to categories", fontSize = 18.sp, lineHeight = 24.sp)
                }
            }
        }
    }
}
