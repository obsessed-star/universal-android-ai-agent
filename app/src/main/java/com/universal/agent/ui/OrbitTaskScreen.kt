package com.universal.agent.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.universal.agent.core.AgentState
import com.universal.agent.core.AgentController
import com.universal.agent.core.LocalTaskPlanner
import com.universal.agent.security.AgentAccessMode
import com.universal.agent.storage.SecureSettings
import com.universal.agent.storage.WorkflowRecording
import kotlinx.coroutines.launch

@Composable
fun OrbitTaskScreen(settings:SecureSettings,onStart:(String,Boolean,String?)->Unit,onCollectDailyRewards:(Boolean)->Unit,onStop:()->Unit,onReturn:()->Unit,onSettings:()->Unit,onTools:()->Unit,onAccessibility:()->Unit) {
    val running by AgentState.running.collectAsState()
    val connected by AgentState.connected.collectAsState()
    val status by AgentState.status.collectAsState()
    val history by AgentState.history.collectAsState()
    val workflowDraft by WorkflowRecording.draft.collectAsState()
    val goal by AgentState.lastCommand.collectAsState()
    val accessMode by AgentController.accessMode.collectAsState()
    var permissionsMenu by remember { mutableStateOf(false) }
    var approveFullAccess by remember { mutableStateOf(false) }
    var command by rememberSaveable { mutableStateOf("") }
    var cloud by rememberSaveable { mutableStateOf(settings.taskUsesCloud) }
    var pendingScopedCommand by remember { mutableStateOf<String?>(null) }
    var rewardDialog by remember { mutableStateOf(false) }
    var help by remember { mutableStateOf(false) }
    var workflowLibrary by rememberSaveable { mutableStateOf(false) }
    var details by rememberSaveable { mutableStateOf(false) }
    var modelMenu by remember { mutableStateOf(false) }
    var plannerDialog by remember { mutableStateOf(false) }
    var plannerPaired by remember { mutableStateOf(settings.plannerSite.isNotBlank()) }
    val drawer=rememberDrawerState(DrawerValue.Closed)
    val scope=rememberCoroutineScope()
    fun submit(start:()->Unit) {
        val ready=com.universal.agent.control.AgentAccessibilityService.instance!=null
        AgentState.connected.value=ready
        if(!ready) help=true else start()
    }
    ModalNavigationDrawer(drawerState=drawer,drawerContent={
        ModalDrawerSheet(drawerContainerColor=Color(0xFF171717),modifier=Modifier.width(290.dp)) {
            Text("Orbit",Modifier.padding(24.dp),fontSize=23.sp,fontWeight=FontWeight.SemiBold)
            NavigationDrawerItem(label={Text("＋  Yeni görev")},selected=false,onClick={
                if(!running) {command="";AgentState.lastCommand.value="";AgentState.history.value=emptyList();AgentState.persist()}
                scope.launch{drawer.close()}
            })
            Text("ÇALIŞMA ALANI",Modifier.padding(start=28.dp,top=28.dp,bottom=12.dp),fontSize=10.sp,color=Color(0xFF858585))
            NavigationDrawerItem(label={Text("Görevler")},selected=true,onClick={scope.launch{drawer.close()}})
            NavigationDrawerItem(label={Text("İş akışları")},selected=false,onClick={
                scope.launch { drawer.close(); workflowLibrary = true }
            })
            NavigationDrawerItem(label={Text("Araçlar")},selected=false,onClick=onTools)
            Spacer(Modifier.weight(1f))
            NavigationDrawerItem(label={Text("Ayarlar")},selected=false,onClick=onSettings)
            Text("Orbit · Android ajanı",Modifier.padding(28.dp),fontSize=11.sp,color=Color(0xFF777777))
        }
    }) {
        Column(Modifier.fillMaxSize().background(Color(0xFF1B1B1B)).safeDrawingPadding().imePadding()) {
            Row(Modifier.fillMaxWidth().height(64.dp).padding(horizontal=12.dp),verticalAlignment=Alignment.CenterVertically) {
                IconButton(onClick={scope.launch {drawer.open()}},modifier=Modifier.semantics{contentDescription="Menüyü aç"}) {Text("☰",fontSize=21.sp,color=Color(0xFFBEBEBE))}
                Column(Modifier.weight(1f).padding(start=6.dp)) {
                    Text("Orbit",fontSize=19.sp,fontWeight=FontWeight.SemiBold)
                    Text("Android AI Agent",fontSize=10.sp,color=Color(0xFF8E8E8E))
                }
                TextButton(onClick=onSettings) {Text("Ayarlar",color=Color(0xFFAAAAAA),fontSize=12.sp)}
            }
            HorizontalDivider(color=Color(0xFF292929),thickness=0.5.dp)
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) {
                    TextButton(onClick = { permissionsMenu = true }) {
                        Text("${accessMode.label} ⌄", color = Color(0xFFDDDDDD))
                    }
                    DropdownMenu(expanded = permissionsMenu, onDismissRequest = { permissionsMenu = false }) {
                        AgentAccessMode.entries.forEach { mode ->
                            DropdownMenuItem(text = { Text(mode.label) }, onClick = {
                                permissionsMenu = false
                                if (mode == AgentAccessMode.FULL && accessMode != mode) approveFullAccess = true
                                else AgentController.changeAccessMode(mode)
                            })
                        }
                    }
                }
                if (accessMode != AgentAccessMode.DEFAULT || running) {
                    TextButton(onClick = AgentController::endAccessSession) { Text("Oturumu bitir", color = Color(0xFFBBBBBB)) }
                }
            }
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal=24.dp,vertical=24.dp),verticalArrangement=Arrangement.spacedBy(20.dp)) {
                if(goal.isBlank()) {
                    Spacer(Modifier.height(38.dp))
                    Text("Neler yapalım?",fontSize=30.sp,fontWeight=FontWeight.Medium,letterSpacing=(-0.8).sp)
                    Text("Tek bir iş yaz veya en fazla üç işi “sonra” ile bağla.",fontSize=16.sp,color=Color(0xFFBBBBBB))
                    Spacer(Modifier.height(8.dp))
                    listOf("Chrome'u aç", "Wi-Fi açık mı, sonra boş alanı göster", "Ses ayarlarını aç",
                        "Ekran ayarlarını aç", "Wi-Fi ayarlarını aç", "Erişilebilirlik ayarlarını aç").forEach { title ->
                        Surface(Modifier.fillMaxWidth().clickable(enabled = !running) { submit { onStart(title, false, null) } },shape=RoundedCornerShape(12.dp),color=Color(0xFF232323),border=androidx.compose.foundation.BorderStroke(1.dp,Color(0xFF343434))) {
                            Row(Modifier.padding(16.dp),verticalAlignment=Alignment.CenterVertically) {
                                Text(title,Modifier.weight(1f),fontSize=16.sp,color=Color(0xFFE4E4E4));Text("↗",color=Color(0xFFBBBBBB))
                            }
                        }
                    }
                } else {
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.End) {
                        Surface(shape=RoundedCornerShape(18.dp),color=Color(0xFF303030),modifier=Modifier.widthIn(max=340.dp)) {
                            Text(goal,Modifier.padding(16.dp),fontSize=14.sp,lineHeight=21.sp)
                        }
                    }
                    Row(verticalAlignment=Alignment.Top,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                        Text("⌘",fontSize=23.sp,color=Color(0xFFDDDDDD))
                        Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                            Text(if(running) "Çalışıyorum" else "Android Agent",fontSize=14.sp,fontWeight=FontWeight.SemiBold)
                            if(running) LinearProgressIndicator(Modifier.fillMaxWidth(),color=Color(0xFFD4D4D4),trackColor=Color(0xFF343434))
                            Text(status,fontSize=17.sp,lineHeight=25.sp,color=Color(0xFFE4E4E4))
                            if(running) TextButton(onClick=onReturn,contentPadding=PaddingValues(0.dp)){Text("Göreve dön ↗",color=Color(0xFFD3D3D3))}
                            TextButton(onClick={details=!details},contentPadding=PaddingValues(0.dp)) {Text(if(details) "Ayrıntıları gizle ⌃" else "Çalışma ayrıntıları ⌄",fontSize=12.sp,color=Color(0xFF939393))}
                            if(details) history.take(40).forEach {Text(it,fontSize=11.sp,lineHeight=17.sp,color=Color(0xFF898989))}
                        }
                    }
                }
            }
            workflowDraft?.let { steps ->
                TextButton(onClick = { workflowLibrary = true }, modifier = Modifier.padding(horizontal = 16.dp)) {
                    Text("Akış kaydı açık • ${steps.size} adım")
                }
            }
            if(!connected) TextButton(onClick={help=true},modifier=Modifier.padding(horizontal=16.dp)){Text("○ Telefon kontrolünü etkinleştir",fontSize=12.sp,color=Color(0xFFB8B8B8))}
            OutlinedButton(onClick={submit { rewardDialog=true }},enabled=!running,
                modifier=Modifier.fillMaxWidth().padding(horizontal=16.dp).padding(bottom=8.dp)) {
                Text("Günlük ödülleri topla")
            }
            Surface(Modifier.fillMaxWidth().padding(horizontal=16.dp),shape=RoundedCornerShape(24.dp),color=Color(0xFF272727),border=androidx.compose.foundation.BorderStroke(1.dp,Color(0xFF3B3B3B))) {
                Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(14.dp)) {
                    BasicTextField(value=command,onValueChange={if(it.length<=3000)command=it},enabled=!running,
                        modifier=Modifier.fillMaxWidth().heightIn(min=46.dp).semantics{contentDescription="Telefonun için bir görev yaz"},
                        textStyle=LocalTextStyle.current.copy(color=Color(0xFFECECEC),fontSize=15.sp,lineHeight=22.sp),cursorBrush=SolidColor(Color.White),maxLines=5,
                        decorationBox={inner->Box {if(command.isBlank())Text("Bir görev yaz…",color=Color(0xFF858585),fontSize=15.sp);inner()}})
                    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick=onTools,contentPadding=PaddingValues(0.dp),modifier=Modifier.size(28.dp)){Text("＋",fontSize=25.sp,color=Color(0xFFAAAAAA))}
                        Box(Modifier.weight(1f)) {
                            TextButton(onClick={modelMenu=true},enabled=!running,contentPadding=PaddingValues(horizontal=8.dp,vertical=0.dp)) {
                                Text(if(cloud) "${settings.providerLabel} · ${settings.model.substringAfter('/')} ⌄" else if (plannerPaired) "Hafif + sunucu ⌄" else "Hafif mod ⌄",fontSize=14.sp,color=Color(0xFFDADADA),maxLines=1,overflow=TextOverflow.Ellipsis)
                            }
                            DropdownMenu(expanded=modelMenu,onDismissRequest={modelMenu=false}) {
                                DropdownMenuItem(text={Text("${settings.providerLabel} ajanı")},onClick={cloud=true;settings.taskUsesCloud=true;modelMenu=false})
                                DropdownMenuItem(text={Text("Hafif mod")},onClick={cloud=false;settings.taskUsesCloud=false;modelMenu=false})
                                DropdownMenuItem(text={Text("Komut sunucusu")},onClick={modelMenu=false;plannerDialog=true})
                            }
                        }
                        Box(Modifier.size(40.dp).background(if(running||command.isNotBlank()) Color(0xFFECECEC) else Color(0xFF3C3C3C),CircleShape)
                            .clickable(enabled=running||command.isNotBlank(),role=Role.Button) {
                                if(running) onStop() else {
                                    val submittedCommand=command
                                    val submittedCloud=cloud && !LocalTaskPlanner.supports(submittedCommand)
                                    submit {
                                        if (submittedCloud) pendingScopedCommand = submittedCommand
                                        else onStart(submittedCommand, false, null)
                                    }
                                }
                            }
                            .semantics {contentDescription=if(running) "Durdur" else "Görevi başlat"},contentAlignment=Alignment.Center) {
                            Text(if(running) "■" else "↑",fontSize=23.sp,fontWeight=FontWeight.Bold,color=if(running||command.isNotBlank())Color(0xFF161616) else Color(0xFF737373),modifier=Modifier.clearAndSetSemantics{})
                        }
                    }
                }
            }
            Text("120 adım  ·  Kontrol sende",Modifier.align(Alignment.CenterHorizontally).padding(vertical=10.dp),fontSize=10.sp,color=Color(0xFF737373))
        }
    }
    if(help) AlertDialog(onDismissRequest={help=false},title={Text("Android kontrolü gerekli")},text={Text("Erişilebilirlik hizmetini sistem ayarlarında aç. Hizmet hatalı çalışıyorsa kapatıp yeniden aç.")},
        confirmButton={TextButton(onClick={help=false;onAccessibility()}){Text("Hizmet ayarlarını aç")}},dismissButton={TextButton(onClick={help=false}){Text("Kapat")}})
    if (workflowLibrary) WorkflowLibrary { workflowLibrary = false }
    if (approveFullAccess) AlertDialog(
        onDismissRequest = { approveFullAccess = false },
        title = { Text("Bu oturum için Full Access") },
        text = { Text("Orbit, başlattığın görevin kapsamındaki olağan adımları tek tek sormadan uygulayabilir. Hassas işlemler ve görüntü aktarımı kendi izinlerine tabidir. İzni menüden iptal edebilir veya oturumu bitirebilirsin.") },
        confirmButton = { TextButton(onClick = {
            AgentController.changeAccessMode(AgentAccessMode.FULL)
            approveFullAccess = false
        }) { Text("Bu oturumda izin ver") } },
        dismissButton = { TextButton(onClick = { approveFullAccess = false }) { Text("Vazgeç") } }
    )
    if (plannerDialog) PlannerPairingDialog(settings, dismiss = {plannerDialog=false}) {
        plannerPaired=settings.plannerSite.isNotBlank()
        cloud=false
        settings.taskUsesCloud=false
        plannerDialog=false
    }
    pendingScopedCommand?.let { task ->
        CloudTaskApproval(settings.providerLabel, task, dismiss = { pendingScopedCommand = null }) { pkg ->
            pendingScopedCommand = null
            onStart(task, true, pkg)
        }
    }
    if (rewardDialog) AlertDialog(
        onDismissRequest = { rewardDialog = false },
        title = { Text("Günlük ödülleri topla") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Orbit ücretsiz ödülleri kontrol eder ve ücretsiz elmasları alabilir. Elmas harcama ve para ödemesi engellenir. Kırmızı nokta veya doğrulanmamış alan kalırsa sonuç eksik bildirilir.")
                if (settings.cloudConsent && settings.billingConfirmed) TextButton(onClick = {
                    rewardDialog = false
                    onCollectDailyRewards(true)
                }) { Text("Gerekirse ${settings.providerLabel} kullanarak başlat") }
            }
        },
        confirmButton = { TextButton(onClick = {
            rewardDialog = false
            onCollectDailyRewards(false)
        }) { Text("Yerelde başlat") } },
        dismissButton = { TextButton(onClick = { rewardDialog = false }) { Text("Vazgeç") } }
    )
}
