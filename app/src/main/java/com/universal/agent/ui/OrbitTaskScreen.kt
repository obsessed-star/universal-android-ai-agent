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
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.universal.agent.core.CommandCatalog
import com.universal.agent.routine.DailyGoal
import com.universal.agent.core.AgentState
import com.universal.agent.core.AgentController
import com.universal.agent.security.AgentAccessMode
import com.universal.agent.storage.SecureSettings
import com.universal.agent.storage.WorkflowRecording
import kotlinx.coroutines.launch

private fun displayGoal(goal: String): String = when (goal) {
    DailyGoal.text -> "Collect free daily rewards in Mobile Legends. Do not spend diamonds or money."
    DailyGoal.withMailRead -> "Collect free daily rewards and mark all MLBB mail as read. Do not spend diamonds or money."
    "Tüm günlük görev ödüllerini topla. Ücretsiz elmaslar dahil kazanılmış ödülleri al. Elmas harcama veya gerçek parayla satın alma." ->
        "Collect free daily rewards. Do not spend diamonds or money."
    else -> CommandCatalog.display(QuickTask.display(goal))
}

@Composable
fun OrbitTaskScreen(settings:SecureSettings,onStart:(String)->Unit,onCollectDailyRewards:(Boolean)->Unit,onStop:()->Unit,onReturn:()->Unit,onSettings:()->Unit,onTools:()->Unit,onAccessibility:()->Unit,onLocalLaunch:(String)->Boolean = { false }) {
    val running by AgentState.running.collectAsState()
    val connected by AgentState.connected.collectAsState()
    val context = androidx.compose.ui.platform.LocalContext.current
    var waitingForConnection by remember { mutableStateOf(false) }
    var pendingConnectionStart by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    fun permissionEnabled(): Boolean = android.provider.Settings.Secure.getString(context.contentResolver,
        android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty().split(':').any {
        android.content.ComponentName.unflattenFromString(it) == android.content.ComponentName(context,
            com.universal.agent.control.AgentAccessibilityService::class.java)
    }
    val status by AgentState.status.collectAsState()
    val completion by AgentState.completion.collectAsState()
    val history by AgentState.history.collectAsState()
    val workflowDraft by WorkflowRecording.draft.collectAsState()
    val goal by AgentState.lastCommand.collectAsState()
    val accessMode by AgentController.accessMode.collectAsState()
    var permissionsMenu by remember { mutableStateOf(false) }
    var approveFullAccess by remember { mutableStateOf(false) }
    var command by rememberSaveable { mutableStateOf("") }
    var rewardDialog by remember { mutableStateOf(false) }
    var help by remember { mutableStateOf(false) }
    var workflowLibrary by rememberSaveable { mutableStateOf(false) }
    var details by rememberSaveable { mutableStateOf(false) }
    var plannerDialog by remember { mutableStateOf(false) }
    val drawer=rememberDrawerState(DrawerValue.Closed)
    val scope=rememberCoroutineScope()
    fun submit(start:()->Unit) {
        if (waitingForConnection) return
        val ready = com.universal.agent.control.AgentAccessibilityService.instance != null
        AgentState.connected.value = ready
        if (ready) { start(); return }
        if (!permissionEnabled()) { help = true; return }
        waitingForConnection = true
        pendingConnectionStart = scope.launch {
            try {
                val service = kotlinx.coroutines.withTimeoutOrNull(3000L) {
                    var available: com.universal.agent.control.AgentAccessibilityService? = null
                    while (available == null && permissionEnabled()) {
                        val connection = com.universal.agent.control.AgentAccessibilityService.instance
                        if (connection != null && runCatching { connection.unlocked() && connection.agentInForeground() }.getOrDefault(false)) {
                            available = connection
                        } else kotlinx.coroutines.delay(150L)
                    }
                    available
                }
                val current = com.universal.agent.control.AgentAccessibilityService.instance
                AgentState.connected.value = current != null
                if (service != null && service === current && !AgentState.running.value) start()
                else if (current == null) help = true
                else AgentState.log("Zerage was not ready to start. Return to Zerage and try again.")
            } finally {
                waitingForConnection = false
                pendingConnectionStart = null
            }
        }
    }
    ModalNavigationDrawer(drawerState=drawer,drawerContent={
        ModalDrawerSheet(drawerContainerColor=Color(0xFF171717),modifier=Modifier.width(290.dp)) {
            Text("Zerage",Modifier.padding(24.dp),fontSize=23.sp,fontWeight=FontWeight.SemiBold)
            NavigationDrawerItem(label={Text("＋  New task")},selected=false,onClick={
                if(!running) {
                    pendingConnectionStart?.cancel()
                    command = ""
                    AgentState.clearTaskView()
                }
                scope.launch{drawer.close()}
            })
            Text("WORKSPACE",Modifier.padding(start=28.dp,top=28.dp,bottom=12.dp),fontSize=10.sp,color=Color(0xFF858585))
            NavigationDrawerItem(label={Text("Tasks")},selected=true,onClick={scope.launch{drawer.close()}})
            NavigationDrawerItem(label={Text("Workflows")},selected=false,onClick={
                scope.launch { drawer.close(); workflowLibrary = true }
            })
            NavigationDrawerItem(label={Text("Command guide")},selected=false,onClick={
                if(!running) scope.launch{drawer.close(); onStart("What can Zerage do?")}
            })
            NavigationDrawerItem(label={Text("Tools")},selected=false,onClick=onTools)
            Spacer(Modifier.weight(1f))
            NavigationDrawerItem(label={Text("Server connection")},selected=false,onClick={
                scope.launch { drawer.close(); plannerDialog=true }
            })
            NavigationDrawerItem(label={Text("Settings")},selected=false,onClick=onSettings)
            Text("Zerage · Android agent",Modifier.padding(28.dp),fontSize=11.sp,color=Color(0xFF777777))
        }
    }) {
        Column(Modifier.fillMaxSize().background(Color(0xFF1B1B1B)).safeDrawingPadding().imePadding()) {
            Row(Modifier.fillMaxWidth().height(64.dp).padding(horizontal=12.dp),verticalAlignment=Alignment.CenterVertically) {
                IconButton(onClick={scope.launch {drawer.open()}},modifier=Modifier.semantics{contentDescription="Open menu"}) {Text("☰",fontSize=21.sp,color=Color(0xFFBEBEBE))}
                Column(Modifier.weight(1f).padding(start=6.dp)) {
                    Text("Zerage",fontSize=19.sp,fontWeight=FontWeight.SemiBold)
                    Text("Android AI Agent",fontSize=10.sp,color=Color(0xFF8E8E8E))
                }
                TextButton(onClick=onSettings) {Text("Settings",color=Color(0xFFAAAAAA),fontSize=12.sp)}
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
                    TextButton(onClick = AgentController::endAccessSession) { Text("End session", color = Color(0xFFBBBBBB)) }
                }
            }
            val conversationScroll = rememberScrollState()
            LaunchedEffect(running) { if (running) conversationScroll.scrollTo(0) }
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(conversationScroll).padding(horizontal=24.dp,vertical=16.dp),verticalArrangement=Arrangement.spacedBy(20.dp)) {
                if (!running) QuickTasks { task -> submit { onStart(task) } }
                if(goal.isBlank()) {
                    Text("What would you like to do?",fontSize=30.sp,fontWeight=FontWeight.Medium,letterSpacing=(-0.8).sp)
                    Text("Type a task or try a suggestion below.",fontSize=16.sp,color=Color(0xFFBBBBBB))
                    Spacer(Modifier.height(8.dp))
                    listOf(QuickTask.BROWSER.label, QuickTask.CONNECTION_AND_STORAGE, QuickTask.SOUND.label,
                        QuickTask.DISPLAY.label, QuickTask.WIFI_SETTINGS.label, QuickTask.ACCESSIBILITY.label).forEach { title ->
                        Surface(Modifier.fillMaxWidth().clickable(enabled = !running) { submit { onStart(QuickTask.canonical(title)) } },shape=RoundedCornerShape(12.dp),color=Color(0xFF232323),border=androidx.compose.foundation.BorderStroke(1.dp,Color(0xFF343434))) {
                            Row(Modifier.padding(16.dp),verticalAlignment=Alignment.CenterVertically) {
                                Text(title,Modifier.weight(1f),fontSize=16.sp,color=Color(0xFFE4E4E4));Text("↗",color=Color(0xFFBBBBBB))
                            }
                        }
                    }
                } else {
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.End) {
                        Surface(shape=RoundedCornerShape(18.dp),color=Color(0xFF303030),modifier=Modifier.widthIn(max=340.dp)) {
                            Text(displayGoal(goal),Modifier.padding(16.dp),fontSize=14.sp,lineHeight=21.sp)
                        }
                    }
                    Row(verticalAlignment=Alignment.Top,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                        Text("⌘",fontSize=23.sp,color=Color(0xFFDDDDDD))
                        Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                            Text(if(running) "Working…" else completion?.title ?: "Android Agent",fontSize=14.sp,fontWeight=FontWeight.SemiBold)
                            if(running) LinearProgressIndicator(Modifier.fillMaxWidth(),color=Color(0xFFD4D4D4),trackColor=Color(0xFF343434))
                            Text(if (running) status else completion?.summary ?: status, modifier = Modifier.semantics {
                                if (!running) liveRegion = LiveRegionMode.Polite
                            },fontSize=17.sp,lineHeight=25.sp,color=Color(0xFFE4E4E4))
                            if(running) TextButton(onClick=onReturn,contentPadding=PaddingValues(0.dp)){Text("Return to task ↗",color=Color(0xFFD3D3D3))}
                            TextButton(onClick={details=!details},contentPadding=PaddingValues(0.dp)) {Text(if(details) "Hide details ⌃" else "Task details ⌄",fontSize=12.sp,color=Color(0xFF939393))}
                            if(details) history.take(40).forEach {Text(it,fontSize=11.sp,lineHeight=17.sp,color=Color(0xFF898989))}
                        }
                    }
                }
            }
            workflowDraft?.let { steps ->
                TextButton(onClick = { workflowLibrary = true }, modifier = Modifier.padding(horizontal = 16.dp)) {
                    Text("Recording workflow • Steps: ${steps.size}")
                }
            }
            if(!connected) TextButton(onClick={help=true},modifier=Modifier.padding(horizontal=16.dp)){Text("○ Phone control status",fontSize=12.sp,color=Color(0xFFB8B8B8))}
            OutlinedButton(onClick={submit { rewardDialog=true }},enabled=!running,
                modifier=Modifier.fillMaxWidth().padding(horizontal=16.dp).padding(bottom=8.dp)) {
                Text("Collect daily rewards")
            }
            Surface(Modifier.fillMaxWidth().padding(horizontal=16.dp),shape=RoundedCornerShape(24.dp),color=Color(0xFF272727),border=androidx.compose.foundation.BorderStroke(1.dp,Color(0xFF3B3B3B))) {
                Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(14.dp)) {
                    BasicTextField(value=command,onValueChange={if(it.length<=3000) {
                        pendingConnectionStart?.cancel()
                        command=it
                    }},enabled=!running,
                        modifier=Modifier.fillMaxWidth().heightIn(min=46.dp).semantics{contentDescription="Type a task for your phone"},
                        textStyle=LocalTextStyle.current.copy(color=Color(0xFFECECEC),fontSize=15.sp,lineHeight=22.sp),cursorBrush=SolidColor(Color.White),maxLines=5,
                        decorationBox={inner->Box {if(command.isBlank())Text("Type a task…",color=Color(0xFF858585),fontSize=15.sp);inner()}})
                    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick=onTools,contentPadding=PaddingValues(0.dp),modifier=Modifier.size(28.dp)){Text("＋",fontSize=25.sp,color=Color(0xFFAAAAAA))}
                        Spacer(Modifier.weight(1f))
                        Box(Modifier.size(40.dp).background(if(running||command.isNotBlank()) Color(0xFFECECEC) else Color(0xFF3C3C3C),CircleShape)
                            .clickable(enabled=running||command.isNotBlank(),role=Role.Button) {
                                val normalized=com.universal.agent.core.EverydayWording.rewrite(
                                    CommandCatalog.canonical(QuickTask.canonical(command))
                                )
                                if(running) onStop()
                                else if(onLocalLaunch(command)) command=""
                                else if(com.universal.agent.core.ScopedSearchCommand.parse(command)!=null) {
                                    val exact=command
                                    submit { onStart(exact) }
                                }
                                else if(com.universal.agent.core.TextQr.isRequest(normalized) ||
                                    com.universal.agent.core.PhotoPair.parse(normalized)!=null ||
                                    com.universal.agent.core.ShiftLedger.isRequest(normalized) ||
                                    com.universal.agent.core.ParcelTracking.isRequest(normalized) ||
                                    com.universal.agent.core.LocalReminder.isRequest(normalized) ||
                                    com.universal.agent.core.PhotoPrivacy.parse(normalized)!=null ||
                                    com.universal.agent.core.GroceryList.isRequest(normalized) ||
                                    com.universal.agent.core.ZipPreview.matches(normalized) ||
                                    com.universal.agent.core.CalendarInvite.matches(normalized) ||
                                    com.universal.agent.core.MapLookup.isRequest(normalized) ||
                                    com.universal.agent.core.PhotoText.matches(normalized) ||
                                    com.universal.agent.core.AudioClip.isRequest(normalized) ||
                                    com.universal.agent.core.ScreenDimming.matches(normalized) ||
                                    com.universal.agent.core.BatteryTemperatureRequest.matches(normalized) ||
                                    com.universal.agent.core.CurrentKeyboard.matches(normalized) ||
                                    com.universal.agent.core.ScreenshotQr.matches(normalized) ||
                                    com.universal.agent.core.FileCompare.matches(normalized) ||
                                    com.universal.agent.core.InstalledAppVersion.parse(normalized)!=null ||
                        com.universal.agent.core.ContactDraft.isRequest(normalized) ||
                        com.universal.agent.core.LinkQr.isRequest(normalized) ||
                        com.universal.agent.core.PhotoRotation.parse(normalized)!=null ||
                        com.universal.agent.core.DownloadFinder.parse(normalized)!=null ||
                        com.universal.agent.core.TrashGuide.parse(normalized)!=null ||
                        com.universal.agent.core.DialDraft.isRequest(normalized) ||
                        com.universal.agent.core.DailyAlarm.isRequest(normalized) ||
                        com.universal.agent.core.AppNotificationHelp.parse(normalized)!=null ||
                        com.universal.agent.core.DailyTimer.isRequest(normalized) ||
                                    com.universal.agent.core.PdfSlice.isRequest(normalized) ||
                                    com.universal.agent.core.PhotoPdf.matchesMultiple(normalized) ||
                                    com.universal.agent.core.PhotoPdf.matches(normalized) ||
                                    com.universal.agent.core.PhotoCopy.isRequest(normalized) ||
                                    com.universal.agent.core.AttachmentLimit.isRequest(normalized) ||
                                    com.universal.agent.core.ImageFacts.isRequest(normalized) ||
                                    com.universal.agent.core.TextFileReader.isRequest(normalized)){
                                    onStart(normalized)
                                } else if(com.universal.agent.core.TextFileExport.isRequest(normalized)){
                                    val input=normalized
                                    if(com.universal.agent.core.TextFileExport.parse(input)!=null)command=""
                                    onStart(input)
                                } else if(com.universal.agent.core.RandomChoice.isRequest(normalized)){
                                    onStart(normalized)
                                } else if(com.universal.agent.core.TextRedaction.isRequest(normalized)){
                                    val input=normalized
                                    if(com.universal.agent.core.TextRedaction.mask(input)!=null)command=""
                                    onStart(input)
                                } else if(com.universal.agent.core.SmsDraftCommand.isRequest(normalized) ||
                                    com.universal.agent.core.CalendarDraftCommand.isRequest(normalized) ||
                                    com.universal.agent.core.CommandCatalog.isRequest(normalized) ||
                                    com.universal.agent.core.NoteCommand.isRequest(normalized) ||
                                    com.universal.agent.core.LargePrintCommand.isRequest(normalized) ||
                                    com.universal.agent.core.SpeechCommand.isRequest(normalized)){
                                    onStart(normalized)
                                } else if(com.universal.agent.core.LocalTextTools.isRequest(normalized)){
                                    val input=normalized
                                    if(com.universal.agent.core.LocalTextTools.transform(input)!=null)command=""
                                    onStart(input)
                                } else if(com.universal.agent.core.LockNoticePrivacy.parse(normalized)!=null ||
                                    com.universal.agent.core.PhotoTakenTime.matches(normalized) ||
                                    com.universal.agent.core.BackupCheck.parse(normalized)!=null ||
                                    com.universal.agent.core.AppPermissionHelp.parse(normalized)!=null ||
                                    com.universal.agent.core.HeadphoneHelp.matches(normalized) ||
                                    com.universal.agent.core.RingerHelp.matches(normalized) ||
                                    com.universal.agent.core.ChargeHelp.matches(normalized) ||
                                    com.universal.agent.core.InternetHelp.matches(normalized) ||
                                    com.universal.agent.core.DeviceStatusSummary.matches(normalized) ||
                                    com.universal.agent.core.DirectSettingsPages.parse(normalized)!=null){
                                    onStart(normalized)
                                } else if (TaskRouting.choose(normalized, settings.plannerReady, settings.agentReady,
                                        settings.directGroqPlanner, settings.groqTextReady) in setOf(
                                        TaskRouting.Route.UNAVAILABLE, TaskRouting.Route.PRIVATE_STOP, TaskRouting.Route.FORMAT_REJECTED)) {
                                    // Report an unavailable or rejected command without requesting screen control.
                                    onStart(normalized)
                                } else submit { onStart(normalized) }
                            }
                            .semantics {contentDescription=if(running) "Stop" else "Start task"},contentAlignment=Alignment.Center) {
                            Text(if(running) "■" else "↑",fontSize=23.sp,fontWeight=FontWeight.Bold,color=if(running||command.isNotBlank())Color(0xFF161616) else Color(0xFF737373),modifier=Modifier.clearAndSetSemantics{})
                        }
                    }
                }
            }
            Text("Up to 120 steps  ·  You’re in control",Modifier.align(Alignment.CenterHorizontally).padding(vertical=10.dp),fontSize=10.sp,color=Color(0xFF737373))
        }
    }
    LaunchedEffect(connected) { if (connected) help = false }
    if(help && !connected) AlertDialog(onDismissRequest={help=false},title={Text(if(permissionEnabled()) "Phone control is disconnected" else "Enable phone control")},text={Text(if(permissionEnabled()) "Zerage is enabled in Android, but its phone control service is not connected. If it stays disconnected, open service settings and switch Zerage off and back on. Return here and start the task again." else "Turn on the Zerage accessibility service in Android settings.")},
        confirmButton={TextButton(onClick={help=false;onAccessibility()}){Text("Open service settings")}},dismissButton={TextButton(onClick={help=false}){Text("Close")}})
    if (workflowLibrary) WorkflowLibrary { workflowLibrary = false }
    if (approveFullAccess) AlertDialog(
        onDismissRequest = { approveFullAccess = false },
        title = { Text("Full Access for this session") },
        text = { Text("Zerage can take routine steps within your task without asking each time. Sensitive actions and image sharing still require separate permissions. You can change access in the menu or end the session.") },
        confirmButton = { TextButton(onClick = {
            AgentController.changeAccessMode(AgentAccessMode.FULL)
            approveFullAccess = false
        }) { Text("Allow for this session") } },
        dismissButton = { TextButton(onClick = { approveFullAccess = false }) { Text("Cancel") } }
    )
    if (plannerDialog) PlannerPairingDialog(settings, dismiss = { plannerDialog=false }) { plannerDialog=false }
    val canAssist = settings.agentReady
    if (rewardDialog) AlertDialog(
        onDismissRequest = { rewardDialog = false },
        title = { Text("Collect daily rewards") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Zerage checks for free rewards, including free diamonds. It blocks spending diamonds and making purchases. Any remaining red dot or unverified area makes the result incomplete.")
                if (canAssist) Text("Zerage checks on your phone first. If needed, it shares the task and approved screen data with ${settings.providerLabel}. This uses your quota.")
            }
        },
        confirmButton = { TextButton(onClick = {
            rewardDialog = false
            onCollectDailyRewards(canAssist)
        }) { Text("Collect rewards") } },
        dismissButton = { TextButton(onClick = { rewardDialog = false }) { Text("Cancel") } }
    )
}
