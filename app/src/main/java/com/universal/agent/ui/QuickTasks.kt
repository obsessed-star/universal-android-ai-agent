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
    CHECK("Telefonu kontrol et", "Sonucu burada görebilirsin."),
    ADJUST("Yazı, ışık ve ses", "Orbit bir ayarı değiştirmeden önce sana sorar."),
    SETTINGS("Telefon ayarları", "Ayarın olduğu ekran açılır. Değişikliği sen yaparsın."),
    CONNECT("İnternet ve Bluetooth", "Bir bağlantıyı açıp kapatmadan ayarlarını gösterir."),
    PHONE("Ana ekran, alarm ve arama", "Kişi seçmek ve arama yapmak sana kalır."),
    MEDIA("Kamera ve fotoğraflar", "Fotoğraflar cihazında kalır. Orbit paylaşım yapmaz."),
    WEB("Chrome", "Açık sekmen görünebilir. Arama yaparsan sorgun Chrome’un arama motoruna gider."),
    CARE("Sağlık hizmetleri", "Sayfa Chrome’da açılır. Giriş, randevu ve sonuçları görüntüleme sana aittir.")
}

/** Fixed commands use the same parser, approval and verification as a typed request. */
internal enum class QuickTask(
    val group: QuickGroup,
    val label: String,
    val command: String = label,
    val exposure: String? = null
) {
    WIFI(CHECK, "Wi-Fi açık mı?"),
    SPACE(CHECK, "Ne kadar boş yer kaldı?", "Telefonumda ne kadar boş yer var?"),

    TEXT(ADJUST, "Yazıları büyüt"),
    KEYBOARD(ADJUST, "Klavye harflerini büyüt"),
    BRIGHTNESS(ADJUST, "Ekran parlaklığını artır"),
    RING(ADJUST, "Zil sesini yükselt", "Telefonun zil sesini nasıl yükseltirim?"),

    GENERAL(SETTINGS, "Ayarları aç"),
    DISPLAY(SETTINGS, "Ekran ayarlarını aç"),
    FONT(SETTINGS, "Yazı boyutu ayarlarını aç"),
    SOUND(SETTINGS, "Ses ayarlarını aç"),
    STORAGE(SETTINGS, "Depolama ayarlarını aç"),
    APPS(SETTINGS, "Uygulama ayarlarını aç"),
    ACCESSIBILITY(SETTINGS, "Erişilebilirlik ayarlarını aç"),

    INTERNET(CONNECT, "İnternet ayarlarını göster"),
    WIFI_SETTINGS(CONNECT, "Wi-Fi ayarlarını aç"),
    BLUETOOTH(CONNECT, "Bluetooth ayarlarını aç"),

    HOME(PHONE, "Ana ekrana dön"),
    ALARMS(PHONE, "Alarmları aç", "Alarm listesini aç"),
    CONTACTS(PHONE, "Kişilerimi aç", exposure = "Rehberindeki adlar ve telefon numaraları ekranda görünebilir."),
    VIDEO(PHONE, "WhatsApp aramalarını aç", "WhatsApp'ta görüntülü arama nasıl yapılır?",
        "Sohbetlerin ve arama geçmişin görünebilir. Orbit kimseyi aramaz."),

    CAMERA(MEDIA, "Kamerayı aç", exposure = "Kamera önizlemesi açılır. Orbit fotoğraf çekmez."),
    PHOTOS(MEDIA, "Fotoğraflarımı aç", exposure = "Özel fotoğrafların ekranda görünebilir."),
    RECENT(MEDIA, "Son çektiğim fotoğrafı göster", "Son çektiğim fotoğrafı paylaşmadan göster"),
    SCREENSHOT(MEDIA, "Ekran görüntüsü al"),

    BROWSER(WEB, "Chrome’u aç", "Chrome'u aç"),
    TAB(WEB, "Yeni sekme aç", "Chrome'da yeni sekme aç"),
    ZOOM(WEB, "Sayfadaki yazıyı büyüt", "Chrome'da bu sayfadaki yazıyı büyüt"),
    SCROLL(WEB, "Sayfayı aşağı kaydır", "Chrome'da sayfayı aşağı kaydır"),
    BACK(WEB, "Önceki sayfaya dön", "Chrome'da önceki sayfaya dön"),
    FIND(WEB, "Sayfada “randevu” kelimesini bul", "Chrome'da sayfada randevu kelimesini bul"),
    SEARCH(WEB, "Samsun Belediyesi çalışma saatlerini ara", "Chrome'da Samsun belediyesi çalışma saatlerini ara"),

    PORTAL(CARE, "MHRS ana sayfasını aç", "Chrome'da MHRS ana sayfasını aç"),
    APPOINTMENT(CARE, "MHRS randevu sayfasını aç", "MHRS'de randevu almayı adım adım anlat"),
    HEALTH(CARE, "e-Nabız girişini aç", "Tahlil sonuçlarıma nereden bakabilirim?")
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
        Text("Yazmadan görev seç", fontSize = 19.sp, lineHeight = 25.sp)
    }
    if (!visible) return
    val review = pending
    if (review != null) {
        AlertDialog(
            onDismissRequest = { pending = null },
            title = { Text(review.label) },
            text = { Text(requireNotNull(review.exposure)) },
            confirmButton = { TextButton(onClick = { choose(review) }) { Text("Aç") } },
            dismissButton = { TextButton(onClick = { pending = null }) { Text("Vazgeç") } }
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
                                "Diğer görevler", Modifier.padding(top = 12.dp).semantics { heading() },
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
                    Text(if (index) "Vazgeç" else "Konulara dön", fontSize = 18.sp, lineHeight = 24.sp)
                }
            }
        }
    }
}
