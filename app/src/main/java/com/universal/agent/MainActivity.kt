package com.universal.agent

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.sp
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.universal.agent.control.AgentAccessibilityService
import com.universal.agent.core.AgentController
import com.universal.agent.core.AgentState
import com.universal.agent.grok.ProviderFactory
import com.universal.agent.mcp.LocalMcpServer
import com.universal.agent.routine.RoutineControls
import com.universal.agent.routine.RoutineFiles
import com.universal.agent.ui.TaskRouting
import com.universal.agent.storage.SecureSettings
import com.universal.agent.tools.ToolCatalog
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

class MainActivity : ComponentActivity() {
    private val speechPlayer by lazy { com.universal.agent.core.LocalSpeechPlayer(applicationContext) }
    private var speechText by mutableStateOf<String?>(null)
    private var speechResult by mutableStateOf(false)
    private var speechNoteTitle by mutableStateOf<String?>(null)
    private var speechState by mutableStateOf<com.universal.agent.core.LocalSpeechPlayer.State?>(null)
    private fun closeSpeech() {
        speechPlayer.stop()
        speechText=null
        speechResult=false
        speechNoteTitle=null
        speechState=null
    }
    override fun onStop(){
        closeSpeech()
        super.onStop()
    }
    override fun onDestroy() {
        if (isFinishing) AgentController.endAccessSession()
        super.onDestroy()
    }

    private lateinit var settings: SecureSettings
    private val folderPicker = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        uri?.let {
            try {
                contentResolver.takePersistableUriPermission(it, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                settings.treeUri = it.toString(); AgentState.log("Dosya klasörü erişimi kaydedildi")
            } catch (_: Exception) { AgentState.log("Klasör izni kaydedilemedi") }
        }
    }
    private val notifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Prevent this app's credential/approval UI appearing in screenshots or recent-app previews.
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        settings = SecureSettings(this)
        AgentState.attach(this)
        setContent { AgentApp() }
    }
    override fun onResume() {
        super.onResume()
        AgentState.connected.value = AgentAccessibilityService.instance != null
    }
    @Composable private fun AgentApp() {
        val colors = darkColorScheme(primary = Color(0xFFE5E5E5), onPrimary = Color(0xFF181818), background = Color(0xFF1B1B1B), surface = Color(0xFF242424), secondary = Color(0xFFAAAAAA))
        MaterialTheme(colorScheme = colors) {
            var setup by remember { mutableStateOf(!settings.setupDone) }
            Surface(Modifier.fillMaxSize()) {
                if (setup) Setup { settings.setupDone = true; setup = false }
                else Home { setup = true }
            }
        }
    }
    @Composable private fun Setup(done: () -> Unit) {
        var step by remember { mutableIntStateOf(0) }
        SideEffect { if(step==3) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE) else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
        val titles = listOf("Telefonunla yeni bir çalışma şekli", "Kontrol sende", "Android kontrolünü etkinleştir", "Yapay zekâ bağlantısını kur", "İlk görevin hazır")
        Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            Text("UNIVERSAL  /  AGENT", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
            Text("Orbit", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
            Text("Yapay zekâ ile telefonunu kontrol et.", color = MaterialTheme.colorScheme.secondary)
            LinearProgressIndicator(progress = { (step+1)/5f }, modifier = Modifier.fillMaxWidth())
            Text("${step+1} / 5  •  ${titles[step]}", style = MaterialTheme.typography.titleLarge)
            when(step) {
                0 -> Text("Android 11 ve üzeri. Telefona model kurmadan ayarları, uygulamaları ve Chrome’u açabilirsin. En fazla üç işi “sonra” ile bağla.")
                1 -> Text("Görev yalnızca sen başlatınca çalışır. Erişilebilirlik servisi ekran öğelerini okur ve telefonu kontrol eder. Yapay zekâ görevlerinde ekran metni seçtiğin sağlayıcıya (Groq veya xAI) gider. Oyun menüleri gerektiğinde cihazda OCR ile okunur; görüntü dosyası bu okuma için gönderilmez. Buluta görüntü aktarımı isteğe bağlıdır. Her görüntüde onay verebilir veya ayarlardan başlattığın görev boyunca görüntü kullanımına izin verebilirsin. Ana ekrandaki erişim modu, dokunma ve kaydırma gibi eylemlerin onay gereksinimini belirler. Bilinen Ayarlar arama alanları dışında metin yazma, dosya değişikliği ayrıca onaylanır. Her zaman durdurabilirsin.")
                2 -> {
                    Text("Android ayarlarında Orbit servisini kendin etkinleştir. Dışarıdan yüklenen uygulamalarda Android 'kısıtlanmış ayarlar' uyarısı gösterebilir; yalnızca uygulamaya güveniyorsan sistemin sunduğu izin akışını kullan.")
                    Button(onClick = { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }) { Text("Erişilebilirlik ayarlarını aç") }
                    Button(onClick = { if(Build.VERSION.SDK_INT >= 33) notifications.launch(Manifest.permission.POST_NOTIFICATIONS) }) { Text("Durdurma bildirimi izni") }
                    val connected by AgentState.connected.collectAsState()
                    Text(if(connected) "● Servis bağlı" else "○ Servis henüz bağlı değil")
                }
                3 -> ApiSettings()
                4 -> Text("“Telefonun ayarlarını aç” komutuyla başlayabilirsin. Orbit bu işi internetsiz yapar. Yapay zekâ gereken görevler için ayarlarda Groq anahtarını kaydedebilirsin.")
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if(step > 0) OutlinedButton(onClick = { step-- }) { Text("Geri") }
                Button(onClick = { if(step < 4) step++ else done() }) { Text(if(step == 4) "Kullanmaya başla" else "Devam") }
            }
        }
    }
    @Composable private fun Home(reopenSetup: () -> Unit) {
        var page by androidx.compose.runtime.saveable.rememberSaveable { mutableIntStateOf(0) }
        if(page!=0) {
            LegacyHome(reopenSetup,page) {page=0}
            return
        }
        SideEffect {window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)}
        var pendingScope by remember { mutableStateOf<String?>(null) }
        var needsConnection by remember { mutableStateOf(false) }
        var rejectedList by remember { mutableStateOf(false) }
        var textOutput by remember { mutableStateOf<String?>(null) }
        var showTextHelp by remember { mutableStateOf(false) }
        var fontHelp by remember { mutableStateOf(false) }
        var privateStop by remember { mutableStateOf(false) }
        var localHelp by remember { mutableStateOf<String?>(null) }
        var speechHelp by remember { mutableStateOf(false) }
        var resultHelp by remember { mutableStateOf(false) }
        speechText?.let { text ->
            val state=speechState
            AlertDialog(onDismissRequest={closeSpeech()},title={Text("Sesli okuma")},
                text={
                    Column {
                        speechNoteTitle?.let { Text(it) }
                        if(speechResult) Text(text)
                        Text(state?.label ?: if(speechNoteTitle!=null) "Bu not ancak Sesli oku’ya basarsan okunur. Çevrendekiler duyabilir."
                            else if(speechResult) "İstersen bu sonucu sesli okutabilirsin. Çevrendekiler duyabilir."
                            else "Yalnızca iki noktadan sonra yazdığın metin okunur. Çevrendekiler duyabilir. Orbit metni Groq’a göndermez.")
                    }
                },
                confirmButton={
                    if(state==null)TextButton(onClick={speechPlayer.speak(text){speechState=it}}){Text("Sesli oku")}
                    else TextButton(onClick={closeSpeech()}){
                        Text(if(state==com.universal.agent.core.LocalSpeechPlayer.State.PLAYING ||
                            state==com.universal.agent.core.LocalSpeechPlayer.State.LOADING) "Durdur" else "Kapat")
                    }
                },
                dismissButton={if(state==null)TextButton(onClick={closeSpeech()}){Text("Vazgeç")}}
            )
        }
        if(speechHelp)AlertDialog(onDismissRequest={speechHelp=false},title={Text("Okunacak metin eksik")},
            text={Text("Örnek: Sesli oku: Bugün hava güzel.")},
            confirmButton={TextButton(onClick={speechHelp=false}){Text("Komutu düzenle")}})
        if(resultHelp)AlertDialog(onDismissRequest={resultHelp=false},title={Text("Sesli okunacak sonuç hesaplanamadı")},
            text={Text("Bir ölçü dönüşümü, tarih veya alışveriş hesabı yaz. Örnek: Sonucu sesli oku: 2,5 litre kaç mililitre?")},
            confirmButton={TextButton(onClick={resultHelp=false}){Text("Komutu düzenle")}})
        var exportDraft by remember { mutableStateOf<com.universal.agent.core.TextFileExport.Draft?>(null) }
        var pendingExport by remember { mutableStateOf<com.universal.agent.core.TextFileExport.Draft?>(null) }
        var exportWriting by remember { mutableStateOf(false) }
        var exportHelp by remember { mutableStateOf(false) }
        var exportMessage by remember { mutableStateOf<String?>(null) }
        val exportScope=rememberCoroutineScope()
        val documentCreator=androidx.activity.compose.rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")){uri->
            val draft=pendingExport
            pendingExport=null
            if(uri==null)exportMessage="Kayıt iptal edildi."
            else if(draft==null || uri.scheme!="content" || uri.authority.isNullOrEmpty())
                exportMessage="Taslak veya izin doğrulanamadı. Metin yazılmadı; seçilen yerde boş bir dosya kalmış olabilir."
            else {
                exportWriting=true
                exportScope.launch {
                    val ok=withContext(Dispatchers.IO){
                        com.universal.agent.core.TextFileExport.write(draft){contentResolver.openOutputStream(uri,"w")}
                    }
                    exportMessage=if(ok)"Metin dosyası seçtiğin konuma kaydedildi."
                        else "Metin kaydedilemedi. Seçtiğin yerde boş veya eksik bir dosya kalmış olabilir."
                    exportWriting=false
                }
            }
        }
        exportDraft?.let { draft ->
            AlertDialog(onDismissRequest={exportDraft=null},title={Text("Metni dosya olarak kaydet")},
                text={Column(Modifier.heightIn(max=320.dp).verticalScroll(rememberScrollState())){
                    Text(draft.fileName)
                    Text(draft.text)
                    Text("Cihazda tutmak için yerel bir klasör seç. Bulut konumu seçersen dosya o hizmete kaydedilir.")
                }},
                confirmButton={TextButton(enabled=!exportWriting && pendingExport==null,onClick={
                    pendingExport=draft
                    exportDraft=null
                    try{documentCreator.launch(draft.fileName)}
                    catch(_:android.content.ActivityNotFoundException){
                        pendingExport=null
                        exportMessage="Android dosya konumu seçicisi bulunamadı."
                    }catch(_:SecurityException){
                        pendingExport=null
                        exportMessage="Dosya konumu seçicisi açılamadı."
                    }
                }){Text("Konum seç")}},
                dismissButton={TextButton(onClick={exportDraft=null}){Text("Vazgeç")}})
        }
        exportMessage?.let{message->
            AlertDialog(onDismissRequest={exportMessage=null},title={Text("Metin dosyası")},
                text={Text(message)},confirmButton={TextButton(onClick={exportMessage=null}){Text("Tamam")}})
        }
        if(exportHelp)AlertDialog(onDismissRequest={exportHelp=false},title={Text("Dosya adını ve metni yaz")},
            text={Text("Örnek: Metni dosyaya kaydet: alışveriş.txt | Süt ve ekmek. Bir dosya adı ve en fazla 4.000 karakter yaz.")},
            confirmButton={TextButton(onClick={exportHelp=false}){Text("Komutu düzenle")}})
        var drawText by remember { mutableStateOf<String?>(null) }
        var drawHelp by remember { mutableStateOf(false) }
        drawText?.let { result ->
            AlertDialog(onDismissRequest={drawText=null},title={Text("Rastgele seçim sonucu")},
                text={androidx.compose.foundation.text.selection.SelectionContainer{
                    Text(result,Modifier.heightIn(max=340.dp).verticalScroll(rememberScrollState()))
                }},
                confirmButton={TextButton(onClick={drawText=null}){Text("Kapat")}})
        }
        if(drawHelp)AlertDialog(onDismissRequest={drawHelp=false}, title={Text("Seçim komutunu kontrol et")},
            text={Text("Örnek: Kura çek: Ece, Deniz, Can. Takımlara ayır: 2 | Ece, Deniz, Can, Ada. Rastgele sayı seç: 1 ile 10. Aynı isim varsa ayırt edici bir ek yaz.")},
            confirmButton={TextButton(onClick={drawHelp=false}){Text("Komutu düzenle")}})
        var maskedText by remember { mutableStateOf<com.universal.agent.core.TextRedaction.Result?>(null) }
        var maskHelp by remember { mutableStateOf(false) }
        maskedText?.let { result ->
            AlertDialog(onDismissRequest={maskedText=null}, title={Text("Metin maskeleme")},
                text={Column(Modifier.heightIn(max=340.dp).verticalScroll(rememberScrollState())) {
                    Text("Maskelenen: "+result.phones+" telefon, "+result.emails+" e-posta, "+result.ibans+" Türk IBAN’ı")
                    Text("Yalnızca tanınan biçimler gizlendi. Paylaşmadan önce kalan metni kontrol et.")
                    androidx.compose.foundation.text.selection.SelectionContainer{
                        Text(result.text,Modifier.padding(top=12.dp))
                    }
                }},
                confirmButton={TextButton(onClick={maskedText=null}){Text("Kapat")}})
        }
        if(maskHelp)AlertDialog(onDismissRequest={maskHelp=false},
            title={Text("Maskelenecek metni yaz")},
            text={Text("Örnek: Kişisel bilgileri maskele: E-posta ornek@example.com. Metin paylaşılmaz.")},
            confirmButton={TextButton(onClick={maskHelp=false}){Text("Komutu düzenle")}})
        var smsDraft by remember { mutableStateOf<com.universal.agent.core.SmsDraftCommand.Draft?>(null) }
        var smsDraftHelp by remember { mutableStateOf(false) }
        var smsDraftUnavailable by remember { mutableStateOf(false) }
        smsDraft?.let { draft ->
            AlertDialog(onDismissRequest={smsDraft=null},title={Text("SMS taslağı")},
                text={Column(Modifier.heightIn(max=290.dp).verticalScroll(rememberScrollState())) {
                    Text("Alıcı: "+draft.recipient)
                    Text(draft.body)
                    Text("Yalnızca varsayılan Mesajlar uygulamasında taslak açılır. Gönder düğmesine sen basarsın.")
                }},
                confirmButton={TextButton(onClick={
                    smsDraftUnavailable=!com.universal.agent.core.SmsDraftLauncher.open(this@MainActivity,draft)
                    smsDraft=null
                }){Text("Mesajlar’da aç")}},
                dismissButton={TextButton(onClick={smsDraft=null}){Text("Vazgeç")}})
        }
        if(smsDraftUnavailable)AlertDialog(onDismissRequest={smsDraftUnavailable=false},
            title={Text("SMS taslağı açılamadı")},
            text={Text("Varsayılan SMS uygulamasında taslak ekranı bulunamadı. Orbit hiçbir mesaj göndermedi.")},
            confirmButton={TextButton(onClick={smsDraftUnavailable=false}){Text("Tamam")}})
        if(smsDraftHelp)AlertDialog(onDismissRequest={smsDraftHelp=false},
            title={Text("SMS taslağını tamamla")},
            text={Text("SMS taslağı: numara | mesaj. Bir tam telefon numarası ve en fazla 480 karakter yaz.")},
            confirmButton={TextButton(onClick={smsDraftHelp=false}){Text("Komutu düzenle")}})
        var calendarDraft by remember { mutableStateOf<com.universal.agent.core.CalendarDraftCommand.Draft?>(null) }
        var calendarDraftHelp by remember { mutableStateOf(false) }
        var calendarDraftUnavailable by remember { mutableStateOf(false) }
        calendarDraft?.let { draft ->
            AlertDialog(onDismissRequest={calendarDraft=null},title={Text("Takvim taslağı")},
                text={Column {
                    Text(draft.title)
                    Text(draft.preview())
                    Text("Başlık ve saatler Takvim uygulamasına aktarılır. Takvim’de Kaydet’e basmadan etkinlik oluşturulmaz.")
                }},
                confirmButton={TextButton(onClick={
                    calendarDraftUnavailable=!com.universal.agent.core.CalendarDraftLauncher.launch(this@MainActivity,draft)
                    calendarDraft=null
                }){Text("Takvim’de aç")}},
                dismissButton={TextButton(onClick={calendarDraft=null}){Text("Vazgeç")}})
        }
        if(calendarDraftUnavailable)AlertDialog(onDismissRequest={calendarDraftUnavailable=false},
            title={Text("Takvim taslağı açılamadı")},
            text={Text("Uyumlu bir sistem takvim ekranı bulunamadı. Orbit hiçbir etkinlik kaydetmedi.")},
            confirmButton={TextButton(onClick={calendarDraftUnavailable=false}){Text("Tamam")}})
        if(calendarDraftHelp)AlertDialog(onDismissRequest={calendarDraftHelp=false},title={Text("Tarih veya saat doğrulanamadı")},
            text={Text("Örnek: Takvim taslağı: yarın 14:30 45 dakika | Proje görüşmesi. Süre yazılmazsa 30 dakika. Yaz saati geçişindeki belirsiz saatler kabul edilmez.")},
            confirmButton={TextButton(onClick={calendarDraftHelp=false}){Text("Komutu düzenle")}})
        var catalogQuery by remember { mutableStateOf<String?>(null) }
        catalogQuery?.let{com.universal.agent.ui.CommandCatalogDialog(com.universal.agent.core.CommandCatalog.find(it)){catalogQuery=null}}
        var largePrint by remember { mutableStateOf<String?>(null) }
        var orbitNoteCommand by remember { mutableStateOf<com.universal.agent.core.NoteCommand?>(null) }
        val orbitNotes=remember { com.universal.agent.storage.OrbitNotesStore(java.io.File(noBackupFilesDir,"orbit-notes-v1.json")) }
        orbitNoteCommand?.let{ request ->
            com.universal.agent.ui.OrbitNotesDialog(request,orbitNotes,
                onPresent={ note,mode ->
                    orbitNoteCommand=null
                    closeSpeech()
                    if(mode==com.universal.agent.core.NoteCommand.Presentation.SPEECH){
                        speechNoteTitle=note.title
                        speechText=note.body
                    }else largePrint=note.title+"\n\n"+note.body
                },
                onClose={orbitNoteCommand=null})
        }






        var rotationPrompt by remember { mutableStateOf<com.universal.agent.core.PhotoRotation.Request?>(null) }
        var rotationRead by remember { mutableStateOf<com.universal.agent.core.PhotoRotation.Turn?>(null) }
        var rotationReady by remember { mutableStateOf<Pair<android.net.Uri,com.universal.agent.core.PhotoRotation.Copy>?>(null) }
        var rotationSaving by remember { mutableStateOf<Pair<android.net.Uri,com.universal.agent.core.PhotoRotation.Copy>?>(null) }
        var rotationNote by remember { mutableStateOf<String?>(null) }
        var rotationBusy by remember { mutableStateOf(false) }
        val rotationScope=rememberCoroutineScope()
        val rotationSave=androidx.activity.compose.rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/jpeg")){dest->
            val copy=rotationSaving
            rotationSaving=null
            if(dest==null)rotationNote="Kopya kaydı iptal edildi."
            else if(copy==null)rotationNote="Kopya hazır değil; bir şey yazılmadı."
            else{
                rotationBusy=true
                rotationScope.launch{
                    val ok=withContext(Dispatchers.IO){com.universal.agent.core.PhotoCopy.writeBytes(contentResolver,copy.first,dest,copy.second.jpeg)}
                    rotationBusy=false
                    rotationNote=if(ok)"Çevrilmiş kopya kaydedildi." else "Kopya yazılamadı. Seçilen yerde boş veya eksik dosya kalmış olabilir."
                }
            }
        }
        val rotationOpen=androidx.activity.compose.rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->
            val turn=rotationRead
            rotationRead=null
            if(uri==null || turn==null)rotationNote="Fotoğraf seçimi iptal edildi."
            else{
                rotationBusy=true
                rotationScope.launch{
                    val copy=withContext(Dispatchers.IO){com.universal.agent.core.PhotoRotation.create(contentResolver,uri,turn)}
                    rotationBusy=false
                    if(copy!=null)rotationReady=uri to copy
                    else rotationNote="JPEG açılamadı. En fazla 12 MB ve 16 megapiksel boyutunda bir JPEG seç."
                }
            }
        }
        rotationPrompt?.let{request->
            AlertDialog(onDismissRequest={rotationPrompt=null},title={Text("Fotoğrafı çevir")},
                text={Column{
                    if(request.turn==null){
                        Text("Fotoğraf hangi yöne dönsün?")
                        com.universal.agent.core.PhotoRotation.Turn.entries.forEach{turn->
                            TextButton(onClick={rotationPrompt=com.universal.agent.core.PhotoRotation.Request(turn)}){Text(turn.label)}
                        }
                    }else Text("${request.turn.label}. Bir JPEG seç. Orijinal değişmez; ayrı bir kopya hazırlanır.")
                }},
                confirmButton={if(request.turn!=null)TextButton(onClick={
                    rotationPrompt=null
                    rotationRead=request.turn
                    if(runCatching {rotationOpen.launch(arrayOf("image/jpeg"))}.isFailure){
                        rotationRead=null;rotationNote="Android fotoğraf seçicisi açılamadı."
                    }
                }){Text("JPEG seç")}},
                dismissButton={TextButton(onClick={rotationPrompt=null}){Text("Vazgeç")}})
        }
        rotationReady?.let{pending->
            AlertDialog(onDismissRequest={rotationReady=null},title={Text("Çevrilmiş kopya hazır")},
                text={Column{
                    Text("Piksel ölçüsü: ${pending.second.width} × ${pending.second.height}")
                    androidx.compose.foundation.Image(pending.second.preview.asImageBitmap(),
                        contentDescription="Çevrilmiş fotoğraf önizlemesi",modifier=Modifier.fillMaxWidth().heightIn(max=190.dp))
                    Text("Ayrı JPEG kopyasına konum gibi orijinal fotoğraf bilgileri aktarılmaz.")
                }},
                confirmButton={TextButton(onClick={
                    rotationReady=null
                    rotationSaving=pending
                    if(runCatching {rotationSave.launch("orbit-fotograf-cevrilmis.jpg")}.isFailure){
                        rotationSaving=null;rotationNote="Android kayıt seçicisi açılamadı."
                    }
                }){Text("Çevrilmiş kopyayı kaydet")}},
                dismissButton={TextButton(onClick={rotationReady=null}){Text("Vazgeç")}})
        }
        rotationNote?.let{msg->
            AlertDialog(onDismissRequest={rotationNote=null},title={Text("Fotoğraf kopyası")},text={Text(msg)},
                confirmButton={TextButton(onClick={rotationNote=null}){Text("Kapat")}})
        }
        var downloadQuery by remember { mutableStateOf<com.universal.agent.core.DownloadFinder.Kind?>(null) }
        var downloadInfo by remember { mutableStateOf<String?>(null) }
        var downloadPending by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
        val downloadScope=rememberCoroutineScope()
        val downloadPicker=androidx.activity.compose.rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()){result->
            val uri=result.data?.data?.takeIf{result.resultCode==RESULT_OK}
            val kind=downloadPending?.let{saved->com.universal.agent.core.DownloadFinder.Kind.entries.firstOrNull{it.name==saved}}
            downloadPending=null
            if(uri==null || kind==null)downloadInfo="Dosya seçimi iptal edildi."
            else downloadScope.launch{
                val name=withContext(Dispatchers.IO){com.universal.agent.core.DownloadFinder.name(contentResolver,uri,kind)}
                downloadInfo=if(name!=null)"Seçilen dosya: $name" else "Dosya seçildi, ancak yerel adı doğrulanamadı."
            }
        }
        downloadQuery?.let{kind->
            AlertDialog(onDismissRequest={downloadQuery=null},title={Text(kind.title)},
                text={Text(if(kind==com.universal.agent.core.DownloadFinder.Kind.PDF)
                    "Android’in dosya seçicisinde yalnızca PDF’ler seçilebilir. İndirilenler açılmazsa yan menüden İndirilenler’e dokun."
                    else "Android’in dosya seçicisi açılır. İndirilenler açılmazsa yan menüden İndirilenler’e dokun.")},
                confirmButton={TextButton(onClick={
                    downloadQuery=null
                    val opened=runCatching {
                        val intent=com.universal.agent.core.DownloadFinder.picker(packageManager,kind)
                        if(intent==null)false else{downloadPending=kind.name;downloadPicker.launch(intent);true}
                    }.getOrDefault(false)
                    if(!opened){downloadPending=null;downloadInfo="Sistem dosya seçicisi bu cihazda açılamadı."}
                }){Text("Dosyaları göster")}},
                dismissButton={TextButton(onClick={downloadQuery=null}){Text("Vazgeç")}})
        }
        downloadInfo?.let{msg->
            AlertDialog(onDismissRequest={downloadInfo=null},title={Text("İndirilenler")},text={Text(msg)},
                confirmButton={TextButton(onClick={downloadInfo=null}){Text("Kapat")}})
        }
        var trashGuide by remember { mutableStateOf<com.universal.agent.core.TrashGuide.Request?>(null) }
        var trashLaunchNotice by remember { mutableStateOf(false) }
        trashGuide?.let{request->
            val sources=com.universal.agent.core.TrashGuide.choices(request)
            val installed=sources.filter{com.universal.agent.core.TrashGuide.launchIntent(packageManager,it)!=null}
            AlertDialog(onDismissRequest={trashGuide=null},title={Text("Silinen fotoğrafı bul")},
                text={Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text("Fotoğrafı hangi uygulamada sildiysen önce onun Çöp Kutusu’na bak. Orbit fotoğrafları kontrol etmez veya geri yüklemez.")
                    sources.forEach{source->
                        Text("${source.app}: ${source.path}")
                        if(source in installed)TextButton(onClick={
                            trashGuide=null
                            if(!com.universal.agent.core.TrashGuide.open(this@MainActivity,source))trashLaunchNotice=true
                        }){Text("${source.app} uygulamasını aç")}
                    }
                    if(installed.isEmpty())Text(if(request.source!=null)
                        "Bu uygulama cihazda açılamıyor. Başka bir uygulama açılmadı."
                        else "Bu uygulamalar cihazda açılamıyor. Kullandığın galeride Çöp Kutusu ya da Son Silinenler menüsünü ara.")
                    Text("Çöp Kutusu’nda görünmüyorsa önceden alınmış yedeğe bak. Kurtarma garanti değil.")
                }},
                confirmButton={TextButton(onClick={trashGuide=null}){Text("Kapat")}})
        }
        if(trashLaunchNotice)AlertDialog(onDismissRequest={trashLaunchNotice=false},title={Text("Uygulama açılamadı")},
            text={Text("Başka bir uygulama açılmadı. Hiçbir dosya değişmedi.")},
            confirmButton={TextButton(onClick={trashLaunchNotice=false}){Text("Tamam")}})
        var dialDraft by remember { mutableStateOf<String?>(null) }
        var dialNotice by remember { mutableStateOf<String?>(null) }
        dialDraft?.let{number->
            AlertDialog(onDismissRequest={dialDraft=null},title={Text("Numarayı hazırla")},
                text={Column {
                    Text(number)
                    Text("Numara Telefon uygulamasında gösterilir. Arama ancak sen Arama düğmesine basarsan başlar.")
                }},
                confirmButton={TextButton(onClick={
                    dialDraft=null
                    if(!com.universal.agent.core.DialDraft.open(this@MainActivity,number))
                        dialNotice="Varsayılan sistem Telefon uygulaması açılamadı. Arama başlatılmadı."
                }){Text("Tuş takımını aç")}},
                dismissButton={TextButton(onClick={dialDraft=null}){Text("Vazgeç")}})
        }
        dialNotice?.let{msg->
            AlertDialog(onDismissRequest={dialNotice=null},title={Text("Telefon numarası")},text={Text(msg)},
                confirmButton={TextButton(onClick={dialNotice=null}){Text("Tamam")}})
        }
        var dailyAlarmDraft by remember { mutableStateOf<Pair<com.universal.agent.core.DailyAlarm.Draft,String>?>(null) }
        var dailyAlarmError by remember { mutableStateOf<String?>(null) }
        dailyAlarmDraft?.let{(draft,preview)->
            AlertDialog(onDismissRequest={dailyAlarmDraft=null},title={Text("Tek seferlik alarm kur")},
                text={Text("Bir sonraki saat: $preview. Onaylarsan alarm Android’in Saat uygulamasında ayarlanır.")},
                confirmButton={TextButton(onClick={
                    val current=draft.preview(java.time.ZonedDateTime.now())
                    if(current!=preview){dailyAlarmDraft=draft to current}
                    else{
                        dailyAlarmDraft=null
                        if(!com.universal.agent.core.DailyAlarm.open(this@MainActivity,draft))
                            dailyAlarmError="Uyumlu Saat uygulaması açılamadı. Alarm kurulmadı."
                    }
                }){Text("Alarmı kur")}},
                dismissButton={TextButton(onClick={dailyAlarmDraft=null}){Text("Vazgeç")}})
        }
        dailyAlarmError?.let{msg->
            AlertDialog(onDismissRequest={dailyAlarmError=null},title={Text("Alarm")},text={Text(msg)},
                confirmButton={TextButton(onClick={dailyAlarmError=null}){Text("Tamam")}})
        }
        var appNotificationDraft by remember { mutableStateOf<Pair<com.universal.agent.core.AppNotificationHelp.Request,com.universal.agent.core.AppNotificationHelp.Target>?>(null) }
        var appNotificationStatus by remember { mutableStateOf<String?>(null) }
        appNotificationDraft?.let{(request,target)->
            AlertDialog(onDismissRequest={appNotificationDraft=null},title={Text("${target.label} bildirim ayarları")},
                text={Text(if(request.diagnosis)
                    "Önce bildirim iznine ve ilgili bildirim kategorisine bak. İkisi de açıksa Rahatsız Etmeyin modunu ve uygulamanın kendi ayarlarını kontrol et. Orbit ayarları değiştirmez."
                    else "Android, yalnızca bu uygulamanın bildirim ayarlarını açacak. Orbit ayarları değiştirmez.")},
                confirmButton={TextButton(onClick={
                    appNotificationDraft=null
                    if(!com.universal.agent.core.AppNotificationHelp.open(this@MainActivity,request,target))
                        appNotificationStatus="Uygulamanın bildirim ekranı bu cihazda açılamadı. Hiçbir ayar değiştirilmedi."
                }){Text("Ayarları aç")}},
                dismissButton={TextButton(onClick={appNotificationDraft=null}){Text("Vazgeç")}})
        }
        appNotificationStatus?.let{msg->
            AlertDialog(onDismissRequest={appNotificationStatus=null},title={Text("Uygulama bildirimleri")},text={Text(msg)},
                confirmButton={TextButton(onClick={appNotificationStatus=null}){Text("Tamam")}})
        }
        var dailyTimerDraft by remember { mutableStateOf<com.universal.agent.core.DailyTimer.Draft?>(null) }
        var dailyTimerError by remember { mutableStateOf<String?>(null) }
        dailyTimerDraft?.let{draft->
            AlertDialog(onDismissRequest={dailyTimerDraft=null},title={Text("Geri sayımı başlat")},
                text={Column{
                    Text("Süre: "+draft.duration())
                    draft.label?.let{Text("Ad: "+it)}
                    Text("Onaylarsan sistemin Saat uygulamasına geri sayım isteği iletilir. Alarm veya takvim kaydı oluşturulmaz.")
                }},
                confirmButton={TextButton(onClick={
                    dailyTimerDraft=null
                    if(!com.universal.agent.core.DailyTimer.open(this@MainActivity,draft))
                        dailyTimerError="Bu cihazda uyumlu sistem Saat uygulaması doğrulanamadı. Zamanlayıcı başlatılmadı."
                }){Text("Saat’te başlat")}},
                dismissButton={TextButton(onClick={dailyTimerDraft=null}){Text("Vazgeç")}})
        }
        dailyTimerError?.let{msg->
            AlertDialog(onDismissRequest={dailyTimerError=null},title={Text("Geri sayım")},text={Text(msg)},
                confirmButton={TextButton(onClick={dailyTimerError=null}){Text("Tamam")}})
        }
        var slicePrompt by remember { mutableStateOf<List<Int>?>(null) }
        var sliceReading by remember { mutableStateOf<List<Int>?>(null) }
        var sliceReady by remember { mutableStateOf<Pair<android.net.Uri,com.universal.agent.core.PdfSlice.Result.Ready>?>(null) }
        var sliceSaving by remember { mutableStateOf<Pair<android.net.Uri,com.universal.agent.core.PdfSlice.Result.Ready>?>(null) }
        var sliceBusy by remember { mutableStateOf(false) }
        var sliceMessage by remember { mutableStateOf<String?>(null) }
        val sliceScope=rememberCoroutineScope()
        val sliceSave=androidx.activity.compose.rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")){dest->
            val pending=sliceSaving
            sliceSaving=null
            if(dest==null)sliceMessage="Kayıt iptal edildi."
            else if(pending==null)sliceMessage="PDF doğrulanamadı; dosya yazılmadı."
            else {
                sliceBusy=true
                sliceScope.launch{
                    val ok=withContext(Dispatchers.IO){
                        com.universal.agent.core.PhotoCopy.writeBytes(contentResolver,pending.first,dest,pending.second.bytes)
                    }
                    sliceMessage=if(ok)"Ayrı PDF kaydedildi." else "PDF yazılamadı. Seçilen yerde boş veya eksik dosya kalmış olabilir."
                    sliceBusy=false
                }
            }
        }
        val sliceOpen=androidx.activity.compose.rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->
            val chosen=sliceReading
            sliceReading=null
            if(chosen!=null && uri==null)sliceMessage="PDF seçimi iptal edildi."
            else if(chosen!=null && uri!=null){
                sliceBusy=true
                sliceScope.launch{
                    val result=withContext(Dispatchers.IO){com.universal.agent.core.PdfSlice.create(contentResolver,uri,chosen,cacheDir)}
                    when(result){
                        is com.universal.agent.core.PdfSlice.Result.Ready -> sliceReady=uri to result
                        is com.universal.agent.core.PdfSlice.Result.OutOfRange -> sliceMessage="Bu PDF "+result.total+" sayfa. İstenen sayfalardan biri yok; dosya oluşturulmadı."
                        com.universal.agent.core.PdfSlice.Result.TooLarge -> sliceMessage="PDF 20 MB sınırını aşıyor. Dosya oluşturulmadı."
                        com.universal.agent.core.PdfSlice.Result.Unreadable -> sliceMessage="PDF açılamadı. Şifreli veya desteklenmeyen bir dosya olabilir."
                    }
                    sliceBusy=false
                }
            }
        }
        slicePrompt?.let{pages->
            AlertDialog(onDismissRequest={slicePrompt=null},title={Text("PDF’den sayfa ayır")},
                text={Column {
                    Text("Seçilen sayfalar: "+pages.joinToString(", "))
                    Text("Yeni PDF görüntü kopyasıdır. Metin seçimi, bağlantılar ve form alanları taşınmaz. Orijinal değişmez.")
                }},
                confirmButton={TextButton(enabled=!sliceBusy && sliceReading==null,onClick={
                    slicePrompt=null
                    sliceReading=pages
                    try{sliceOpen.launch(arrayOf("application/pdf"))}
                    catch(_:android.content.ActivityNotFoundException){sliceReading=null;sliceMessage="Android dosya seçicisi bulunamadı."}
                    catch(_:SecurityException){sliceReading=null;sliceMessage="Android dosya seçicisi açılamadı."}
                }){Text("PDF seç")}},dismissButton={TextButton(onClick={slicePrompt=null}){Text("Vazgeç")}})
        }
        sliceReady?.let{doc->
            AlertDialog(onDismissRequest={sliceReady=null},title={Text("Ayrı PDF hazır")},text={Column{
                Text("Sayfa sırası: "+doc.second.pages.joinToString(", "))
                Text("PDF boyutu: "+com.universal.agent.core.AttachmentLimit.format(doc.second.bytes.size.toLong()))
            }},confirmButton={TextButton(enabled=!sliceBusy && sliceSaving==null,onClick={
                sliceReady=null
                sliceSaving=doc
                try{sliceSave.launch("orbit-ayrilan-sayfalar.pdf")}
                catch(_:android.content.ActivityNotFoundException){sliceSaving=null;sliceMessage="Android kayıt seçicisi bulunamadı."}
                catch(_:SecurityException){sliceSaving=null;sliceMessage="Android kayıt seçicisi açılamadı."}
            }){Text("Ayrı PDF’yi kaydet")}},dismissButton={TextButton(onClick={sliceReady=null}){Text("Vazgeç")}})
        }
        sliceMessage?.let{message->AlertDialog(onDismissRequest={sliceMessage=null},title={Text("PDF sayfaları")},
            text={Text(message)},confirmButton={TextButton(onClick={sliceMessage=null}){Text("Tamam")}})}
        var pdfPrompt by remember { mutableStateOf(false) }
        var pdfReading by remember { mutableStateOf(false) }
        var pdfReady by remember { mutableStateOf<Pair<List<android.net.Uri>,com.universal.agent.core.PhotoPdf.Copy>?>(null) }
        var pdfPending by remember { mutableStateOf<Pair<List<android.net.Uri>,com.universal.agent.core.PhotoPdf.Copy>?>(null) }
        var pdfBusy by remember { mutableStateOf(false) }
        var pdfMessage by remember { mutableStateOf<String?>(null) }
        val pdfScope=rememberCoroutineScope()
        val pdfSave=androidx.activity.compose.rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")){dest->
            val pending=pdfPending
            pdfPending=null
            if(dest==null)pdfMessage="PDF kaydı iptal edildi."
            else if(pending==null)pdfMessage="PDF doğrulanamadı; dosya yazılmadı."
            else {
                pdfBusy=true
                pdfScope.launch {
                    val ok=withContext(Dispatchers.IO){
                        pending.first.isNotEmpty() && pending.first.none{com.universal.agent.core.PhotoPdf.sameDocument(it,dest)} &&
                            com.universal.agent.core.PhotoCopy.writeBytes(contentResolver,pending.first.first(),dest,pending.second.pdf)
                    }
                    pdfMessage=if(ok)"PDF kaydedildi." else "PDF yazılamadı. Seçilen yerde boş veya eksik dosya kalmış olabilir."
                    pdfBusy=false
                }
            }
        }
        val pdfOpen=androidx.activity.compose.rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->
            val requested=pdfReading
            pdfReading=false
            if(requested && uri==null)pdfMessage="Fotoğraf seçimi iptal edildi."
            else if(requested && uri!=null){
                pdfBusy=true
                pdfScope.launch {
                    val result=withContext(Dispatchers.IO){com.universal.agent.core.PhotoPdf.create(contentResolver,uri)}
                    if(result!=null)pdfReady=listOf(uri) to result
                    else pdfMessage="JPEG okunamadı veya boyut sınırını aşıyor. PDF oluşturulmadı."
                    pdfBusy=false
                }
            }
        }

        var pdfPages by remember { mutableStateOf<List<Pair<android.net.Uri,String>>?>(null) }
        var addingPdfPage by remember { mutableStateOf(false) }
        var pdfPageNotice by remember { mutableStateOf<String?>(null) }
        val addPagePicker=androidx.activity.compose.rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->
            val requested=addingPdfPage
            addingPdfPage=false
            val current=pdfPages
            if(requested && current!=null && uri==null)pdfPageNotice="Seçim iptal edildi. Önceki sayfalar listede kaldı."
            else if(requested && current!=null && uri!=null && current.size<com.universal.agent.core.PhotoPdf.MAX_PAGES){
                if(current.any{com.universal.agent.core.PhotoPdf.sameDocument(it.first,uri)})pdfPageNotice="Bu fotoğraf zaten listede."
                else{
                    pdfBusy=true
                    pdfScope.launch{
                        val name=withContext(Dispatchers.IO){com.universal.agent.core.PhotoPdf.name(contentResolver,uri)}
                        if(pdfPages==current)pdfPages=current+(uri to name)
                        pdfBusy=false
                        pdfPageNotice=null
                    }
                }
            }
        }
        pdfPages?.let{pages->
            AlertDialog(onDismissRequest={if(!pdfBusy)pdfPages=null},
                title={Text("Fotoğraflardan tek PDF")},
                text={Column(Modifier.heightIn(max=330.dp).verticalScroll(rememberScrollState())){
                    Text("2–5 JPEG fotoğrafı PDF’de görünmesini istediğin sırayla tek tek seç.")
                    if(pages.size<2)Text("PDF hazırlamak için en az iki fotoğraf ekle.")
                    pages.forEachIndexed{i,p->Text("Sayfa "+(i+1)+": "+p.second)}
                    pdfPageNotice?.let{Text(it)}
                    TextButton(enabled=!pdfBusy && !addingPdfPage && pages.size<com.universal.agent.core.PhotoPdf.MAX_PAGES,onClick={
                        addingPdfPage=true
                        try{addPagePicker.launch(arrayOf("image/jpeg"))}
                        catch(_:android.content.ActivityNotFoundException){addingPdfPage=false;pdfPageNotice="Android fotoğraf seçicisi bulunamadı."}
                        catch(_:SecurityException){addingPdfPage=false;pdfPageNotice="Android fotoğraf seçicisi açılamadı."}
                    }){Text("Sayfa ekle")}
                    if(pages.isNotEmpty())TextButton(enabled=!pdfBusy,onClick={pdfPages=pages.dropLast(1);pdfPageNotice=null}){
                        Text("Son sayfayı listeden çıkar")
                    }
                }},
                confirmButton={if(pages.size>=2)TextButton(enabled=!pdfBusy,onClick={
                    val inputs=pages.map{it.first}
                    pdfBusy=true
                    pdfScope.launch{
                        val result=withContext(Dispatchers.IO){com.universal.agent.core.PhotoPdf.createPages(contentResolver,inputs)}
                        if(result!=null){pdfPages=null;pdfReady=inputs to result}
                        else pdfPageNotice="PDF oluşturulamadı. Her fotoğrafın JPEG ve en fazla 12 MB olduğunu kontrol et."
                        pdfBusy=false
                    }
                }){Text("PDF’yi hazırla")}},
                dismissButton={TextButton(enabled=!pdfBusy,onClick={pdfPages=null;pdfPageNotice=null}){Text("Vazgeç")}})
        }
        if(pdfPrompt)AlertDialog(onDismissRequest={pdfPrompt=false},title={Text("Fotoğrafı PDF yap")},
            text={Text("Tek bir JPEG seç. Fotoğraf, kesilmeden bir A4 sayfasına yerleştirilir. Orijinal değişmez ve Orbit dosyayı göndermez.")},
            confirmButton={TextButton(enabled=!pdfBusy && !pdfReading,onClick={
                pdfPrompt=false
                pdfReading=true
                try{pdfOpen.launch(arrayOf("image/jpeg"))}
                catch(_:android.content.ActivityNotFoundException){pdfReading=false;pdfMessage="Android fotoğraf seçicisi bulunamadı."}
                catch(_:SecurityException){pdfReading=false;pdfMessage="Android fotoğraf seçicisi açılamadı."}
            }){Text("JPEG seç")}},dismissButton={TextButton(onClick={pdfPrompt=false}){Text("Vazgeç")}})
        pdfReady?.let { doc ->
            AlertDialog(onDismissRequest={pdfReady=null},title={Text("PDF hazır")},text={Column{
                Text(if(doc.second.pages>1) (doc.second.pages.toString()+" sayfa • A4") else if(doc.second.landscape)"1 sayfa • A4 yatay" else "1 sayfa • A4 dikey")
                Text("PDF boyutu: "+com.universal.agent.core.AttachmentLimit.format(doc.second.pdf.size.toLong()))
                Text("Kayıt yerini seç. Özel belgeler için cihazdaki bir klasörü kullan.")
            }},confirmButton={TextButton(enabled=!pdfBusy && pdfPending==null,onClick={
                pdfReady=null
                pdfPending=doc
                try{pdfSave.launch("orbit-belge.pdf")}
                catch(_:android.content.ActivityNotFoundException){pdfPending=null;pdfMessage="Android kayıt seçicisi bulunamadı."}
                catch(_:SecurityException){pdfPending=null;pdfMessage="Android kayıt seçicisi açılamadı."}
            }){Text("PDF’yi kaydet")}},dismissButton={TextButton(onClick={pdfReady=null}){Text("Vazgeç")}})
        }
        pdfMessage?.let{message->
            AlertDialog(onDismissRequest={pdfMessage=null},title={Text("PDF dosyası")},text={Text(message)},
                confirmButton={TextButton(onClick={pdfMessage=null}){Text("Tamam")}})
        }
        var photoPrompt by remember { mutableStateOf<Int?>(null) }
        var photoPending by remember { mutableStateOf<Int?>(null) }
        var photoReady by remember { mutableStateOf<Pair<android.net.Uri,com.universal.agent.core.PhotoCopy.Copy>?>(null) }
        var photoSaving by remember { mutableStateOf<Pair<android.net.Uri,com.universal.agent.core.PhotoCopy.Copy>?>(null) }
        var photoBusy by remember { mutableStateOf(false) }
        var photoMessage by remember { mutableStateOf<String?>(null) }
        val photoScope=rememberCoroutineScope()
        val photoSave=androidx.activity.compose.rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/jpeg")){dest->
            val pending=photoSaving
            photoSaving=null
            if(dest==null)photoMessage="Kopya kaydı iptal edildi."
            else if(pending==null)photoMessage="Kopya doğrulanamadı. Bir şey yazılmadı."
            else{
                photoBusy=true
                photoScope.launch {
                    val ok=withContext(Dispatchers.IO){
                        com.universal.agent.core.PhotoCopy.write(contentResolver,pending.first,dest,pending.second)
                    }
                    photoMessage=if(ok)"Fotoğraf kopyası kaydedildi." else "Kopya yazılamadı. Seçilen yerde boş veya eksik dosya kalmış olabilir."
                    photoBusy=false
                }
            }
        }
        val photoOpen=androidx.activity.compose.rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->
            val pending=photoPending
            photoPending=null
            if(pending!=null && uri==null) photoMessage="Fotoğraf seçimi iptal edildi."
            else if(pending!=null && uri!=null){
                photoBusy=true
                photoScope.launch {
                    val result=withContext(Dispatchers.IO){com.universal.agent.core.PhotoCopy.create(contentResolver,uri,pending)}
                    when(result){
                        is com.universal.agent.core.PhotoCopy.Result.Ready -> photoReady=uri to result.copy
                        com.universal.agent.core.PhotoCopy.Result.NotSmaller -> photoMessage="Daha küçük bir dosya elde edilemedi. Kopya kaydedilmedi."
                        com.universal.agent.core.PhotoCopy.Result.ReadFailed -> photoMessage="JPEG okunamadı veya desteklenen boyut sınırını aşıyor. Kopya oluşturulmadı."
                    }
                    photoBusy=false
                }
            }
        }
        photoPrompt?.let { width ->
            AlertDialog(onDismissRequest={photoPrompt=null},title={Text("Fotoğrafı küçült")},
                text={Text("Tek bir JPEG seç. Uzun kenarı en fazla "+width+" piksel olan kopya hazırlanır. Orijinal değişmez ve Orbit dosyayı göndermez.")},
                confirmButton={TextButton(enabled=!photoBusy && photoPending==null,onClick={
                    photoPrompt=null
                    photoPending=width
                    try{photoOpen.launch(arrayOf("image/jpeg"))}
                    catch(_:android.content.ActivityNotFoundException){photoPending=null;photoMessage="Android fotoğraf seçicisi bulunamadı."}
                    catch(_:SecurityException){photoPending=null;photoMessage="Android fotoğraf seçicisi açılamadı."}
                }){Text("JPEG seç")}},dismissButton={TextButton(onClick={photoPrompt=null}){Text("Vazgeç")}})
        }
        photoReady?.let{pending->
            AlertDialog(onDismissRequest={photoReady=null},title={Text("Küçük kopya hazır")},text={Column{
                Text("Piksel ölçüsü: "+pending.second.width+" × "+pending.second.height)
                Text("Önce: "+com.universal.agent.core.AttachmentLimit.format(pending.second.sourceSize.toLong()))
                Text("Kopya: "+com.universal.agent.core.AttachmentLimit.format(pending.second.jpeg.size.toLong()))
                Text("Kopyayı kaydedeceğin yeri seç. Özel fotoğraflar için cihazdaki bir klasörü kullan.")
            }},confirmButton={TextButton(enabled=!photoBusy && photoSaving==null,onClick={
                photoReady=null
                photoSaving=pending
                try{photoSave.launch("orbit-fotograf-kucuk.jpg")}
                catch(_:android.content.ActivityNotFoundException){photoSaving=null;photoMessage="Android kayıt seçicisi bulunamadı."}
                catch(_:SecurityException){photoSaving=null;photoMessage="Android kayıt seçicisi açılamadı."}
            }){Text("Kopyayı kaydet")}},dismissButton={TextButton(onClick={photoReady=null}){Text("Vazgeç")}})
        }
        photoMessage?.let{message->
            AlertDialog(onDismissRequest={photoMessage=null},title={Text("Fotoğraf kopyası")},text={Text(message)},
                confirmButton={TextButton(onClick={photoMessage=null}){Text("Tamam")}})
        }
        var limitPrompt by remember { mutableStateOf<com.universal.agent.core.AttachmentLimit.Check?>(null) }
        var limitPending by remember { mutableStateOf<com.universal.agent.core.AttachmentLimit.Check?>(null) }
        var limitResult by remember { mutableStateOf<Pair<com.universal.agent.core.AttachmentLimit.Check,Long?>?>(null) }
        var limitError by remember { mutableStateOf<String?>(null) }
        var limitBusy by remember { mutableStateOf(false) }
        val limitScope=rememberCoroutineScope()
        val fileLimitPicker=androidx.activity.compose.rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->
            val pending=limitPending
            limitPending=null
            if(pending!=null && uri==null)limitError="Dosya seçimi iptal edildi."
            else if(pending!=null && uri!=null){
                limitBusy=true
                limitScope.launch {
                    val bytes=withContext(Dispatchers.IO){
                        com.universal.agent.core.AttachmentLimit.size(contentResolver,uri)
                    }
                    limitResult=pending to bytes
                    limitBusy=false
                }
            }
        }
        limitPrompt?.let { check ->
            AlertDialog(onDismissRequest={limitPrompt=null},title={Text("Dosya boyutu sınırı")},
                text={Column {
                    Text(check.label())
                    Text("Yalnızca seçtiğin dosyanın bildirilen boyutu okunur. Dosya açılmaz, değiştirilmez veya gönderilmez.")
                }},
                confirmButton={TextButton(enabled=!limitBusy && limitPending==null,onClick={
                    limitPrompt=null
                    limitPending=check
                    try{fileLimitPicker.launch(arrayOf("*/*"))}
                    catch(_:android.content.ActivityNotFoundException){limitPending=null;limitError="Android dosya seçicisi bulunamadı."}
                    catch(_:SecurityException){limitPending=null;limitError="Android dosya seçicisi açılamadı."}
                }){Text("Dosya seç")}},
                dismissButton={TextButton(onClick={limitPrompt=null}){Text("Vazgeç")}})
        }
        limitResult?.let { (check,bytes) ->
            val verdict=when(check.actual(bytes)){
                true -> "Sınıra uyuyor"
                false -> "Sınıra uymuyor"
                null -> "Boyut doğrulanamadı"
            }
            AlertDialog(onDismissRequest={limitResult=null},title={Text(verdict)},text={Column{
                Text(check.label())
                if(bytes!=null)Text("Dosya: "+com.universal.agent.core.AttachmentLimit.format(bytes))
                else Text("Dosyayı sağlayan uygulama boyut bildirmedi. Orbit dosyanın içeriğini okumadı.")
            }},confirmButton={TextButton(onClick={limitResult=null}){Text("Kapat")}})
        }
        limitError?.let { error ->
            AlertDialog(onDismissRequest={limitError=null},title={Text("Dosya boyutu sınırı")},text={Text(error)},
                confirmButton={TextButton(onClick={limitError=null}){Text("Tamam")}})
        }
        var imagePickPending by remember { mutableStateOf(false) }
        var imagePrompt by remember { mutableStateOf(false) }
        var imageBusy by remember { mutableStateOf(false) }
        var imageInfo by remember { mutableStateOf<String?>(null) }
        var imageFacts by remember { mutableStateOf<com.universal.agent.core.ImageFacts.Facts?>(null) }
        val imageScope=rememberCoroutineScope()
        val infoPicker=androidx.activity.compose.rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->
            val expected=imagePickPending
            imagePickPending=false
            if(expected && uri==null) imageInfo="Fotoğraf seçimi iptal edildi."
            else if(expected && uri!=null){
                imageBusy=true
                imageScope.launch {
                    val result=withContext(Dispatchers.IO){
                        com.universal.agent.core.AndroidImageFacts.inspect(contentResolver,uri)
                    }
                    imageFacts=result
                    if(result==null)imageInfo="Seçilen dosyanın görsel başlığı okunamadı. PNG veya JPEG gibi başka bir fotoğraf dene."
                    imageBusy=false
                }
            }
        }
        if(imagePrompt) AlertDialog(onDismissRequest={imagePrompt=false},title={Text("Fotoğraf bilgileri")},
            text={Text("Seçtiğin görselin piksel ölçüsü, biçimi ve dosya boyutu gösterilir. Dosya değiştirilmez veya Groq’a gönderilmez.")},
            confirmButton={TextButton(enabled=!imagePickPending && !imageBusy,onClick={
                imagePrompt=false
                imagePickPending=true
                try{infoPicker.launch(arrayOf("image/*"))}
                catch(_:android.content.ActivityNotFoundException){imagePickPending=false;imageInfo="Android dosya seçicisi bulunamadı."}
                catch(_:SecurityException){imagePickPending=false;imageInfo="Android dosya seçicisi açılamadı."}
            }){Text("Fotoğraf seç")}},
            dismissButton={TextButton(onClick={imagePrompt=false}){Text("Vazgeç")}})
        imageFacts?.let{facts->
            AlertDialog(onDismissRequest={imageFacts=null},title={Text("Fotoğraf bilgileri")},
                text={Column {
                    facts.rows().forEach{(label,value)->Text("$label: $value")}
                    Text("Ölçü dosyanın kaydedildiği yöndür; dönmüş görüntüyle farklı olabilir.")
                }},
                confirmButton={TextButton(onClick={imageFacts=null}){Text("Kapat")}})
        }
        imageInfo?.let{info->
            AlertDialog(onDismissRequest={imageInfo=null},title={Text("Fotoğraf bilgileri")},text={Text(info)},
                confirmButton={TextButton(onClick={imageInfo=null}){Text("Tamam")}})
        }
        var readPickPending by remember { mutableStateOf(false) }
        var readPrompt by remember { mutableStateOf(false) }
        var readingFile by remember { mutableStateOf(false) }
        var readInfo by remember { mutableStateOf<String?>(null) }
        val readScope=rememberCoroutineScope()
        val fileReader=androidx.activity.compose.rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){ uri ->
            val expected=readPickPending
            readPickPending=false
            if(expected && uri==null) readInfo="Dosya seçimi iptal edildi."
            else if(expected && uri!=null && uri.scheme=="content" && !uri.authority.isNullOrEmpty()){
                readingFile=true
                readScope.launch {
                    val answer=withContext(Dispatchers.IO) {
                        com.universal.agent.core.TextFileReader.read{ contentResolver.openInputStream(uri) }
                    }
                    when(answer){
                        is com.universal.agent.core.TextFileReader.Result.Text -> largePrint=answer.value
                        com.universal.agent.core.TextFileReader.Result.TooLarge -> readInfo="Dosya 32 KB sınırını aşıyor. Daha küçük bir metin dosyası seç."
                        com.universal.agent.core.TextFileReader.Result.Empty -> readInfo="Bu dosyada gösterilecek metin yok."
                        com.universal.agent.core.TextFileReader.Result.Unsupported -> readInfo="Bu dosya desteklenen bir metin biçiminde değil. UTF-8 veya BOM’lu UTF-16 dene."
                        com.universal.agent.core.TextFileReader.Result.Unreadable -> readInfo="Seçilen dosya okunamadı."
                    }
                    readingFile=false
                }
            }else if(uri!=null)readInfo="Dosya seçimi doğrulanamadı. İçerik okunmadı."
        }
        if(readPrompt)AlertDialog(onDismissRequest={readPrompt=false},
            title={Text("Metin dosyası aç")},
            text={Text("Yalnızca seçtiğin metin dosyası büyük yazıyla gösterilir. Orbit içeriği Groq’a göndermez ve dosyayı değiştirmez.")},
            confirmButton={TextButton(enabled=!readPickPending && !readingFile,onClick={
                readPrompt=false
                readPickPending=true
                try{fileReader.launch(arrayOf("text/plain"))}
                catch(_:android.content.ActivityNotFoundException){readPickPending=false;readInfo="Android dosya seçicisi bulunamadı."}
                catch(_:SecurityException){readPickPending=false;readInfo="Android dosya seçicisi açılamadı."}
            }){Text("Metin dosyası seç")}},
            dismissButton={TextButton(onClick={readPrompt=false}){Text("Vazgeç")}})
        readInfo?.let{info->
            AlertDialog(onDismissRequest={readInfo=null},title={Text("Metin dosyası")},text={Text(info)},
                confirmButton={TextButton(onClick={readInfo=null}){Text("Tamam")}})
        }
        var largePrintHelp by remember { mutableStateOf(false) }
        largePrint?.let { com.universal.agent.ui.LargePrintDialog(it){largePrint=null} }
        if(largePrintHelp)AlertDialog(onDismissRequest={largePrintHelp=false},
            title={Text("Gösterilecek metni yaz")},
            text={Text("Örnek: Büyük yazıyla göster: Yarın saat 10.30’da buluşalım.")},
            confirmButton={TextButton(onClick={largePrintHelp=false}){Text("Komutu düzenle")}})



        var photoPairLayout by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<com.universal.agent.core.PhotoPair.Layout?>(null) }
        com.universal.agent.ui.PhotoPairDialog(photoPairLayout){photoPairLayout=null}
        var shiftCommand by remember { mutableStateOf<String?>(null) }
        com.universal.agent.ui.ShiftLedgerDialog(shiftCommand){shiftCommand=null}
        var parcelPreview by remember { mutableStateOf<com.universal.agent.core.ParcelTracking.Request?>(null) }
        var parcelNote by remember { mutableStateOf<String?>(null) }
        var parcelCopied by remember { mutableStateOf(false) }
        parcelPreview?.let{q->
            AlertDialog(onDismissRequest={parcelPreview=null},title={Text("Kargo takibi")},text={Column{
                Text(q.carrier.label)
                Text("Takip kodu: "+q.code)
                Text(q.carrier.domain)
                Text("Orbit kargonun durumunu sorgulamaz. Kodu kopyaladıktan sonra resmî sayfaya kendin yapıştırabilirsin.")
                TextButton(onClick={
                    parcelCopied=com.universal.agent.core.ParcelTracking.copy(this@MainActivity,q)
                    if(!parcelCopied){parcelPreview=null;parcelNote="Kod panoya kopyalanamadı."}
                }){Text(if(parcelCopied)"Kod kopyalandı" else "Kodu kopyala")}
            }},confirmButton={TextButton(onClick={
                parcelPreview=null
                if(!com.universal.agent.core.ParcelTracking.open(this@MainActivity,q.carrier))parcelNote="Takip sayfası açılamadı."
            }){Text("Resmî siteyi aç")}},dismissButton={TextButton(onClick={parcelPreview=null}){Text("Vazgeç")}})
        }
        parcelNote?.let{msg->
            AlertDialog(onDismissRequest={parcelNote=null},title={Text("Kargo takibi")},text={Text(msg)},
                confirmButton={TextButton(onClick={parcelNote=null}){Text("Kapat")}})
        }
        var localReminder by remember { mutableStateOf<com.universal.agent.core.LocalReminder.Request?>(null) }
        var wantsReminderCancel by remember { mutableStateOf<String?>(null) }
        var reminderNote by remember { mutableStateOf<String?>(null) }
        var reminderBusy by remember { mutableStateOf(false) }
        val reminderScope=rememberCoroutineScope()
        localReminder?.let{req->
            val old=com.universal.agent.core.LocalReminder.pending(this@MainActivity)
            AlertDialog(onDismissRequest={if(!reminderBusy)localReminder=null},title={Text("Yerel hatırlatma")},
                text={Column{
                    Text(req.text)
                    Text(com.universal.agent.core.LocalReminder.duration(req.seconds)+" sonra")
                    if(old!=null)Text("Önceki Orbit hatırlatması bu hatırlatmayla değişecek.")
                    Text("Android bildirimi geciktirebilir. Telefonu yeniden başlatırsan veya uygulamayı zorla durdurursan hatırlatma kaybolabilir.")
                }},
                confirmButton={TextButton(enabled=!reminderBusy,onClick={
                    reminderBusy=true
                    reminderScope.launch{
                        val value=withContext(Dispatchers.IO){com.universal.agent.core.LocalReminder.schedule(this@MainActivity,req)}
                        reminderBusy=false
                        localReminder=null
                        reminderNote=when(value){
                            com.universal.agent.core.LocalReminder.Result.SCHEDULED -> "Hatırlatma kuruldu."
                            com.universal.agent.core.LocalReminder.Result.NO_NOTIFICATION -> "Bildirimler kapalı. Hatırlatma kurulmadı."
                            com.universal.agent.core.LocalReminder.Result.FAILED -> "Hatırlatma kurulamadı."
                        }
                    }
                }){Text("Hatırlatmayı kur")}},dismissButton={TextButton(enabled=!reminderBusy,onClick={localReminder=null}){Text("Vazgeç")}})
        }
        wantsReminderCancel?.let{label->
            AlertDialog(onDismissRequest={wantsReminderCancel=null},title={Text("Orbit hatırlatmasını iptal et")},text={Text(label)},
                confirmButton={TextButton(onClick={
                    wantsReminderCancel=null
                    reminderScope.launch{
                        val ok=withContext(Dispatchers.IO){com.universal.agent.core.LocalReminder.cancel(this@MainActivity)}
                        reminderNote=if(ok)"Hatırlatma iptal edildi." else "Hatırlatma iptal edilemedi."
                    }
                }){Text("Hatırlatmayı iptal et")}},dismissButton={TextButton(onClick={wantsReminderCancel=null}){Text("Vazgeç")}})
        }
        reminderNote?.let{msg->
            AlertDialog(onDismissRequest={reminderNote=null},title={Text("Orbit hatırlatma")},text={Text(msg)},
                confirmButton={TextButton(onClick={reminderNote=null}){Text("Kapat")}})
        }
        var photoPrivacyPrompt by remember { mutableStateOf<com.universal.agent.core.PhotoPrivacy.Action?>(null) }
        var photoPrivacyPending by remember { mutableStateOf<com.universal.agent.core.PhotoPrivacy.Action?>(null) }
        var photoPrivacyBusy by remember { mutableStateOf(false) }
        var photoPrivacyResult by remember { mutableStateOf<Pair<String,String>?>(null) }
        var cleanPhoto by remember { mutableStateOf<Pair<android.net.Uri,ByteArray>?>(null) }
        var cleanPhotoSaving by remember { mutableStateOf<Pair<android.net.Uri,ByteArray>?>(null) }
        val photoPrivacyScope=rememberCoroutineScope()
        val photoPrivacyOpen=androidx.activity.compose.rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()){ret->
            val action=photoPrivacyPending
            photoPrivacyPending=null
            val uri=ret.data?.data?.takeIf{ret.resultCode==android.app.Activity.RESULT_OK}
            if(action!=null && uri!=null){
                photoPrivacyBusy=true
                photoPrivacyScope.launch{
                    val raw=withContext(Dispatchers.IO){com.universal.agent.core.PhotoPrivacy.read(contentResolver,uri)}
                    if(raw==null)photoPrivacyResult="Fotoğraf okunamadı" to "En fazla 12 MB boyutunda bir JPEG seç."
                    else if(action==com.universal.agent.core.PhotoPrivacy.Action.INSPECT){
                        val fix=raw.fix
                        photoPrivacyResult=if(fix!=null)"Fotoğraftaki kayıtlı konum" to fix.label()
                        else "Kayıtlı konum okunamadı" to "Bu kopyada okunabilir GPS bilgisi yok. Dosyayı sağlayan uygulama da bu bilgiyi gizlemiş olabilir."
                    }else{
                        val copy=withContext(Dispatchers.IO){com.universal.agent.core.PhotoPrivacy.cleanCopy(raw)}
                        if(copy==null)photoPrivacyResult="Kopya oluşturulamadı" to "Orijinal fotoğraf değiştirilmedi."
                        else cleanPhoto=uri to copy
                    }
                    photoPrivacyBusy=false
                }
            }else if(action!=null)photoPrivacyResult="Fotoğraf seçimi iptal edildi" to "Hiçbir fotoğraf değiştirilmedi."
        }
        val cleanPhotoSave=androidx.activity.compose.rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/jpeg")){dest->
            val pending=cleanPhotoSaving
            cleanPhotoSaving=null
            if(pending!=null&&dest!=null){
                photoPrivacyBusy=true
                photoPrivacyScope.launch{
                    val ok=withContext(Dispatchers.IO){com.universal.agent.core.PhotoCopy.writeBytes(contentResolver,pending.first,dest,pending.second)}
                    photoPrivacyBusy=false
                    photoPrivacyResult=(if(ok)"Konumsuz JPEG kopyası kaydedildi" else "Kopya kaydedilemedi") to "Orijinal fotoğraf değiştirilmedi."
                }
            }else if(pending!=null)photoPrivacyResult="Kayıt iptal edildi" to "Orijinal fotoğraf değiştirilmedi."
        }
        photoPrivacyPrompt?.let{a->
            val reading=a==com.universal.agent.core.PhotoPrivacy.Action.INSPECT
            AlertDialog(onDismissRequest={photoPrivacyPrompt=null},title={Text(if(reading)"Fotoğrafın konumunu kontrol et" else "Konumsuz fotoğraf kopyası")},
                text={Text(if(reading)"Orbit yalnızca JPEG içindeki GPS bilgisini okur. Telefonun konumunu istemez, harita açmaz."
                    else "Yeni JPEG’de çekim tarihi ve cihaz bilgisi de aktarılmaz. Görüntü yeniden sıkıştırılır ve büyükse küçültülür.")},
                confirmButton={TextButton(onClick={
                    photoPrivacyPrompt=null;photoPrivacyPending=a
                    if(runCatching{photoPrivacyOpen.launch(com.universal.agent.core.FileCompare.picker().setType("image/jpeg"))}.isFailure){
                        photoPrivacyPending=null;photoPrivacyResult="Görsel seçici açılamadı" to "Hiçbir işlem yapılmadı."
                    }
                }){Text("JPEG seç")}},dismissButton={TextButton(onClick={photoPrivacyPrompt=null}){Text("Vazgeç")}})
        }
        cleanPhoto?.let{copy->
            AlertDialog(onDismissRequest={cleanPhoto=null},title={Text("Konumsuz kopya hazır")},text={Text("Ayrı kopyanın kayıt yerini seç.")},
                confirmButton={TextButton(onClick={
                    cleanPhoto=null;cleanPhotoSaving=copy
                    if(runCatching{cleanPhotoSave.launch("orbit-konumsuz.jpg")}.isFailure){
                        cleanPhotoSaving=null;photoPrivacyResult="Kayıt seçici açılamadı" to "Orijinal değiştirilmedi."
                    }
                }){Text("Kopyayı kaydet")}},dismissButton={TextButton(onClick={cleanPhoto=null}){Text("Vazgeç")}})
        }
        photoPrivacyResult?.let{(title,msg)->
            AlertDialog(onDismissRequest={photoPrivacyResult=null},title={Text(title)},text={Text(msg)},
                confirmButton={TextButton(onClick={photoPrivacyResult=null}){Text("Kapat")}})
        }
        var groceryRows by remember { mutableStateOf<List<com.universal.agent.core.GroceryList.Item>?>(null) }
        var groceryBusy by remember { mutableStateOf(false) }
        var groceryError by remember { mutableStateOf<String?>(null) }
        val groceryScope=rememberCoroutineScope()
        groceryRows?.let{rows->
            AlertDialog(onDismissRequest={if(!groceryBusy)groceryRows=null},title={Text("Alışveriş listem")},
                text={Column(Modifier.verticalScroll(rememberScrollState())){
                    Text("Alınacak: "+rows.count{!it.done})
                    if(rows.isEmpty())Text("Liste boş. Örnek: Alışveriş listeme süt ve ekmek ekle.")
                    rows.forEach{row->
                        androidx.compose.foundation.layout.Row(
                            Modifier.fillMaxWidth().toggleable(value=row.done,enabled=!groceryBusy,role=Role.Checkbox,onValueChange={done->
                                if(!groceryBusy){
                                    groceryBusy=true
                                    groceryScope.launch{
                                        val updated=withContext(Dispatchers.IO){com.universal.agent.core.GroceryList.check(this@MainActivity,row.title,done)}
                                        groceryBusy=false
                                        if(updated==null)groceryError="İşaret kaydedilemedi."
                                        else groceryRows=updated
                                    }
                                }
                            }),verticalAlignment=androidx.compose.ui.Alignment.CenterVertically){
                            androidx.compose.material3.Checkbox(checked=row.done,onCheckedChange=null)
                            Text(row.title)
                        }
                    }
                }},confirmButton={TextButton(enabled=!groceryBusy,onClick={groceryRows=null}){Text("Kapat")}})
        }
        groceryError?.let{msg->
            AlertDialog(onDismissRequest={groceryError=null},title={Text("Alışveriş listesi")},text={Text(msg)},
                confirmButton={TextButton(onClick={groceryError=null}){Text("Kapat")}})
        }
        var zipPrompt by remember { mutableStateOf(false) }
        var zipPending by remember { mutableStateOf(false) }
        var zipBusy by remember { mutableStateOf(false) }
        var zipList by remember { mutableStateOf<Pair<android.net.Uri,com.universal.agent.core.ZipPreview.Opened>?>(null) }
        var zipPrepared by remember { mutableStateOf<Triple<android.net.Uri,String,ByteArray>?>(null) }
        var zipSaving by remember { mutableStateOf<Triple<android.net.Uri,String,ByteArray>?>(null) }
        var zipNotice by remember { mutableStateOf<String?>(null) }
        val zipScope=rememberCoroutineScope()
        val zipOpen=androidx.activity.compose.rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()){a->
            val uri=a.data?.data?.takeIf{a.resultCode==android.app.Activity.RESULT_OK}
            if(zipPending && uri!=null){
                zipBusy=true
                zipScope.launch{
                    val z=withContext(Dispatchers.IO){com.universal.agent.core.ZipPreview.inspect(cacheDir,contentResolver,uri)}
                    zipBusy=false
                    if(z==null)zipNotice="Arşiv okunamadı. En fazla 20 MiB’lık geçerli bir ZIP seç."
                    else zipList=uri to z
                }
            }else if(zipPending)zipNotice="Arşiv seçimi iptal edildi."
            zipPending=false
        }
        val zipSave=androidx.activity.compose.rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")){dst->
            val x=zipSaving
            zipSaving=null
            if(x!=null && dst!=null){
                zipBusy=true
                zipScope.launch{
                    val ok=withContext(Dispatchers.IO){com.universal.agent.core.PhotoCopy.writeBytes(contentResolver,x.first,dst,x.third)}
                    zipBusy=false
                    zipNotice=if(ok)"Seçilen dosyanın ayrı kopyası kaydedildi." else "Kopya kaydedilemedi. ZIP değiştirilmedi."
                }
            }else if(x!=null)zipNotice="Kopya kaydetme iptal edildi."
        }
        if(zipPrompt)AlertDialog(onDismissRequest={zipPrompt=false},title={Text("ZIP içeriğini gör")},
            text={Text("Arşivi seç. Orbit önce yalnızca dosya listesini gösterir.")},
            confirmButton={TextButton(onClick={
                zipPrompt=false;zipPending=true
                if(runCatching{zipOpen.launch(com.universal.agent.core.FileCompare.picker())}.isFailure){
                    zipPending=false;zipNotice="Dosya seçici açılamadı."
                }
            }){Text("ZIP seç")}},dismissButton={TextButton(onClick={zipPrompt=false}){Text("Vazgeç")}})
        zipList?.let{(uri,z)->
            AlertDialog(onDismissRequest={zipList=null},title={Text("ZIP içindeki dosyalar")},
                text={Column(Modifier.verticalScroll(rememberScrollState())){
                    Text("Arşivde "+z.count+" dosya var. Kopyalamak istediğin dosyayı seçebilirsin.")
                    if(z.ignored>0)Text(z.ignored.toString()+" dosya adı güvenli veya tekil olmadığı için listelenmedi.")
                    if(z.count-z.ignored>z.items.size)Text("İlk 50 dosya gösteriliyor.")
                    z.items.forEach{entry->
                        if(entry.canExtract)TextButton(onClick={
                            zipList=null;zipBusy=true
                            zipScope.launch{
                                val bytes=withContext(Dispatchers.IO){com.universal.agent.core.ZipPreview.extract(cacheDir,z,entry)}
                                zipBusy=false
                                if(bytes!=null)zipPrepared=Triple(uri,entry.name,bytes)
                                else zipNotice="Seçilen dosya güvenli biçimde çıkarılamadı."
                            }
                        }){Text(entry.path)}
                        else Text(entry.path+" (kopyalanamaz)")
                    }
                }},confirmButton={TextButton(onClick={zipList=null}){Text("Kapat")}})
        }
        zipPrepared?.let{x->
            AlertDialog(onDismissRequest={zipPrepared=null},title={Text("ZIP kopyası hazır")},
                text={Text(x.second+" için kayıt yerini seç. Arşiv değiştirilmez.")},
                confirmButton={TextButton(onClick={
                    zipPrepared=null;zipSaving=x
                    if(runCatching{zipSave.launch("orbit-"+x.second)}.isFailure){zipSaving=null;zipNotice="Kayıt seçici açılamadı."}
                }){Text("Kopyayı kaydet")}},dismissButton={TextButton(onClick={zipPrepared=null}){Text("Vazgeç")}})
        }
        zipNotice?.let{notice->
            AlertDialog(onDismissRequest={zipNotice=null},title={Text("ZIP arşivi")},text={Text(notice)},
                confirmButton={TextButton(onClick={zipNotice=null}){Text("Kapat")}})
        }
        var invitePrompt by remember { mutableStateOf(false) }
        var invitePending by remember { mutableStateOf(false) }
        var inviteBusy by remember { mutableStateOf(false) }
        var inviteRead by remember { mutableStateOf<com.universal.agent.core.CalendarInvite.Preview?>(null) }
        var inviteNotice by remember { mutableStateOf<String?>(null) }
        val inviteScope=rememberCoroutineScope()
        val invitePicker=androidx.activity.compose.rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()){activity->
            val pending=invitePending
            invitePending=false
            val uri=activity.data?.data?.takeIf{activity.resultCode==android.app.Activity.RESULT_OK}
            if(pending && uri!=null){
                inviteBusy=true
                inviteScope.launch{
                    val result=withContext(Dispatchers.IO){com.universal.agent.core.CalendarInvite.read(contentResolver,uri)}
                    inviteBusy=false
                    when(result){
                        is com.universal.agent.core.CalendarInvite.Result.Ready -> inviteRead=result.preview
                        com.universal.agent.core.CalendarInvite.Result.Multiple -> inviteNotice="Dosyada birden fazla etkinlik var. Tek etkinlik içeren bir davet seç."
                        com.universal.agent.core.CalendarInvite.Result.Invalid -> inviteNotice="Geçerli bir takvim daveti okunamadı."
                    }
                }
            }else if(pending)inviteNotice="Dosya seçimi iptal edildi."
        }
        if(invitePrompt)AlertDialog(onDismissRequest={invitePrompt=false},title={Text("Takvim davetini oku")},
            text={Text("İndirdiğin bir .ics dosyası seç. Orbit yalnızca önizler; takvime eklemez, davete yanıt vermez.")},
            confirmButton={TextButton(onClick={
                invitePrompt=false;invitePending=true
                if(runCatching{invitePicker.launch(com.universal.agent.core.FileCompare.picker())}.isFailure){
                    invitePending=false;inviteNotice="Dosya seçici açılamadı."
                }
            }){Text("Davet dosyası seç")}},dismissButton={TextButton(onClick={invitePrompt=false}){Text("Vazgeç")}})
        inviteRead?.let{v->
            AlertDialog(onDismissRequest={inviteRead=null},title={Text("Davet önizlemesi")},text={Column(Modifier.verticalScroll(rememberScrollState())){
                Text(v.title)
                Text("Başlangıç: "+v.start)
                v.end?.let{Text("Bitiş: "+it)}
                if(v.place!=null)Text("Yer: "+v.place) else Text("Yer belirtilmemiş.")
                v.notes.forEach{Text(it)}
                Text("Takvime eklenmedi. Davete yanıt verilmedi.")
            }},confirmButton={TextButton(onClick={inviteRead=null}){Text("Kapat")}})
        }
        inviteNotice?.let{notice->
            AlertDialog(onDismissRequest={inviteNotice=null},title={Text("Takvim daveti")},text={Text(notice)},
                confirmButton={TextButton(onClick={inviteNotice=null}){Text("Kapat")}})
        }
        var mapPreview by remember { mutableStateOf<String?>(null) }
        var mapWebPreview by remember { mutableStateOf<String?>(null) }
        var mapNotice by remember { mutableStateOf<String?>(null) }
        mapPreview?.let{query->
            AlertDialog(onDismissRequest={mapPreview=null},title={Text("Haritada ara")},text={Column{
                Text(query)
                Text("Onaylarsan yalnızca bu arama harita uygulamasına aktarılır. Orbit konumunu okumaz.")
            }},confirmButton={TextButton(onClick={
                mapPreview=null
                if(!com.universal.agent.core.MapLookup.open(this@MainActivity,query,web=false))mapWebPreview=query
            }){Text("Haritada aç")}},dismissButton={TextButton(onClick={mapPreview=null}){Text("Vazgeç")}})
        }
        mapWebPreview?.let{query->
            AlertDialog(onDismissRequest={mapWebPreview=null},title={Text("Harita uygulaması açılamadı")},
                text={Column{Text(query);Text("İstersen aynı sorguyu Google Haritalar’ın web bağlantısıyla açabilirsin.")}},
                confirmButton={TextButton(onClick={
                    mapWebPreview=null
                    if(!com.universal.agent.core.MapLookup.open(this@MainActivity,query,web=true))mapNotice="Web bağlantısını açacak uygulama bulunamadı."
                }){Text("Google Haritalar’ı aç")}},dismissButton={TextButton(onClick={mapWebPreview=null}){Text("Vazgeç")}})
        }
        mapNotice?.let{notice->
            AlertDialog(onDismissRequest={mapNotice=null},title={Text("Haritada ara")},text={Text(notice)},
                confirmButton={TextButton(onClick={mapNotice=null}){Text("Kapat")}})
        }
        var photoTextPrompt by remember { mutableStateOf(false) }
        var photoTextPending by remember { mutableStateOf(false) }
        var photoTextBusy by remember { mutableStateOf(false) }
        var photoTextRead by remember { mutableStateOf<com.universal.agent.core.PhotoText.Result.Found?>(null) }
        var photoTextNotice by remember { mutableStateOf<String?>(null) }
        val photoTextScope=rememberCoroutineScope()
        val photoTextPicker=androidx.activity.compose.rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()){activity->
            val pending=photoTextPending
            photoTextPending=false
            val uri=activity.data?.data?.takeIf{activity.resultCode==android.app.Activity.RESULT_OK}
            if(pending && uri!=null){
                photoTextBusy=true
                photoTextScope.launch{
                    val result=withContext(Dispatchers.IO){com.universal.agent.core.PhotoText.read(contentResolver,uri)}
                    photoTextBusy=false
                    when(result){
                        is com.universal.agent.core.PhotoText.Result.Found -> photoTextRead=result
                        com.universal.agent.core.PhotoText.Result.Blank -> photoTextNotice="Okunabilir yazı bulunamadı. Daha net veya yakından çekilmiş bir fotoğraf seç."
                        com.universal.agent.core.PhotoText.Result.Unreadable -> photoTextNotice="Görsel okunamadı. PNG, JPEG veya WebP biçiminde en fazla 16 MiB’lık bir görsel seç."
                    }
                }
            }else if(pending)photoTextNotice="Görsel seçimi iptal edildi."
        }
        if(photoTextPrompt)AlertDialog(onDismissRequest={photoTextPrompt=false},title={Text("Fotoğraftaki yazıyı oku")},
            text={Text("Bir görsel seç. Orbit içindeki yazıyı bu telefonda okur. Görsel Groq’a gönderilmez.")},
            confirmButton={TextButton(onClick={
                photoTextPrompt=false;photoTextPending=true
                if(runCatching{photoTextPicker.launch(com.universal.agent.core.PhotoText.picker())}.isFailure){
                    photoTextPending=false;photoTextNotice="Görsel seçici açılamadı."
                }
            }){Text("Görsel seç")}},dismissButton={TextButton(onClick={photoTextPrompt=false}){Text("Vazgeç")}})
        if(photoTextBusy)AlertDialog(onDismissRequest={},title={Text("Görsel okunuyor")},text={Text("Yazı telefonda çıkarılıyor.")},confirmButton={})
        photoTextRead?.let{result->
            AlertDialog(onDismissRequest={photoTextRead=null},title={Text("Fotoğraftan okunan yazı")},
                text={Column(Modifier.verticalScroll(rememberScrollState())){
                    androidx.compose.foundation.text.selection.SelectionContainer{
                        Text(result.text,fontSize=22.sp)
                    }
                    if(result.shortened)Text("Metin uzun olduğu için ilk 5.000 karakter gösteriliyor.")
                    Text("Önemli bilgileri fotoğrafla karşılaştır.")
                }},confirmButton={TextButton(onClick={photoTextRead=null}){Text("Kapat")}})
        }
        photoTextNotice?.let{notice->
            AlertDialog(onDismissRequest={photoTextNotice=null},title={Text("Fotoğraftaki yazı")},text={Text(notice)},
                confirmButton={TextButton(onClick={photoTextNotice=null}){Text("Kapat")}})
        }
        var clipPrompt by remember { mutableStateOf<com.universal.agent.core.AudioClip.Range?>(null) }
        var clipInput by remember { mutableStateOf<com.universal.agent.core.AudioClip.Range?>(null) }
        var clipReady by remember { mutableStateOf<Pair<android.net.Uri,ByteArray>?>(null) }
        var clipSavePending by remember { mutableStateOf<Pair<android.net.Uri,ByteArray>?>(null) }
        var clipBusy by remember { mutableStateOf(false) }
        var clipNotice by remember { mutableStateOf<String?>(null) }
        val clipScope=rememberCoroutineScope()
        val clipOpen=androidx.activity.compose.rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()){ result->
            val range=clipInput
            val uri=result.data?.data?.takeIf{result.resultCode==android.app.Activity.RESULT_OK}
            clipInput=null
            if(range!=null && uri!=null){
                clipBusy=true
                clipScope.launch{
                    val made=withContext(Dispatchers.IO){com.universal.agent.core.AudioClip.clip(cacheDir,contentResolver,uri,range)}
                    clipBusy=false
                    when(made){
                        is com.universal.agent.core.AudioClip.Result.Ready -> clipReady=uri to made.bytes
                        com.universal.agent.core.AudioClip.Result.Outside -> clipNotice="Seçtiğin aralık kaydın süresini aşıyor."
                        com.universal.agent.core.AudioClip.Result.Unsupported -> clipNotice="Kayıt kesilemedi. Bir AAC ses parçası içeren ve 20 MiB’ı aşmayan bir M4A seç."
                    }
                }
            }else if(range!=null)clipNotice="Kayıt seçimi iptal edildi."
        }
        val clipSave=androidx.activity.compose.rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("audio/mp4")){dest->
            val pending=clipSavePending
            clipSavePending=null
            if(pending!=null && dest!=null){
                clipBusy=true
                clipScope.launch{
                    val ok=withContext(Dispatchers.IO){com.universal.agent.core.PhotoCopy.writeBytes(contentResolver,pending.first,dest,pending.second)}
                    clipBusy=false
                    clipNotice=if(ok)"Kesilen ses ayrı M4A dosyası olarak kaydedildi." else "Kopya kaydedilemedi. Orijinal kaydın üzerine yazılmadı."
                }
            }else if(pending!=null)clipNotice="Kaydetme iptal edildi."
        }
        clipPrompt?.let{range->
            AlertDialog(onDismissRequest={clipPrompt=null},title={Text("Ses kaydını kes")},
                text={Column{Text(range.label());Text("Bir M4A (AAC) kaydı seç. Orijinal kayıt değiştirilmez veya gönderilmez.")}},
                confirmButton={TextButton(onClick={
                    clipPrompt=null
                    clipInput=range
                    if(runCatching{clipOpen.launch(com.universal.agent.core.AudioClip.picker())}.isFailure){
                        clipInput=null;clipNotice="Dosya seçici açılamadı."
                    }
                }){Text("Ses kaydı seç")}},
                dismissButton={TextButton(onClick={clipPrompt=null}){Text("Vazgeç")}})
        }
        clipReady?.let{ready->
            AlertDialog(onDismissRequest={clipReady=null},title={Text("Ses klibi hazır")},
                text={Text("Kesim AAC kare sınırlarına hizalanır. Orijinal dosya değişmedi.")},
                confirmButton={TextButton(onClick={
                    clipReady=null;clipSavePending=ready
                    if(runCatching{clipSave.launch("orbit-ses-klibi.m4a")}.isFailure){clipSavePending=null;clipNotice="Kayıt seçici açılamadı."}
                }){Text("Kopyayı kaydet")}},dismissButton={TextButton(onClick={clipReady=null}){Text("Vazgeç")}})
        }
        clipNotice?.let{notice->
            AlertDialog(onDismissRequest={clipNotice=null},title={Text("Ses kaydı")},text={Text(notice)},
                confirmButton={TextButton(onClick={clipNotice=null}){Text("Kapat")}})
        }
        var screenDimming by remember { mutableStateOf<List<String>?>(null) }
        screenDimming?.let{rows->
            AlertDialog(onDismissRequest={screenDimming=null},title={Text("Ekran neden kararmış olabilir?")},
                text={Column{rows.forEach{Text(it)}}},confirmButton={TextButton(onClick={screenDimming=null}){Text("Kapat")}})
        }
        var batteryTemperatureReport by remember { mutableStateOf<String?>(null) }
        batteryTemperatureReport?.let{result->
            AlertDialog(onDismissRequest={batteryTemperatureReport=null},title={Text("Pil sıcaklığı")},text={Column{
                Text(result)
                Text("Bu pilin ölçümüdür; işlemci sıcaklığı veya ısınmanın nedeni değildir.")
            }},confirmButton={TextButton(onClick={batteryTemperatureReport=null}){Text("Kapat")}})
        }
        var keyboardReport by remember { mutableStateOf<String?>(null) }
        keyboardReport?.let{result->
            AlertDialog(onDismissRequest={keyboardReport=null},title={Text("Seçili ekran klavyesi")},text={Column{
                Text(result)
                Text("Klavye değiştirilmedi. Yazdıkların okunmadı.")
            }},confirmButton={TextButton(onClick={keyboardReport=null}){Text("Kapat")}})
        }
        var scanQrPrompt by remember { mutableStateOf(false) }
        var scanQrBusy by remember { mutableStateOf(false) }
        var scanQrPending by remember { mutableStateOf(false) }
        var scanQrOutput by remember { mutableStateOf<Pair<String,String>?>(null) }
        val scanQrScope=rememberCoroutineScope()
        val scanQrPicker=androidx.activity.compose.rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()){activity->
            val pending=scanQrPending
            scanQrPending=false
            val uri=activity.data?.data?.takeIf{activity.resultCode==android.app.Activity.RESULT_OK}
            if(pending){
                if(uri==null)scanQrOutput="QR okuma iptal edildi" to "Görsel açılmadı."
                else{
                    scanQrBusy=true
                    scanQrScope.launch{
                        val result=withContext(Dispatchers.IO){com.universal.agent.core.ScreenshotQr.read(contentResolver,uri)}
                        scanQrBusy=false
                        scanQrOutput=when(result){
                            is com.universal.agent.core.ScreenshotQr.Result.Text -> "QR içeriği" to result.content
                            com.universal.agent.core.ScreenshotQr.Result.NoCode -> "QR bulunamadı" to "Kodun tamamının göründüğü bir ekran görüntüsü seç."
                            com.universal.agent.core.ScreenshotQr.Result.Multiple -> "Birden fazla QR bulundu" to "Yalnızca okumak istediğin kodu içeren bir görsel seç."
                            com.universal.agent.core.ScreenshotQr.Result.UnsafeText -> "QR içeriği gösterilemedi" to "Kod çok uzun veya yazının görünümünü değiştiren işaretler içeriyor."
                            com.universal.agent.core.ScreenshotQr.Result.InvalidImage -> "Görsel okunamadı" to "16 MB veya daha küçük bir PNG, JPEG ya da WebP görseli seç."
                        }
                    }
                }
            }
        }
        if(scanQrPrompt)AlertDialog(onDismissRequest={scanQrPrompt=false},title={Text("Ekran görüntüsünden QR oku")},
            text={Text("Tek bir ekran görüntüsü veya fotoğraf seç. Orbit QR içeriğini telefonda okur; bağlantı varsa açmaz.")},
            confirmButton={TextButton(onClick={
                scanQrPrompt=false
                scanQrPending=true
                if(runCatching{scanQrPicker.launch(com.universal.agent.core.ScreenshotQr.picker())}.isFailure){
                    scanQrPending=false
                    scanQrOutput="Görsel seçici açılamadı" to "Hiçbir dosya okunmadı."
                }
            }){Text("Görsel seç")}},dismissButton={TextButton(onClick={scanQrPrompt=false}){Text("Vazgeç")}})
        scanQrOutput?.let{(title,content)->
            AlertDialog(onDismissRequest={scanQrOutput=null},title={Text(title)},text={Column(Modifier.verticalScroll(rememberScrollState())){
                Text(content)
                if(title=="QR içeriği")Text("Kodun içeriği düz metindir. Hiçbir bağlantı açılmadı.")
            }},confirmButton={TextButton(onClick={scanQrOutput=null}){Text("Kapat")}})
        }
        var compareStep by remember { mutableIntStateOf(0) }
        var comparePending by remember { mutableIntStateOf(0) }
        var compareFirst by remember { mutableStateOf<android.net.Uri?>(null) }
        var compareBusy by remember { mutableStateOf(false) }
        var compareResult by remember { mutableStateOf<Pair<String,String>?>(null) }
        val compareScope=rememberCoroutineScope()
        fun closeCompare(){
            compareFirst=null
            compareStep=0
            comparePending=0
        }
        val comparisonPicker=androidx.activity.compose.rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()){activity->
            val pending=comparePending
            comparePending=0
            val uri=activity.data?.data?.takeIf{activity.resultCode==android.app.Activity.RESULT_OK}
            if(pending!=0){
                val first=compareFirst
                if(uri==null){
                    closeCompare()
                    compareResult="Karşılaştırma iptal edildi" to "Dosyalarda değişiklik yapılmadı."
                }else if(pending==1){
                    compareFirst=uri
                    compareStep=2
                }else if(first!=null){
                    closeCompare()
                    compareBusy=true
                    compareScope.launch{
                        val result=withContext(Dispatchers.IO){com.universal.agent.core.FileCompare.read(contentResolver,first,uri)}
                        compareBusy=false
                        val title=when(result){
                            com.universal.agent.core.FileCompare.Result.IDENTICAL -> "İki dosyanın içeriği aynı"
                            com.universal.agent.core.FileCompare.Result.DIFFERENT -> "İki dosyanın içeriği farklı"
                            com.universal.agent.core.FileCompare.Result.SAME_SELECTION -> "Aynı dosyayı iki kere seçtin"
                            com.universal.agent.core.FileCompare.Result.TOO_LARGE -> "Dosya boyutu karşılaştırma sınırını aştı"
                            com.universal.agent.core.FileCompare.Result.UNREADABLE -> "Dosyalar karşılaştırılamadı"
                        }
                        val detail=if(result==com.universal.agent.core.FileCompare.Result.TOO_LARGE)
                            "Karşılaştırmak için 16 MiB veya daha küçük iki dosya seç."
                        else "Dosyalar değiştirilmedi, silinmedi veya Orbit tarafından gönderilmedi."
                        compareResult=title to detail
                    }
                }else closeCompare()
            }
        }
        if(compareStep!=0){
            val step=compareStep
            val button=if(step==1)"İlk dosyayı seç" else "İkinci dosyayı seç"
            AlertDialog(onDismissRequest={closeCompare()},title={Text("İki dosyayı karşılaştır")},
                text={Text(if(step==1)"İki dosyanın içeriği okunup bu telefonda karşılaştırılır. Dosyalar değiştirilmez."
                    else "İlk dosya seçildi. Şimdi karşılaştıracağın diğer dosyayı seç.")},
                confirmButton={TextButton(onClick={
                    compareStep=0
                    comparePending=step
                    if(runCatching{comparisonPicker.launch(com.universal.agent.core.FileCompare.picker())}.isFailure){
                        closeCompare()
                        compareResult="Dosya seçici açılamadı" to "Hiçbir dosya değiştirilmedi."
                    }
                }){Text(button)}},
                dismissButton={TextButton(onClick={closeCompare()}){Text("Vazgeç")}})
        }
        compareResult?.let{(title,details)->
            AlertDialog(onDismissRequest={compareResult=null},title={Text(title)},text={Text(details)},
                confirmButton={TextButton(onClick={compareResult=null}){Text("Kapat")}})
        }
        var appVersion by remember { mutableStateOf<com.universal.agent.core.InstalledAppVersion.Report?>(null) }
        var appVersionNotice by remember { mutableStateOf<String?>(null) }
        appVersion?.let{report->
            AlertDialog(onDismissRequest={appVersion=null},title={Text("${report.label} sürümü")},
                text={Column{
                    Text(if(report.version!=null)"Yüklü sürüm: ${report.version}" else "Yüklü sürüm adı okunamadı.")
                    Text("Bu telefonda yüklü sürümdür; mağazadaki güncelleme durumu kontrol edilmedi.")
                }},
                confirmButton={TextButton(onClick={appVersion=null}){Text("Kapat")}})
        }
        appVersionNotice?.let{msg->
            AlertDialog(onDismissRequest={appVersionNotice=null},title={Text("Uygulama sürümü")},text={Text(msg)},
                confirmButton={TextButton(onClick={appVersionNotice=null}){Text("Kapat")}})
        }
        var contactPreview by remember { mutableStateOf<com.universal.agent.core.ContactDraft.Draft?>(null) }
        var contactNotice by remember { mutableStateOf<String?>(null) }
        contactPreview?.let{draft->
            AlertDialog(onDismissRequest={contactPreview=null},title={Text("Rehber taslağı")},
                text={Column{
                    Text(draft.name)
                    Text(draft.phone)
                    Text("Yalnızca Android’in yeni kişi ekranı doldurulur. Kaydet’e sen basmadan kişi eklenmez.")
                }},
                confirmButton={TextButton(onClick={
                    contactPreview=null
                    if(!com.universal.agent.core.ContactDraft.open(this@MainActivity,draft))
                        contactNotice="Uygun sistem Rehber uygulaması açılamadı. Kişi kaydedilmedi."
                }){Text("Rehberde aç")}},
                dismissButton={TextButton(onClick={contactPreview=null}){Text("Vazgeç")}})
        }
        contactNotice?.let{msg->
            AlertDialog(onDismissRequest={contactNotice=null},title={Text("Rehber taslağı")},text={Text(msg)},
                confirmButton={TextButton(onClick={contactNotice=null}){Text("Kapat")}})
        }
        var linkQrReady by remember { mutableStateOf<Triple<String,String?,android.graphics.Bitmap>?>(null) }
        var linkQrSaving by remember { mutableStateOf<android.graphics.Bitmap?>(null) }
        var linkQrNote by remember { mutableStateOf<String?>(null) }
        var linkQrBusy by remember { mutableStateOf(false) }
        val linkQrScope=rememberCoroutineScope()
        val linkQrSaver=androidx.activity.compose.rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/png")){uri->
            val image=linkQrSaving
            linkQrSaving=null
            if(uri==null)linkQrNote="PNG kaydı iptal edildi."
            else if(image==null || uri.scheme!="content")linkQrNote="QR kopyası hazır değil, bir şey yazılmadı."
            else{
                linkQrBusy=true
                linkQrScope.launch{
                    val ok=withContext(Dispatchers.IO){
                        runCatching {contentResolver.openOutputStream(uri,"w")?.use{image.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)}==true}.getOrDefault(false)
                    }
                    linkQrBusy=false
                    linkQrNote=if(ok)"QR kodu PNG olarak kaydedildi." else "PNG yazılamadı."
                }
            }
        }
        linkQrReady?.let{(payload,domain,image)->
            AlertDialog(onDismissRequest={linkQrReady=null},title={Text(if(domain==null)"Metin QR kodu" else "Bağlantı QR kodu")},
                text={Column(Modifier.verticalScroll(rememberScrollState())){
                    if(domain!=null)Text("Alan adı: "+domain)
                    Text(payload)
                    androidx.compose.foundation.Image(image.asImageBitmap(),contentDescription=if(domain==null)"Metnin QR kodu" else "Bağlantının QR kodu",
                        modifier=Modifier.fillMaxWidth().heightIn(max=270.dp))
                    Text(if(domain==null)"Metin gönderilmedi. QR kodunu okutan kişi metni görebilir." else "Bağlantı açılmadı veya gönderilmedi.")
                }},
                confirmButton={TextButton(onClick={
                    linkQrReady=null
                    linkQrSaving=image
                    if(runCatching{linkQrSaver.launch(if(domain==null)"orbit-metin-qr.png" else "orbit-baglanti-qr.png")}.isFailure){
                        linkQrSaving=null;linkQrNote="Android kayıt ekranı açılamadı."
                    }
                }){Text("PNG kaydet")}},
                dismissButton={TextButton(onClick={linkQrReady=null}){Text("Kapat")}})
        }
        linkQrNote?.let{msg->
            AlertDialog(onDismissRequest={linkQrNote=null},title={Text("QR kodu")},text={Text(msg)},
                confirmButton={TextButton(onClick={linkQrNote=null}){Text("Kapat")}})
        }
        var lockPrivacy by remember { mutableStateOf<com.universal.agent.core.LockNoticePrivacy.Goal?>(null) }
        var lockPrivacyUnavailable by remember { mutableStateOf(false) }
        lockPrivacy?.let{goal->
            val page=com.universal.agent.core.DirectSettingsPages.Page.LOCK_NOTICE_PRIVACY
            val fallback=com.universal.agent.core.DirectSettingsPages.willUseFallback(packageManager,page)
            AlertDialog(onDismissRequest={lockPrivacy=null},title={Text(page.title)},
                text={Text(com.universal.agent.core.LockNoticePrivacy.guidance(goal,fallback))},
                confirmButton={TextButton(onClick={
                    lockPrivacy=null
                    lockPrivacyUnavailable=!com.universal.agent.core.DirectSettingsPages.open(this@MainActivity,page)
                }){Text("Ayarları aç")}},
                dismissButton={TextButton(onClick={lockPrivacy=null}){Text("Vazgeç")}})
        }
        if(lockPrivacyUnavailable)AlertDialog(onDismissRequest={lockPrivacyUnavailable=false},title={Text("Bildirim ayarları açılamadı")},
            text={Text("Android Ayarlar’da Kilit ekranında bildirimler bölümünü ara. Hiçbir ayar değişmedi.")},
            confirmButton={TextButton(onClick={lockPrivacyUnavailable=false}){Text("Kapat")}})
        var capturePrompt by remember { mutableStateOf(false) }
        var captureBusy by remember { mutableStateOf(false) }
        var captureState by remember { mutableStateOf<Pair<String,String?>?>(null) }
        val captureScope=rememberCoroutineScope()
        val capturePicker=androidx.activity.compose.rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->
            if(uri==null)captureState="Fotoğraf seçimi iptal edildi." to null
            else{
                captureBusy=true
                captureScope.launch{
                    val result=withContext(Dispatchers.IO){com.universal.agent.core.PhotoTakenTime.read(contentResolver,uri)}
                    captureBusy=false
                    captureState=when(result){
                        is com.universal.agent.core.PhotoTakenTime.Result.Known -> "Çekim bilgisi: ${result.stamp.text}" to result.stamp.zone
                        com.universal.agent.core.PhotoTakenTime.Result.Missing -> "Dosyada geçerli bir çekim tarihi yok. Dosya tarihini çekim tarihi olarak göstermiyorum." to null
                        com.universal.agent.core.PhotoTakenTime.Result.Unreadable -> "Fotoğraf okunamadı. En fazla 12 MB boyutunda bir JPEG seç." to null
                    }
                }
            }
        }
        if(capturePrompt)AlertDialog(onDismissRequest={capturePrompt=false},title={Text("Fotoğrafın çekim tarihi")},
            text={Text("Bir JPEG seç. Yalnızca fotoğrafın kendi çekim tarihine ve varsa saat farkına bakılır. Dosya değiştirilmez.")},
            confirmButton={TextButton(onClick={
                capturePrompt=false
                if(runCatching{capturePicker.launch(arrayOf("image/jpeg"))}.isFailure)
                    captureState="Android fotoğraf seçicisi açılamadı." to null
            }){Text("JPEG seç")}},
            dismissButton={TextButton(onClick={capturePrompt=false}){Text("Vazgeç")}})
        captureState?.let { (value,zone) ->
            AlertDialog(onDismissRequest={captureState=null},title={Text("Fotoğrafın çekim tarihi")},
                text={Column{
                    Text(value)
                    if(zone!=null){
                        Text(zone)
                        Text("Bu bilgi fotoğraf dosyasına yazılmıştır; çekim anını bağımsız olarak doğrulamaz.")
                    }
                }},
                confirmButton={TextButton(onClick={captureState=null}){Text("Kapat")}})
        }
        var backupCheck by remember { mutableStateOf<com.universal.agent.core.BackupCheck.Scope?>(null) }
        var backupFailure by remember { mutableStateOf(false) }
        backupCheck?.let{subject->
            val isPhone=subject==com.universal.agent.core.BackupCheck.Scope.PHONE
            val direct=isPhone && com.universal.agent.core.BackupCheck.hasDirect(this@MainActivity)
            AlertDialog(onDismissRequest={backupCheck=null},title={Text(subject.title)},
                text={Column(Modifier.verticalScroll(rememberScrollState())){
                    Text(subject.guide)
                    if(isPhone)Text(if(direct)"Ekran açılmazsa Ayarlar’da Yedekleme’yi ara."
                        else "Bu cihazda doğrudan kısayol bulunamadı. Genel Ayarlar açılır; Yedekleme’yi ara.")
                    Text("Orbit yedekleme başlatmaz, geri yüklemez veya ayar değiştirmez.")
                }},
                confirmButton={TextButton(onClick={
                    backupCheck=null
                    if(isPhone && !com.universal.agent.core.BackupCheck.openPhone(this@MainActivity))backupFailure=true
                }){Text(if(!isPhone)"Kapat" else if(direct)"Yedekleme ayarlarını aç" else "Genel ayarları aç")}},
                dismissButton={if(isPhone)TextButton(onClick={backupCheck=null}){Text("Vazgeç")}})
        }
        if(backupFailure)AlertDialog(onDismissRequest={backupFailure=false},title={Text("Yedekleme ekranı açılamadı")},
            text={Text("Telefonun Ayarlar uygulamasında Yedekleme’yi ara. Ayar değişmedi.")},
            confirmButton={TextButton(onClick={backupFailure=false}){Text("Kapat")}})
        var permissionReport by remember { mutableStateOf<com.universal.agent.core.AppPermissionHelp.Report?>(null) }
        var permissionNotice by remember { mutableStateOf<String?>(null) }
        permissionReport?.let { report ->
            AlertDialog(onDismissRequest={permissionReport=null},title={Text("${report.target.label}: ${report.request.kind.label} izni")},
                text={Column(Modifier.verticalScroll(rememberScrollState())){
                    Text(report.state)
                    Text(report.guidance)
                    Text("Orbit izinleri değiştirmez. Dilersen izinleri Android ayarlarından kendin yönetebilirsin.")
                }},
                confirmButton={TextButton(onClick={
                    permissionReport=null
                    if(!com.universal.agent.core.AppPermissionHelp.open(this@MainActivity,report))
                        permissionNotice="Bu uygulamanın Android bilgileri açılamadı. Hiçbir izin değiştirilmedi."
                }){Text("Uygulama bilgilerini aç")}},
                dismissButton={TextButton(onClick={permissionReport=null}){Text("Vazgeç")}})
        }
        permissionNotice?.let{msg->
            AlertDialog(onDismissRequest={permissionNotice=null},title={Text("Uygulama izinleri")},text={Text(msg)},
                confirmButton={TextButton(onClick={permissionNotice=null}){Text("Kapat")}})
        }
        var headphoneHelp by remember { mutableStateOf<com.universal.agent.core.HeadphoneHelp.Summary?>(null) }
        headphoneHelp?.let { result ->
            AlertDialog(onDismissRequest={headphoneHelp=null},title={Text("Kulaklık ve medya sesi")},
                text={Column(Modifier.verticalScroll(rememberScrollState())){
                    Text("Android’in bildirdiği çıkışlar: ${result.outputs}")
                    Text("Yeni medya için beklenen çıkış: ${result.route}")
                    Text("Medya sesi: ${result.volume}")
                    Text(result.advice)
                    Text("Orbit ses çalmaz veya ayar değiştirmez.")
                }},
                confirmButton={TextButton(onClick={headphoneHelp=null}){Text("Kapat")}})
        }
        var ringerHelp by remember { mutableStateOf<com.universal.agent.core.RingerHelp.Summary?>(null) }
        ringerHelp?.let { result ->
            AlertDialog(onDismissRequest={ringerHelp=null},title={Text("Telefon neden çalmıyor?")},
                text={Column {
                    Text("Zil modu: "+result.mode)
                    Text("Zil sesi: "+result.ring)
                    Text("Rahatsız Etmeyin: "+result.dnd)
                    Text(result.advice)
                }},
                confirmButton={TextButton(onClick={ringerHelp=null}){Text("Kapat")}})
        }
        var chargeHelp by remember { mutableStateOf<com.universal.agent.core.ChargeHelp.Summary?>(null) }
        chargeHelp?.let { charge ->
            AlertDialog(onDismissRequest={chargeHelp=null},title={Text("Şarj kontrolü")},
                text={Column {
                    charge.percent?.let{Text("Pil: %"+it)}
                    Text(charge.finding)
                    Text(charge.next)
                }},
                confirmButton={TextButton(onClick={chargeHelp=null}){Text("Kapat")}})
        }
        var internetHelp by remember { mutableStateOf<com.universal.agent.core.InternetHelp.Summary?>(null) }
        internetHelp?.let { result ->
            AlertDialog(onDismissRequest={internetHelp=null},title={Text("İnternet bağlantısı")},
                text={Column {
                    Text(result.finding)
                    Text(result.next)
                    Text("Orbit bağlantıyı değiştirmedi ve dışarıya test isteği göndermedi.")
                }},
                confirmButton={TextButton(onClick={internetHelp=null}){Text("Kapat")}})
        }
        var deviceStatus by remember { mutableStateOf<List<Pair<String,String>>?>(null) }
        deviceStatus?.let { rows ->
            AlertDialog(onDismissRequest={deviceStatus=null},title={Text("Telefon durum özeti")},
                text={Column {
                    rows.forEach { (label, value) -> Text("$label: $value") }
                    Text("Bağlantı bilgisi Android’in son denetimine göre gösterilir.")
                }},
                confirmButton={TextButton(onClick={deviceStatus=null}){Text("Kapat")}})
        }
        var settingsPage by remember { mutableStateOf<com.universal.agent.core.DirectSettingsPages.Page?>(null) }
        var settingsUnavailable by remember { mutableStateOf(false) }
        settingsPage?.let { target ->
            AlertDialog(
                onDismissRequest={ settingsPage=null },
                title={ Text(target.title) },
                text={ Text(com.universal.agent.core.DirectSettingsPages.guidance(target,com.universal.agent.core.DirectSettingsPages.willUseFallback(packageManager,target))) },
                confirmButton={ TextButton(onClick={
                    settingsUnavailable=!com.universal.agent.core.DirectSettingsPages.open(this@MainActivity,target)
                    settingsPage=null
                }){ Text("Ayarları aç") } },
                dismissButton={ TextButton(onClick={settingsPage=null}){Text("Vazgeç")} }
            )
        }
        if(settingsUnavailable) AlertDialog(
            onDismissRequest={settingsUnavailable=false},
            title={Text("Bu ayar sayfası açılamadı")},
            text={Text("Orbit bu cihazda istenen Android ayar sayfasına doğrudan erişemedi. Hiçbir ayar değiştirilmedi.")},
            confirmButton={TextButton(onClick={settingsUnavailable=false}){Text("Tamam")}}
        )
        if (privateStop) AlertDialog(
            onDismissRequest = { privateStop = false },
            title = { Text("Metin Groq’a gönderilmedi") },
            text = { Text("Bu görev metni güvenli gönderim koşullarına uymuyor ve Orbit onu yerelde tanıyamadı. Gizli bilgi, bağlantı veya kod eklemeden yeniden yazabilirsin.") },
            confirmButton = { TextButton(onClick = { privateStop = false }) { Text("Tamam") } }
        )
        if (fontHelp) AlertDialog(
            onDismissRequest = { fontHelp = false },
            title = { Text("Yazı boyutu nasıl büyütülür?") },
            text = { Text(checkNotNull(com.universal.agent.core.GroqIntent.HELP_FONT.guidance)) },
            confirmButton = { TextButton(onClick = { fontHelp = false }) { Text("Tamam") } }
        )
        localHelp?.let { instructions ->
            AlertDialog(onDismissRequest = { localHelp = null },
                title = { Text("Nasıl yapılır?") }, text = { Text(instructions) },
                confirmButton = { TextButton(onClick = { localHelp = null }) { Text("Tamam") } })
        }
        pendingScope?.let { task ->
            com.universal.agent.ui.CloudTaskApproval(settings.providerLabel, task, dismiss = { pendingScope = null }) { pkg ->
                pendingScope = null
                AgentController.start(this@MainActivity, task, cloud = true, targetPackage = pkg)
            }
        }
        textOutput?.let { value ->
            AlertDialog(
                onDismissRequest = { textOutput = null },
                title = { Text(com.universal.agent.core.LocalTextTools.title) },
                text = {
                    androidx.compose.foundation.text.selection.SelectionContainer {
                        Text(value, Modifier.heightIn(max=340.dp).verticalScroll(rememberScrollState()))
                    }
                },
                confirmButton = { TextButton(onClick = { textOutput = null }) { Text("Kapat") } }
            )
        }
        if(showTextHelp) AlertDialog(
            onDismissRequest={showTextHelp=false},
            title={Text(com.universal.agent.core.LocalTextTools.helpTitle)},
            text={Text(com.universal.agent.core.LocalTextTools.help)},
            confirmButton={TextButton(onClick={showTextHelp=false}){Text("Komutu düzenle")}}
        )
        if (rejectedList) AlertDialog(
            onDismissRequest = { rejectedList = false },
            title = { Text(com.universal.agent.core.LightPlan.rejectedListTitle) },
            text = { Text(com.universal.agent.core.LightPlan.listInstructions) },
            confirmButton = { TextButton(onClick = { rejectedList = false }) { Text("Komutu düzenle") } }
        )
        if (needsConnection) AlertDialog(
            onDismissRequest = { needsConnection = false },
            title = { Text("Bu görev için bağlantı gerekiyor") },
            text = { Text("Ayarlar bölümünden ${settings.providerLabel} anahtarını ve izinlerini kontrol et. “Wi-Fi açık mı?” gibi görevler internetsiz çalışır.") },
            confirmButton = { TextButton(onClick = { needsConnection = false; page = 1 }) { Text("Ayarlar") } },
            dismissButton = { TextButton(onClick = { needsConnection = false }) { Text("Vazgeç") } }
        )
        fun submitOrbitCommand(rawCommand: String, previewOnly: Boolean = false) {
                val command=com.universal.agent.core.EverydayWording.rewrite(rawCommand)
                val route = if (previewOnly) TaskRouting.previewRoute(command) ?: return
                    else TaskRouting.choose(command, settings.plannerReady, settings.agentReady, settings.directGroqPlanner,
                        groqFirst = settings.groqTextReady)
                when (route) {
                    TaskRouting.Route.GROQ_FIRST -> AgentController.start(this@MainActivity, command, cloud = false,
                        groqFirst = true, onLocalPreview = { example ->
                            if (!isFinishing && !isDestroyed && lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED))
                                submitOrbitCommand(example, previewOnly = true)
                        }, onScopedGroqTask = {
                            if (!isFinishing && !isDestroyed && settings.directGroqAvailableForResearch) pendingScope = command
                        })
                    TaskRouting.Route.LOCAL_SPEECH -> {
                        closeSpeech()
                        speechText=com.universal.agent.core.SpeechCommand.payload(command)
                        speechResult=com.universal.agent.core.SpeechCommand.isCalculatedRequest(command)
                        speechHelp=speechText==null && !speechResult
                        resultHelp=speechText==null && speechResult
                    }
                    TaskRouting.Route.PHOTO_ROTATE -> if(!rotationBusy && rotationSaving==null && rotationRead==null && rotationReady==null)
                        rotationPrompt=com.universal.agent.core.PhotoRotation.parse(command)
                    TaskRouting.Route.DOWNLOAD_FINDER -> downloadQuery=com.universal.agent.core.DownloadFinder.parse(command)
                    TaskRouting.Route.TRASH_GUIDE -> trashGuide=com.universal.agent.core.TrashGuide.parse(command)
                    TaskRouting.Route.DIAL_DRAFT -> {
                        val number=com.universal.agent.core.DialDraft.parse(command)
                        if(number!=null)dialDraft=number
                        else dialNotice="Tek bir numara yaz. Kısa servis kodları, yıldız, kare ve dahili numaralar desteklenmez."
                    }
                    TaskRouting.Route.DAILY_ALARM -> {
                        val alarm=com.universal.agent.core.DailyAlarm.parse(command)
                        if(alarm!=null)dailyAlarmDraft=alarm to alarm.preview(java.time.ZonedDateTime.now())
                        else dailyAlarmError="Saati net yaz. Örnek: Sabah 7’ye alarm kur veya saat 19:00’a alarm kur."
                    }
                    TaskRouting.Route.APP_NOTIFICATION_HELP -> {
                        val request=com.universal.agent.core.AppNotificationHelp.parse(command)
                        if(request!=null){
                            val matches=com.universal.agent.core.AppNotificationHelp.resolve(request,
                                com.universal.agent.core.AppNotificationHelp.visibleApps(this@MainActivity))
                            if(matches.size==1)appNotificationDraft=request to matches.single()
                            else appNotificationStatus=if(matches.isEmpty())
                                "Bu adla bir uygulama bulunamadı. Ana ekrandaki uygulama adını tam yazmayı dene."
                                else "Bu adla birden fazla uygulama var. Yanlış uygulamanın ayarları açılmadı."
                        }
                    }
                    TaskRouting.Route.DAILY_TIMER -> {
                        val t=com.universal.agent.core.DailyTimer.parse(command)
                        if(t!=null)dailyTimerDraft=t
                        else dailyTimerError="1 saniye ile 60 dakika arasında tek bir süre yaz. Örnek: Çay için 5 dakika tut."
                    }
                    TaskRouting.Route.PDF_SLICE -> if(!sliceBusy && sliceReading==null && sliceSaving==null){
                        val p=com.universal.agent.core.PdfSlice.parse(command)
                        if(p!=null)slicePrompt=p
                        else sliceMessage="Birbirinden farklı en fazla beş geçerli sayfa yaz. Örnek: PDF’den sayfa ayır: 3, 1"
                    }
                    TaskRouting.Route.MULTI_PHOTO_PDF -> if(!pdfBusy && !addingPdfPage && pdfPending==null){pdfPages=emptyList();pdfPageNotice=null}
                    TaskRouting.Route.PHOTO_PDF -> if(!pdfBusy && !pdfReading && pdfPending==null)pdfPrompt=true
                    TaskRouting.Route.PHOTO_COPY -> {
                        if(!photoBusy && photoPending==null && photoSaving==null) {
                            val cap=com.universal.agent.core.PhotoCopy.limit(command)
                            if(cap!=null)photoPrompt=cap
                            else photoMessage="Uzun kenar için 320 ile 1600 arasında bir piksel değeri yaz."
                        }
                    }
                    TaskRouting.Route.ATTACHMENT_LIMIT -> {
                        if(!limitBusy && limitPending==null) {
                            val check=com.universal.agent.core.AttachmentLimit.parse(command)
                            if(check!=null)limitPrompt=check
                            else limitError="Sınırı 5 MB veya 2,5 MB gibi yaz. Binlik ayıracı kullanma."
                        }
                    }
                    TaskRouting.Route.IMAGE_FACTS -> {
                        if(com.universal.agent.core.ImageFacts.accepts(command)){
                            if(!imagePickPending && !imageBusy)imagePrompt=true
                        }else imageInfo="Örnek: Fotoğrafın boyutunu göster. Ardından tek fotoğraf seç."
                    }
                    TaskRouting.Route.TEXT_READER -> {
                        if(com.universal.agent.core.TextFileReader.accepts(command)){
                            if(!readPickPending && !readingFile)readPrompt=true
                        }else readInfo="Örnek: Metin dosyasını büyük yazıyla aç. Dosyayı ardından kendin seçersin."
                    }
                    TaskRouting.Route.TEXT_EXPORT -> {
                        if(!exportWriting && pendingExport==null){
                            exportDraft=com.universal.agent.core.TextFileExport.parse(command)
                            exportHelp=exportDraft==null
                        }
                    }
                    TaskRouting.Route.RANDOM_CHOICE -> {
                        drawText=com.universal.agent.core.RandomChoice.draw(command)
                        drawHelp=drawText==null
                    }
                    TaskRouting.Route.REDACT -> {
                        maskedText=com.universal.agent.core.TextRedaction.mask(command)
                        maskHelp=maskedText==null
                    }
                    TaskRouting.Route.SMS_DRAFT -> {
                        smsDraft=com.universal.agent.core.SmsDraftCommand.parse(command)
                        smsDraftHelp=smsDraft==null
                    }
                    TaskRouting.Route.CALENDAR_DRAFT -> {
                        calendarDraft=com.universal.agent.core.CalendarDraftCommand.parse(command)
                        calendarDraftHelp=calendarDraft==null
                    }
                    TaskRouting.Route.CATALOG -> catalogQuery=command
                    TaskRouting.Route.NOTES -> orbitNoteCommand=com.universal.agent.core.NoteCommand.parse(command)
                    TaskRouting.Route.LARGE_PRINT -> {
                        largePrint=com.universal.agent.core.LargePrintCommand.parse(command)
                        largePrintHelp=largePrint==null
                    }
                    TaskRouting.Route.PHOTO_PAIR -> { photoPairLayout=com.universal.agent.core.PhotoPair.parse(command) }
                    TaskRouting.Route.SHIFT_LEDGER -> { shiftCommand=command }
                    TaskRouting.Route.PARCEL_TRACKING -> {
                        val q=com.universal.agent.core.ParcelTracking.parse(command)
                        if(q==null)parcelNote="Taşıyıcıyı ve takip kodunu kontrol et. PTT, Yurtiçi Kargo ve Aras Kargo destekleniyor."
                        else{parcelCopied=false;parcelPreview=q}
                    }
                    TaskRouting.Route.LOCAL_REMINDER -> {
                        if(!reminderBusy){
                            if(com.universal.agent.core.LocalReminder.isCancel(command)){
                                val current=com.universal.agent.core.LocalReminder.pending(this@MainActivity)
                                if(current==null)reminderNote="Bekleyen Orbit hatırlatması yok."
                                else wantsReminderCancel=current
                            }else{
                                val q=com.universal.agent.core.LocalReminder.parse(command)
                                if(q==null)reminderNote="5 saniye ile 24 saat arasında ve bir başlıkla dene."
                                else localReminder=q
                            }
                        }
                    }
                    TaskRouting.Route.PHOTO_PRIVACY -> {
                        if(!photoPrivacyBusy&&photoPrivacyPending==null&&cleanPhotoSaving==null){
                            photoPrivacyResult=null
                            photoPrivacyPrompt=com.universal.agent.core.PhotoPrivacy.parse(command)
                        }
                    }
                    TaskRouting.Route.GROCERY_LIST -> {
                        if(!groceryBusy){
                            val request=com.universal.agent.core.GroceryList.parse(command)
                            if(request==null)groceryError="Ne ekleyeceğini yaz. Örnek: Alışveriş listeme süt ve ekmek ekle."
                            else{
                                groceryBusy=true
                                groceryScope.launch{
                                    val rows=withContext(Dispatchers.IO){
                                        when(request){
                                            is com.universal.agent.core.GroceryList.Request.Add -> com.universal.agent.core.GroceryList.add(this@MainActivity,request.names)
                                            com.universal.agent.core.GroceryList.Request.Open -> com.universal.agent.core.GroceryList.load(this@MainActivity)
                                        }
                                    }
                                    groceryBusy=false
                                    if(rows==null)groceryError="Liste okunamadı veya kaydedilemedi. En fazla 60 ürün saklanabilir."
                                    else groceryRows=rows
                                }
                            }
                        }
                    }
                    TaskRouting.Route.ZIP_PREVIEW -> {
                        if(!zipBusy && !zipPending && zipSaving==null){zipNotice=null;zipPrompt=true}
                    }
                    TaskRouting.Route.CALENDAR_INVITE -> {
                        if(!inviteBusy && !invitePending){inviteRead=null;inviteNotice=null;invitePrompt=true}
                    }
                    TaskRouting.Route.MAP_LOOKUP -> {
                        val query=com.universal.agent.core.MapLookup.parse(command)
                        if(query==null)mapNotice="Aramak istediğin yerin adını, gerekirse şehirle birlikte yaz. Örnek: Haritada ara: Samsun Garı"
                        else mapPreview=query
                    }
                    TaskRouting.Route.PHOTO_TEXT -> {
                        if(!photoTextBusy && !photoTextPending){photoTextRead=null;photoTextNotice=null;photoTextPrompt=true}
                    }
                    TaskRouting.Route.AUDIO_CLIP -> {
                        if(!clipBusy && clipInput==null && clipSavePending==null){
                            val range=com.universal.agent.core.AudioClip.parse(command)
                            if(range==null)clipNotice="Geçerli ve en fazla 2 dakikalık bir aralık yaz."
                            else clipPrompt=range
                        }
                    }
                    TaskRouting.Route.SCREEN_DIMMING -> {
                        screenDimming=com.universal.agent.core.ScreenDimming.read(this@MainActivity)
                    }
                    TaskRouting.Route.BATTERY_TEMPERATURE_REPORT -> {
                        batteryTemperatureReport=runCatching{
                            com.universal.agent.core.BatteryStatus.read(this@MainActivity,com.universal.agent.core.PhoneTask.Action.BATTERY_TEMPERATURE)
                        }.getOrDefault("Android pil sıcaklığını doğrulayamadı.")
                    }
                    TaskRouting.Route.CURRENT_KEYBOARD -> {
                        val label=com.universal.agent.core.CurrentKeyboard.read(this@MainActivity)
                        keyboardReport=if(label!=null)"Şu an seçili: "+label else "Seçili ekran klavyesi doğrulanamadı."
                    }
                    TaskRouting.Route.SCREENSHOT_QR -> {
                        if(!scanQrBusy && !scanQrPending){scanQrOutput=null;scanQrPrompt=true}
                    }
                    TaskRouting.Route.FILE_COMPARE -> {
                        if(!compareBusy && comparePending==0){
                            compareResult=null
                            closeCompare()
                            compareStep=1
                        }
                    }
                    TaskRouting.Route.INSTALLED_APP_VERSION -> {
                        val query=com.universal.agent.core.InstalledAppVersion.parse(command)
                        if(query!=null){
                            val matches=com.universal.agent.core.InstalledAppVersion.resolve(this@MainActivity,query)
                            if(matches.size==1)appVersion=com.universal.agent.core.InstalledAppVersion.read(packageManager,matches.single())
                            else appVersionNotice=if(matches.isEmpty())"Bu adla bir uygulama bulunamadı. Ana ekrandaki tam adı yaz."
                                else "Aynı adla birden fazla uygulama bulundu; hiçbirini seçmedim."
                        }
                    }
                    TaskRouting.Route.CONTACT_DRAFT -> {
                        val draft=com.universal.agent.core.ContactDraft.parse(command)
                        if(draft!=null)contactPreview=draft
                        else contactNotice="Tek isim ve tek numara yaz. Örnek: Rehber taslağı: Örnek Kişi | +12025550147"
                    }
                    TaskRouting.Route.LINK_QR, TaskRouting.Route.TEXT_QR -> if(!linkQrBusy && linkQrSaving==null) {
                        val isTextQr=com.universal.agent.core.TextQr.isRequest(command)
                        val target=if(isTextQr)null else com.universal.agent.core.LinkQr.parse(command)
                        val literal=if(isTextQr)com.universal.agent.core.TextQr.payload(command) else target?.url
                        if(literal==null)linkQrNote=if(isTextQr)"Kısa bir metin yaz. Örnek: Metni QR koda çevir: Buluşma saat 14.00"
                            else "Kimlik bilgisi içermeyen tek bir HTTPS bağlantısı yaz. Örnek: QR kod oluştur: https://example.org"
                        else{
                            linkQrBusy=true
                            linkQrScope.launch{
                                val bitmap=withContext(Dispatchers.Default){
                                    runCatching{
                                        val m=com.universal.agent.core.LinkQr.matrixForLiteral(literal)
                                        val pixels=IntArray(m.width*m.height){if(m[it%m.width,it/m.width])android.graphics.Color.BLACK else android.graphics.Color.WHITE}
                                        android.graphics.Bitmap.createBitmap(pixels,m.width,m.height,android.graphics.Bitmap.Config.ARGB_8888)
                                    }.getOrNull()
                                }
                                linkQrBusy=false
                                if(bitmap==null)linkQrNote="QR kodu hazırlanamadı." else linkQrReady=Triple(literal,target?.domain,bitmap)
                            }
                        }
                    }
                    TaskRouting.Route.LOCK_NOTICE_PRIVACY -> lockPrivacy=com.universal.agent.core.LockNoticePrivacy.parse(command)
                    TaskRouting.Route.PHOTO_TAKEN_TIME -> if(!captureBusy)capturePrompt=true
                    TaskRouting.Route.BACKUP_CHECK -> backupCheck=com.universal.agent.core.BackupCheck.parse(command)
                    TaskRouting.Route.APP_PERMISSION_HELP -> {
                        val query=com.universal.agent.core.AppPermissionHelp.parse(command)
                        if(query!=null){
                            val found=com.universal.agent.core.AppPermissionHelp.resolve(this@MainActivity,query)
                            if(found.size==1)permissionReport=com.universal.agent.core.AppPermissionHelp.read(this@MainActivity,query,found.single())
                            else permissionNotice=if(found.isEmpty())"Bu adla bir uygulama bulunamadı. Ana ekrandaki tam adı yaz."
                                else "Aynı adla birden fazla uygulama bulundu. Hiçbirinin ayarı açılmadı."
                        }
                    }
                    TaskRouting.Route.HEADPHONE_HELP -> headphoneHelp=com.universal.agent.core.HeadphoneHelp.read(this@MainActivity)
                    TaskRouting.Route.RINGER_HELP -> ringerHelp=com.universal.agent.core.RingerHelp.read(this@MainActivity)
                    TaskRouting.Route.CHARGE_HELP -> chargeHelp=com.universal.agent.core.ChargeHelp.read(this@MainActivity)
                    TaskRouting.Route.INTERNET_HELP -> internetHelp=com.universal.agent.core.InternetHelp.read(this@MainActivity)
                    TaskRouting.Route.DEVICE_STATUS -> deviceStatus=com.universal.agent.core.DeviceStatusSummary.read(this@MainActivity)
                    TaskRouting.Route.DIRECT_SETTINGS -> settingsPage = com.universal.agent.core.DirectSettingsPages.parse(command)
                    TaskRouting.Route.LOCAL_TEXT -> {
                        textOutput = com.universal.agent.core.LocalTextTools.transform(command)
                        showTextHelp = textOutput == null
                    }
                    TaskRouting.Route.PRIVATE_STOP -> privateStop = true
                    TaskRouting.Route.DEVICE -> AgentController.start(this@MainActivity, command, cloud = false)
                    TaskRouting.Route.FONT_HELP -> fontHelp = true
                    TaskRouting.Route.LOCAL_HELP -> localHelp =
                        com.universal.agent.core.OrbitTaskHelp.forCommand(command)?.guidance
                    TaskRouting.Route.TEXT_PLAN -> AgentController.start(this@MainActivity, command, cloud = false, allowTextPlan = true)
                    TaskRouting.Route.SCOPED_APP -> pendingScope = command
                    TaskRouting.Route.FORMAT_REJECTED -> rejectedList = true
                    TaskRouting.Route.UNAVAILABLE -> needsConnection = true
                }
        }
        com.universal.agent.ui.OrbitTaskScreen(settings,
            onStart = { submitOrbitCommand(it) },
            onCollectDailyRewards={useModel->AgentController.startDailyRewards(this@MainActivity,useModel)},
            onStop={AgentController.stop();LocalMcpServer.active?.stop()},onReturn={moveTaskToBack(true)},
            onSettings={page=1},onTools={page=2},onAccessibility={startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))})
    }
    @Composable private fun LegacyHome(reopenSetup: () -> Unit,initialTab:Int,onBack:()->Unit) {
        var tab by remember(initialTab) { mutableIntStateOf(initialTab) }
        SideEffect { if(tab>0) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE) else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            Column(Modifier.padding(horizontal=24.dp, vertical=20.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                TextButton(onClick=onBack){Text("‹  Orbit",style=MaterialTheme.typography.titleLarge)}
            }
            Row(Modifier.fillMaxWidth().padding(horizontal=16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Görev", "Ayarlar", "Araçlar").forEachIndexed { i, label -> FilterChip(selected = tab==i, onClick={if(i==0)onBack() else tab=i}, label={Text(label)}) }
            }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                if(tab == 1) {
                    Text("Bağlantı ve güvenlik", style=MaterialTheme.typography.titleLarge)
                    ApiSettings()
                    HorizontalDivider()
                    Button(onClick={startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))}) {Text("Android kontrol servisi")}
                    OutlinedButton(onClick={if(Build.VERSION.SDK_INT>=33) notifications.launch(Manifest.permission.POST_NOTIFICATIONS)}) { Text("Bildirim izni") }
                    OutlinedButton(onClick={folderPicker.launch(if(settings.treeUri.isNotBlank()) android.net.Uri.parse(settings.treeUri) else android.provider.DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:Documents"))}) {Text("Dosya klasörü seç (SAF)")}
                    Text("Dosya araçları yalnızca seçtiğin klasörde çalışır. Silme aracı yoktur. Uygulamayı kaldırmak yerel ayarları ve anahtarı siler; seçtiğin klasörde oluşturulan belgeler kalır.", style=MaterialTheme.typography.bodySmall)
                    OutlinedButton(onClick=reopenSetup) {Text("Kurulum kılavuzunu aç")}
                    var clearDialog by remember { mutableStateOf(false) }
                    OutlinedButton(onClick={clearDialog=true}) {Text("Anahtarı ve yerel ayarları sil")}
                    if (clearDialog) {
                        val scope = rememberCoroutineScope()
                        var clearing by remember { mutableStateOf(false) }
                        var failed by remember { mutableStateOf(false) }
                        AlertDialog(
                            onDismissRequest = { if (!clearing) clearDialog = false },
                            title = { Text("Yerel verileri sil") },
                            text = { Text(if (failed) "Bazı yerel veriler silinemedi. Tekrar dene."
                                else "API anahtarı, tercihler, yerel akışlar, çalışma geçmişi ve tekrar kayıtları silinecek.") },
                            confirmButton = {
                                TextButton(enabled = !clearing, onClick = {
                                    clearing = true
                                    AgentController.stop()
                                    LocalMcpServer.active?.stop()
                                    AgentController.endAccessSession()
                                    scope.launch {
                                        val removed = withContext(Dispatchers.IO) {
                                            val app = this@MainActivity.applicationContext
                                            runCatching {
                                                com.universal.agent.core.VerifiedPhrases.clear(app)
                                                settings.clear()
                                                com.universal.agent.storage.WorkflowStore(app).clear()
                                                com.universal.agent.storage.TaskRunStore(app).clear()
                                                com.universal.agent.storage.ReviewFeedbackStore(app).clear()
                                                RoutineFiles.reset(app)
                                                RoutineFiles.clearRecordings(app)
                                            }.isSuccess
                                        }
                                        clearing = false
                                        failed = !removed
                                        if (removed) {
                                            AgentState.clearLocalState()
                                            clearDialog = false
                                            reopenSetup()
                                        }
                                    }
                                }) { Text(if (clearing) "Siliniyor" else "Sil") }
                            },
                            dismissButton = { TextButton(enabled = !clearing, onClick = { clearDialog = false }) { Text("Vazgeç") } }
                        )
                    }
                } else {
                    Text("Yerel MCP", style=MaterialTheme.typography.titleLarge)
                    Text("Aynı telefondaki yetkilendirdiğin istemciler için. İnternete açılmaz. Oturum açıkken ekran verisine erişilebilir; dokunma ve kaydırma onaysızdır; yazma ve görüntü aktarımı onay gerektirir. Grok bu adrese doğrudan bağlanmaz.")
                    var token by remember { mutableStateOf(LocalMcpServer.active?.token.orEmpty()) }
                    var mcpConsent by remember {mutableStateOf(false)}
                    Button(onClick={if(LocalMcpServer.active==null) mcpConsent=true else {LocalMcpServer.active?.stop();token=""}}) {Text(if(LocalMcpServer.active==null) "MCP oturumu aç" else "MCP oturumunu kapat")}
                    if(mcpConsent) AlertDialog(onDismissRequest={mcpConsent=false}, title={Text("Yerel istemci erişimi")}, text={Text("MCP anahtarını verdiğin uygulama, ekran metni ve izinli klasör listesini okuyabilir. Yalnızca güvendiğin istemciye ver. Uygulama kapanınca servis oturumu cihaz belleğinde açık kalabilir; Durdur ile kapat.")}, confirmButton={TextButton(onClick={mcpConsent=false;runCatching{ LocalMcpServer().also{it.start();token=it.token} }.onFailure{AgentState.log(it.message ?: "MCP açılamadı")}}){Text("Yerel erişimi etkinleştir")}}, dismissButton={TextButton(onClick={mcpConsent=false}){Text("Vazgeç")}})
                    if(token.isNotBlank()) {
                        Text("http://127.0.0.1:8766/mcp")
                        OutlinedTextField(value=token, onValueChange={}, readOnly=true, label={Text("Oturum Bearer anahtarı")}, visualTransformation=PasswordVisualTransformation(), modifier=Modifier.fillMaxWidth())
                        OutlinedButton(onClick={getSystemService(android.content.ClipboardManager::class.java).setPrimaryClip(android.content.ClipData.newPlainText("MCP session token", token))}) {Text("Yerel istemci için anahtarı kopyala")}
                    }
                    HorizontalDivider()
                    RoutineControls()
                    HorizontalDivider()
                    Text("${ToolCatalog.all.size} gerçek araç", style=MaterialTheme.typography.titleMedium)
                    ToolCatalog.all.forEach { def -> Text(def.name + "  ·  " + def.fields.keys.joinToString(), style=MaterialTheme.typography.bodySmall) }
                    HorizontalDivider()
                    Text("Sınırlar: Gerçek zamanlı oyun, root, banka koruması aşma, gizli uygulama verileri ve yerel LLM bu sürümde yoktur. Ekran görüntüsü Android 11+ erişilebilirlik API'siyle, seçtiğin görüntü onayı kapsamında yakalanır.", style=MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
    @Composable private fun ApiSettings() {
        var providerId by remember { mutableStateOf(settings.providerId) }
        val running by AgentState.running.collectAsState()
        Text("API sağlayıcısı", style=MaterialTheme.typography.titleMedium)
        Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
            listOf("groq" to "Groq", "xai" to "xAI Grok").forEach { (id,label) ->
                FilterChip(selected=providerId==id, enabled=!running, onClick={settings.providerId=id;providerId=id;AgentState.api.value="Sağlayıcı seçildi • bağlantıyı test edin"}, label={Text(label)})
            }
        }
        Text("Groq: console.groq.com  •  xAI Grok: console.x.ai\nAnahtarlar ve modeller birbirinin yerine kullanılamaz.",style=MaterialTheme.typography.bodySmall)
        key(providerId) { ApiProviderSettings() }
    }
    @Composable private fun ApiProviderSettings() {
        val scope = rememberCoroutineScope()
        var key by remember { mutableStateOf("") }
        var hasKey by remember { mutableStateOf(runCatching {settings.readKey().isNotBlank()}.getOrDefault(false)) }
        var model by remember { mutableStateOf(settings.model) }
        var consent by remember { mutableStateOf(settings.cloudConsent) }
        var textFirst by remember { mutableStateOf(settings.groqTextFirst) }
        var billing by remember { mutableStateOf(settings.billingConfirmed) }
        var images by remember { mutableStateOf(settings.imageConsent) }
        var automaticImages by remember {mutableStateOf(settings.automaticTaskImages)}
        var busy by remember { mutableStateOf(false) }
        var models by remember { mutableStateOf<List<String>>(emptyList()) }
        val api by AgentState.api.collectAsState()
        val taskRunning by AgentState.running.collectAsState()
        Text(if(settings.providerId=="groq") "Groq / Chat Completions API" else "xAI Grok / Responses API", style=MaterialTheme.typography.titleMedium)
        if (settings.providerId == "groq") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = textFirst, enabled = !taskRunning && !busy,
                    onCheckedChange = { textFirst = it; settings.groqTextFirst = it; if (!it) AgentController.stop() },
                    modifier = Modifier.semantics { contentDescription = "Groq metin yorumlayıcısı" })
                Text("Groq metin yorumlayıcısı (Qwen 3.8 27B)")
            }
            Text("Önce telefon dener. Anlaşılmayan uygun komutların yalnızca metni onayınla Groq’a gider. Ekran ve dosyalar paylaşılmaz. En fazla 64 doğrulanmış durum sorgusunun özeti cihazda hatırlanır. Tekrarda da onay istenir.", style = MaterialTheme.typography.bodySmall)
            TextButton(enabled = !taskRunning && !busy, onClick = {
                com.universal.agent.core.VerifiedPhrases.clear(this@MainActivity)
                AgentState.api.value = "Hatırlanan sorgular silindi."
            }) { Text("Hatırlanan sorguları sil") }
        }
        OutlinedTextField(value=key, onValueChange={key=it}, label={Text(if(hasKey) "Yeni anahtar (mevcut anahtar saklı)" else "${settings.providerLabel} API anahtarı")}, visualTransformation=PasswordVisualTransformation(), keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Password), singleLine=true, modifier=Modifier.fillMaxWidth())
        OutlinedTextField(value=model, onValueChange={model=it;settings.model=it;AgentState.api.value="Model değişti • yeniden test edin"}, label={Text("Model")}, enabled=!taskRunning && !busy, singleLine=true, modifier=Modifier.fillMaxWidth())
        if(models.isNotEmpty()) {
            Text("Hesabında görünen modeller (özellik uyumu bağlantı testinde sınanır):",style=MaterialTheme.typography.bodySmall)
            models.take(25).forEach { name -> TextButton(onClick={model=name;settings.model=name;AgentState.api.value="Model seçildi • yeniden test edin"}) {Text(name)} }
        }
        Button(onClick={runCatching{settings.saveKey(key);key="";hasKey=settings.readKey().isNotBlank();AgentState.api.value="Anahtar Keystore ile kaydedildi • test edin"}.onFailure{AgentState.api.value="Anahtar kaydedilemedi"}}, enabled=key.isNotBlank() && !busy) {Text("Anahtarı güvenli kaydet")}
        if (settings.providerId == "groq") {
            var showBackups by remember { mutableStateOf(false) }
            var backupKey by remember { mutableStateOf("") }
            var backupError by remember { mutableStateOf("") }
            var backupCount by remember {
                mutableStateOf(runCatching { settings.readBackupKeys().size }.getOrNull())
            }
            OutlinedButton(enabled = !busy && !taskRunning, onClick = {
                backupCount = runCatching { settings.readBackupKeys().size }.getOrNull()
                backupKey = ""
                backupError = ""
                showBackups = true
            }) { Text("Groq yedek anahtarları (${backupCount ?: "—"}/8)") }
            if (showBackups) AlertDialog(
                onDismissRequest = { backupKey = ""; showBackups = false },
                title = { Text("Groq yedek anahtar ekle") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Anahtarlar cihazda şifrelenir. Aynı Groq organizasyonundaki anahtarlar ortak kotayı artırmaz.")
                        Text(backupCount?.let { "Kayıtlı yedek: $it/8" } ?: "Kayıtlı yedekler okunamadı.")
                        OutlinedTextField(value = backupKey, onValueChange = { backupKey = it; backupError = "" },
                            label = { Text("Yeni yedek anahtar") }, singleLine = true,
                            enabled = (backupCount ?: 8) < 8 && !taskRunning,
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            modifier = Modifier.fillMaxWidth())
                        if (backupError.isNotBlank()) Text(backupError, color = MaterialTheme.colorScheme.error)
                    }
                },
                confirmButton = {
                    TextButton(enabled = backupKey.isNotBlank() && (backupCount ?: 8) < 8 && !taskRunning, onClick = {
                        val candidate = backupKey.trim()
                        if (!candidate.startsWith("gsk_") || candidate.length <= 4 || candidate.any(Char::isWhitespace)) {
                            backupError = "Geçerli biçimde bir Groq anahtarı gir."
                        } else {
                            runCatching {
                                val existing = settings.readBackupKeys()
                                if (candidate == settings.readKey() || candidate in existing) false
                                else {
                                    settings.saveBackupKeys(existing + candidate)
                                    backupCount = settings.readBackupKeys().size
                                    true
                                }
                            }.onSuccess { added ->
                                backupError = if (added) "" else "Bu anahtar zaten kayıtlı."
                                if (added) {
                                    backupKey = ""
                                    AgentState.api.value = "Yedek anahtar şifreli kaydedildi; bağlantı henüz sınanmadı."
                                }
                            }.onFailure { backupError = "Yedek anahtar kaydedilemedi." }
                        }
                    }) { Text("Yedeği güvenli kaydet") }
                },
                dismissButton = { TextButton(onClick = { backupKey = ""; showBackups = false }) { Text("Kapat") } }
            )
        }
        Row {Checkbox(checked=consent,onCheckedChange={consent=it;settings.cloudConsent=it;if(!it)AgentController.stop()});Text("Görevlerde komut ve ekran metninin ${settings.providerLabel} servisine aktarılmasını kabul ediyorum.",Modifier.padding(top=10.dp),style=MaterialTheme.typography.bodySmall)}
        Text(if(settings.providerId=="groq") "Groq Free hesabındaki kota ve hız sınırlarını Console → Limits bölümünden kontrol et. Uygulama ücretli plana geçmez; 429 yanıtında verilen süreyi bekler; görev başına en fazla iki kez yeniden dener. Yerel sayaç gerçek kalan ücretsiz hak değildir." else "Ücretsiz bakiye doğrulanamaz. xAI Console → Billing: invoiced spending limit = $0 ve otomatik kredi yükleme kapalı olmalı. Yerel sayaç ödeme koruması değildir.",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.secondary)
        Row {Checkbox(checked=billing,onCheckedChange={billing=it;settings.billingConfirmed=it;if(!it)AgentController.stop()});Text("Seçilen sağlayıcının hesap, kota ve kullanım koşullarını kontrol ettim.",Modifier.padding(top=10.dp),style=MaterialTheme.typography.bodySmall)}
        Row {Checkbox(checked=images,onCheckedChange={images=it;settings.imageConsent=it;if(!it){automaticImages=false;AgentController.stop()}});Text("Gerekirse görüntü analizi kullan. Varsayılan olarak her yakalamada onay istenir.",Modifier.padding(top=10.dp),style=MaterialTheme.typography.bodySmall)}
        if(images) Row {Checkbox(checked=automaticImages,onCheckedChange={automaticImages=it;settings.automaticTaskImages=it;if(!it)AgentController.stop()});Text("Başlattığım yapay zekâ görevi boyunca görüntüleri ek onay almadan gönder. MCP oturumları her görüntüde onay ister.",Modifier.padding(top=10.dp),style=MaterialTheme.typography.bodySmall)}
        if(settings.providerId=="groq") Text("Normal adımlarda seçtiğin model kullanılır. Görüntü gerektiğinde hesabında varsa Qwen 3.8 görüntü modeli kullanılır; ardından seçtiğin modele dönülür. Görüntü modeli yoksa görüntü aracı sunulmaz.",style=MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            OutlinedButton(enabled=hasKey && !busy, onClick={busy=true;scope.launch{try{models=ProviderFactory.create(settings).models();if(settings.providerId=="groq" && settings.model !in models){settings.model=com.universal.agent.grok.GroqModels.recommend(models);model=settings.model};AgentState.api.value="Model listesi alındı"}catch(e:Exception){AgentState.api.value=e.message?:"Bağlantı hatası"}finally{busy=false}}}) {Text("Modelleri getir")}
            Button(enabled=hasKey && consent && billing && !busy && !taskRunning, onClick={
                busy=true;scope.launch {
                    try {
                        settings.requests++
                        val def=ToolCatalog.all.first{it.name=="get_device_info"}
                        val apiProvider=ProviderFactory.prepare(settings);model=settings.model
                        val response=apiProvider.respond(JSONArray().put(JSONObject().put("role","user").put("content","Call get_device_info. This is a tool protocol connectivity test.")),JSONArray().put(def.function()),"Return exactly one tool call.",JSONObject().put("type","function").put("name","get_device_info"))
                        val output=response.getJSONArray("output")
                        check((0 until output.length()).any{output.getJSONObject(it).optString("type")=="function_call" && output.getJSONObject(it).optString("name")=="get_device_info"}){"Model araç çağrısı üretmedi"}
                        AgentState.api.value="Bağlı • araç çağrısı doğrulandı ($model)"
                    }catch(e:Exception){AgentState.api.value=e.message?:"API testi başarısız"}finally{busy=false}
                }
            }) {Text(if(busy) "Bekleniyor…" else "Bağlantıyı test et")}
        }
        Text(api, style=MaterialTheme.typography.bodySmall)
        Text("Toplam yerel istek sayısı: ${settings.requests}. Görev başına en fazla 120 adım; bu sayaç gerçek kalan kotayı göstermez.",style=MaterialTheme.typography.bodySmall)
    }
}
