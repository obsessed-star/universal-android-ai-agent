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
import androidx.compose.ui.Modifier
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
import com.universal.agent.storage.SecureSettings
import com.universal.agent.tools.ToolCatalog
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

class MainActivity : ComponentActivity() {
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
                0 -> Text("Android 11 ve üzeri. Root, Termux veya bilgisayar bağlantısı gerekmez. Yerel denemeyle ayarları açabilir; Grok ile daha genel görevler deneyebilirsin.")
                1 -> Text("Görev yalnızca sen başlatınca çalışır. Erişilebilirlik servisi ekran öğelerini okur ve telefonu kontrol eder. Yapay zekâ görevlerinde ekran metni seçtiğin sağlayıcıya (Groq veya xAI) gider. Oyun menüleri gerektiğinde cihazda OCR ile okunur; görüntü dosyası bu okuma için gönderilmez. Buluta görüntü aktarımı isteğe bağlıdır. Her görüntüde onay verebilir veya ayarlardan başlattığın görev boyunca görüntü kullanımına izin verebilirsin. Ana ekrandaki erişim modu, dokunma ve kaydırma gibi eylemlerin onay gereksinimini belirler. Bilinen Ayarlar arama alanları dışında metin yazma, dosya değişikliği ayrıca onaylanır. Her zaman durdurabilirsin.")
                2 -> {
                    Text("Android ayarlarında Orbit servisini kendin etkinleştir. Dışarıdan yüklenen uygulamalarda Android 'kısıtlanmış ayarlar' uyarısı gösterebilir; yalnızca uygulamaya güveniyorsan sistemin sunduğu izin akışını kullan.")
                    Button(onClick = { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }) { Text("Erişilebilirlik ayarlarını aç") }
                    Button(onClick = { if(Build.VERSION.SDK_INT >= 33) notifications.launch(Manifest.permission.POST_NOTIFICATIONS) }) { Text("Durdurma bildirimi izni") }
                    val connected by AgentState.connected.collectAsState()
                    Text(if(connected) "● Servis bağlı" else "○ Servis henüz bağlı değil")
                }
                3 -> ApiSettings()
                4 -> Text("Ana ekrandaki 'Yerel kontrol' kipinde 'Telefonun ayarlarını aç' komutuyla başlayabilirsin. Bu deneme API anahtarı veya internet istemez. Grok için ayarlarda anahtarını kaydet ve bağlantı testini çalıştır.")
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
        com.universal.agent.ui.OrbitTaskScreen(settings,
            onStart={command,cloud->AgentController.start(this@MainActivity,command,cloud)},
            onCollectDailyRewards={AgentController.startDailyRewards(this@MainActivity)},
            onStop={AgentController.stop();LocalMcpServer.active?.stop()},onReturn={moveTaskToBack(true)},
            onSettings={page=1},onTools={page=2},onAccessibility={startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))})
    }
    @Composable private fun LegacyHome(reopenSetup: () -> Unit,initialTab:Int,onBack:()->Unit) {
        var tab by remember(initialTab) { mutableIntStateOf(initialTab) }
        SideEffect { if(tab>0) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE) else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
        val running by AgentState.running.collectAsState()
        val connected by AgentState.connected.collectAsState()
        val status by AgentState.status.collectAsState()
        val history by AgentState.history.collectAsState()
        val api by AgentState.api.collectAsState()
        val mcp by AgentState.mcp.collectAsState()
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            Column(Modifier.padding(horizontal=24.dp, vertical=20.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                TextButton(onClick=onBack){Text("‹  Orbit",style=MaterialTheme.typography.titleLarge)}
            }
            Row(Modifier.fillMaxWidth().padding(horizontal=16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Görev", "Ayarlar", "Araçlar").forEachIndexed { i, label -> FilterChip(selected = tab==i, onClick={if(i==0)onBack() else tab=i}, label={Text(label)}) }
            }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                if(tab == 0) {
                    Card {
                        Column(Modifier.padding(18.dp), verticalArrangement=Arrangement.spacedBy(10.dp)) {
                            Text(if(connected) "● Android kontrolü bağlı" else "○ Erişilebilirlik servisi kapalı", color = MaterialTheme.colorScheme.primary)
                            Text("${settings.providerLabel}: $api", style=MaterialTheme.typography.bodySmall)
                            Text("MCP: $mcp", style=MaterialTheme.typography.bodySmall)
                        }
                    }
                    var command by remember { mutableStateOf("Telefonun ayarlarını aç.") }
                    var cloud by remember { mutableStateOf(settings.taskUsesCloud) }
                    var confirmCloud by remember { mutableStateOf(false) }
                    var controlHelp by remember { mutableStateOf(false) }
                    Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                        FilterChip(selected=!cloud, onClick={cloud=false;settings.taskUsesCloud=false}, label={Text("Yerel kontrol")})
                        FilterChip(selected=cloud, onClick={cloud=true;settings.taskUsesCloud=true}, label={Text("${settings.providerLabel} ajanı")})
                    }
                    OutlinedTextField(value=command, onValueChange={if(it.length<=3000) command=it}, label={Text("Telefonun için bir görev yaz")}, minLines=3, modifier=Modifier.fillMaxWidth(), enabled=!running)
                    Text(if(cloud) "Genel görev • Ekranı okuyarak adım adım ilerler." else "Yerel deneme yalnızca ayar ekranlarını açar; ayar değiştirmez. Diğer görevler için Groq ajanını seç.", style=MaterialTheme.typography.bodySmall, color=MaterialTheme.colorScheme.secondary)
                    Row(horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                        Button(onClick={
                            val ready = AgentAccessibilityService.instance != null
                            AgentState.connected.value = ready
                            if(!ready) controlHelp=true else if(cloud && com.universal.agent.core.LocalTaskPlanner.section(command)==null) confirmCloud=true else AgentController.start(this@MainActivity, command, false)
                        }, enabled=!running && command.isNotBlank()) { Text("Görevi başlat") }
                        OutlinedButton(onClick={AgentController.stop(); LocalMcpServer.active?.stop()}, enabled=running || LocalMcpServer.active!=null) { Text("Durdur") }
                    }
                    if(running) Text("Bir görev çalışıyor. Yeni görev için önce Durdur'a dokun.",style=MaterialTheme.typography.bodySmall)
                    if(running) TextButton(onClick={moveTaskToBack(true)}) { Text("Göreve dön") }
                    if(command.isBlank()) Text("Başlatmak için bir görev yaz.",style=MaterialTheme.typography.bodySmall)
                    if(!connected) TextButton(onClick={controlHelp=true}) { Text("Telefon kontrolünü nasıl açarım?") }
                    if(controlHelp) AlertDialog(onDismissRequest={controlHelp=false},title={Text("Android kontrolü gerekli")},text={Text("Erişilebilirlik hizmeti telefona bağlı değil. Android ayarlarında Orbit • Telefon kontrolü hizmetini aç. 'Bu hizmet hatalı çalışıyor' yazıyorsa kapatıp yeniden aç. Uygulamanın Pil / arka plan çalışma ayarını da kontrol et; bazı telefonlar uygulama kapatıldığında servisi durdurabilir. İzni sistem ekranında kendin onaylamalısın.")},confirmButton={TextButton(onClick={controlHelp=false;startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))}){Text("Hizmet ayarlarını aç")}},dismissButton={TextButton(onClick={controlHelp=false}){Text("Kapat")}})
                    if(confirmCloud) AlertDialog(onDismissRequest={confirmCloud=false}, title={Text("${settings.providerLabel} görevini başlat")}, text={Text("Bu görevde görünen ekran metinleri ve komutun ${settings.providerLabel} API'ye gönderilir. Kişisel içerik bulunan uygulamaları önce kapat. Ücretsiz hak uygulamadan ölçülemez; istekler hesabının koşullarına tabidir. En fazla 120 adım ve 20 dakika. Dokunma ve kaydırma ayrıca onay istemez. Metin/dosya yazma ayrıca onaylanır. Görüntüler, ayarlarda seçtiğin görüntü onayı kapsamına göre gönderilir.")}, confirmButton={TextButton(onClick={confirmCloud=false; AgentController.start(this@MainActivity, command, true)}){Text("Bu görevi onayla")}}, dismissButton={TextButton(onClick={confirmCloud=false}){Text("Vazgeç")}})
                    Card(colors=CardDefaults.cardColors(containerColor=Color(0xFF20352F))) { Text(status, Modifier.padding(18.dp), style=MaterialTheme.typography.bodyLarge) }
                    Text("İşlem geçmişi", style=MaterialTheme.typography.titleMedium)
                    if(history.isEmpty()) Text("Henüz görev yok. İlk yerel denemeni başlat.", color=MaterialTheme.colorScheme.secondary)
                    history.take(40).forEach { Text(it, style=MaterialTheme.typography.bodySmall) }
                } else if(tab == 1) {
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
                    if(clearDialog) AlertDialog(onDismissRequest={clearDialog=false}, title={Text("Yerel verileri sil")}, text={Text("API anahtarı ve tercihler silinecek. Klasördeki dosyalar silinmez.")}, confirmButton={TextButton(onClick={AgentController.stop();LocalMcpServer.active?.stop(); settings.clear(); AgentState.clearLocalState(); clearDialog=false;reopenSetup()}){Text("Sil")}}, dismissButton={TextButton(onClick={clearDialog=false}){Text("Vazgeç")}})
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
        var billing by remember { mutableStateOf(settings.billingConfirmed) }
        var images by remember { mutableStateOf(settings.imageConsent) }
        var automaticImages by remember {mutableStateOf(settings.automaticTaskImages)}
        var busy by remember { mutableStateOf(false) }
        var models by remember { mutableStateOf<List<String>>(emptyList()) }
        val api by AgentState.api.collectAsState()
        val taskRunning by AgentState.running.collectAsState()
        Text(if(settings.providerId=="groq") "Groq / Chat Completions API" else "xAI Grok / Responses API", style=MaterialTheme.typography.titleMedium)
        OutlinedTextField(value=key, onValueChange={key=it}, label={Text(if(hasKey) "Yeni anahtar (mevcut anahtar saklı)" else "${settings.providerLabel} API anahtarı")}, visualTransformation=PasswordVisualTransformation(), keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Password), singleLine=true, modifier=Modifier.fillMaxWidth())
        OutlinedTextField(value=model, onValueChange={model=it;settings.model=it;AgentState.api.value="Model değişti • yeniden test edin"}, label={Text("Model")}, enabled=!taskRunning && !busy, singleLine=true, modifier=Modifier.fillMaxWidth())
        if(models.isNotEmpty()) {
            Text("Hesabında görünen modeller (özellik uyumu bağlantı testinde sınanır):",style=MaterialTheme.typography.bodySmall)
            models.take(25).forEach { name -> TextButton(onClick={model=name;settings.model=name;AgentState.api.value="Model seçildi • yeniden test edin"}) {Text(name)} }
        }
        Button(onClick={runCatching{settings.saveKey(key);key="";hasKey=settings.readKey().isNotBlank();AgentState.api.value="Anahtar Keystore ile kaydedildi • test edin"}.onFailure{AgentState.api.value="Anahtar kaydedilemedi"}}, enabled=key.isNotBlank() && !busy) {Text("Anahtarı güvenli kaydet")}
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
