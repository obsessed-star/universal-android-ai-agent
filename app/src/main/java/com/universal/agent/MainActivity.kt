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
    private data class PendingAppConsent(
        val command: String,
        val authorization: com.universal.agent.security.ActionAuthorization,
        val providerId: String,
        val providerLabel: String,
        val model: String,
        val appHint: com.universal.agent.core.GroqAppHint? = null,
        val binding: com.universal.agent.core.CloudTaskBinding? = null
    )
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
                settings.treeUri = it.toString(); AgentState.log("Folder access saved")
            } catch (_: Exception) { AgentState.log("Could not save folder access") }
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
        val p = com.universal.agent.ui.ZeragePalette
        SideEffect {
            val stone = android.graphics.Color.parseColor("#F5F2EB")
            window.statusBarColor = stone
            window.navigationBarColor = stone
            androidx.core.view.WindowCompat.getInsetsController(window, window.decorView).apply {
                isAppearanceLightStatusBars = true
                isAppearanceLightNavigationBars = true
            }
        }
        val colors = lightColorScheme(
            primary = p.PrimaryActionBg,
            onPrimary = p.PrimaryActionFg,
            secondary = p.TextSecondary,
            onSecondary = p.BgSurface,
            secondaryContainer = p.BgRaised,
            onSecondaryContainer = p.TextPrimary,
            tertiary = p.AccentAmber,
            onTertiary = p.BgSurface,
            background = p.BgPage,
            onBackground = p.TextPrimary,
            surface = p.BgSurface,
            onSurface = p.TextPrimary,
            surfaceVariant = p.BgRaised,
            onSurfaceVariant = p.TextSecondary,
            surfaceContainerLowest = p.BgSurface,
            surfaceContainerLow = p.BgPage,
            surfaceContainer = p.BgDeep,
            surfaceContainerHigh = p.BgRaised,
            surfaceContainerHighest = Color(0xFFE0DAD0),
            outline = p.BorderSubtle,
            outlineVariant = p.BorderHairline,
            error = p.SemanticErr,
            onError = p.BgSurface
        )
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
        val titles = listOf("A new way to use your phone", "You’re in control", "Enable Android controls", "Connect an AI provider", "Ready for your first task")
        Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            Text("UNIVERSAL  /  AGENT", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
            Text("Zerage", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
            Text("Control your phone with AI.", color = MaterialTheme.colorScheme.secondary)
            LinearProgressIndicator(progress = { (step+1)/5f }, modifier = Modifier.fillMaxWidth())
            Text("${step+1} / 5  •  ${titles[step]}", style = MaterialTheme.typography.titleLarge)
            when(step) {
                0 -> Text("On Android 11 or later, you can open settings, apps and Chrome without installing an AI model. You can combine up to three supported steps in one request.")
                1 -> Text("Zerage only runs tasks you start. Its accessibility service reads on-screen controls and operates your phone. For cloud tasks, Zerage can send your request and separately approved app screen data to the provider shown in the approval. When needed, Zerage reads game menus on your phone using OCR. This does not upload the image. Cloud image sharing is optional. You can approve each image or allow images for the task you start. The access mode on the home screen determines when taps and swipes need approval. File changes and typing outside recognized Settings search boxes require separate approval. You can stop at any time.")
                2 -> {
                    Text("Turn on the Zerage accessibility service in Android settings. On Android 13+ (including Xiaomi HyperOS, Samsung, and Pixel), sideloaded APKs show a \"Restricted settings\" block: first tap Open App Info, enable \"Allow restricted settings\" (in the top-right ⋮ menu or at the bottom of App Info on Xiaomi/HyperOS), then return and turn on Zerage in Accessibility settings.")
                    Button(onClick = { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }) { Text("Open accessibility settings") }
                    OutlinedButton(onClick = {
                        runCatching {
                            startActivity(
                                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.fromParts("package", packageName, null))
                            )
                        }
                    }) { Text("Open App Info (Restricted settings)") }
                    Button(onClick = { if(Build.VERSION.SDK_INT >= 33) notifications.launch(Manifest.permission.POST_NOTIFICATIONS) }) { Text("Allow stop notifications") }
                    val connected by AgentState.connected.collectAsState()
                    Text(if(connected) "● Service connected" else "○ Service not connected")
                }
                3 -> ApiSettings()
                4 -> Text("Try “Open settings”. Zerage can do this offline. For tasks that need AI, choose an AI provider in Settings.")
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if(step > 0) OutlinedButton(onClick = { step-- }) { Text("Back") }
                Button(onClick = { if(step < 4) step++ else done() }) { Text(if(step == 4) "Get started" else "Continue") }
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
        val inAppApproval by com.universal.agent.security.ApprovalGate.foregroundApproval.collectAsState()
        inAppApproval?.let { request ->
            AlertDialog(onDismissRequest = { request.answer(false) },
                title = { Text(request.title) },
                text = { Text(request.summary, Modifier.heightIn(max=320.dp).verticalScroll(rememberScrollState())) },
                confirmButton = { TextButton(onClick = {request.answer(true)}) { Text("Approve action") } },
                dismissButton = { TextButton(onClick = {request.answer(false)}) { Text("Cancel") } })
        }
        var pendingScope by remember { mutableStateOf<PendingAppConsent?>(null) }
        var pendingGroqFallback by remember {
            mutableStateOf<PendingAppConsent?>(null)
        }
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
            AlertDialog(onDismissRequest={closeSpeech()},title={Text("Read aloud")},
                text={
                    Column {
                        speechNoteTitle?.let { Text(it) }
                        if(speechResult) Text(text)
                        Text(state?.label ?: if(speechNoteTitle!=null) "Tap Read aloud to hear this note. People nearby may hear it too."
                            else if(speechResult) "You can have this result read aloud. People nearby may hear it too."
                            else "Zerage reads only the text after the colon. People nearby may hear it. The text stays on your phone.")
                    }
                },
                confirmButton={
                    if(state==null)TextButton(onClick={speechPlayer.speak(text){speechState=it}}){Text("Read aloud")}
                    else TextButton(onClick={closeSpeech()}){
                        Text(if(state==com.universal.agent.core.LocalSpeechPlayer.State.PLAYING ||
                            state==com.universal.agent.core.LocalSpeechPlayer.State.LOADING) "Stop" else "Close")
                    }
                },
                dismissButton={if(state==null)TextButton(onClick={closeSpeech()}){Text("Cancel")}}
            )
        }
        if(speechHelp)AlertDialog(onDismissRequest={speechHelp=false},title={Text("Enter text to read aloud")},
            text={Text("Try “Read aloud: It’s sunny today.”")},
            confirmButton={TextButton(onClick={speechHelp=false}){Text("Edit request")}})
        if(resultHelp)AlertDialog(onDismissRequest={resultHelp=false},title={Text("Could not calculate a result to read aloud")},
            text={Text("Enter a unit conversion, date calculation or shopping calculation.")},
            confirmButton={TextButton(onClick={resultHelp=false}){Text("Edit request")}})
        var exportDraft by remember { mutableStateOf<com.universal.agent.core.TextFileExport.Draft?>(null) }
        var pendingExport by remember { mutableStateOf<com.universal.agent.core.TextFileExport.Draft?>(null) }
        var exportWriting by remember { mutableStateOf(false) }
        var exportHelp by remember { mutableStateOf(false) }
        var exportMessage by remember { mutableStateOf<String?>(null) }
        val exportScope=rememberCoroutineScope()
        val documentCreator=androidx.activity.compose.rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")){uri->
            val draft=pendingExport
            pendingExport=null
            if(uri==null)exportMessage="Save canceled."
            else if(draft==null || uri.scheme!="content" || uri.authority.isNullOrEmpty())
                exportMessage="Could not verify the draft or permission. No text was written. An empty file may remain in the selected folder."
            else {
                exportWriting=true
                exportScope.launch {
                    val ok=withContext(Dispatchers.IO){
                        com.universal.agent.core.TextFileExport.write(draft){contentResolver.openOutputStream(uri,"wt")}
                    }
                    exportMessage=if(ok)"Text file saved to the selected folder."
                        else "Could not save the text. An empty or incomplete file may remain in the selected folder."
                    exportWriting=false
                }
            }
        }
        exportDraft?.let { draft ->
            AlertDialog(onDismissRequest={exportDraft=null},title={Text("Save text as a file")},
                text={Column(Modifier.heightIn(max=320.dp).verticalScroll(rememberScrollState())){
                    Text(draft.fileName)
                    Text(draft.text)
                    Text("Choose a local folder to keep the file on this device. Choosing a cloud location saves the file to that service.")
                }},
                confirmButton={TextButton(enabled=!exportWriting && pendingExport==null,onClick={
                    pendingExport=draft
                    exportDraft=null
                    try{documentCreator.launch(draft.fileName)}
                    catch(_:android.content.ActivityNotFoundException){
                        pendingExport=null
                        exportMessage="Android’s save dialog is unavailable."
                    }catch(_:SecurityException){
                        pendingExport=null
                        exportMessage="Could not open the save dialog."
                    }
                }){Text("Choose location")}},
                dismissButton={TextButton(onClick={exportDraft=null}){Text("Cancel")}})
        }
        exportMessage?.let{message->
            AlertDialog(onDismissRequest={exportMessage=null},title={Text("Text file")},
                text={Text(message)},confirmButton={TextButton(onClick={exportMessage=null}){Text("OK")}})
        }
        if(exportHelp)AlertDialog(onDismissRequest={exportHelp=false},title={Text("Enter a file name and text")},
            text={Text("Enter a file name and up to 4,000 characters separated by a vertical bar (|).")},
            confirmButton={TextButton(onClick={exportHelp=false}){Text("Edit request")}})
        var drawText by remember { mutableStateOf<String?>(null) }
        var drawHelp by remember { mutableStateOf(false) }
        drawText?.let { result ->
            AlertDialog(onDismissRequest={drawText=null},title={Text("Random selection")},
                text={androidx.compose.foundation.text.selection.SelectionContainer{
                    Text(result,Modifier.heightIn(max=340.dp).verticalScroll(rememberScrollState()))
                }},
                confirmButton={TextButton(onClick={drawText=null}){Text("Close")}})
        }
        if(drawHelp)AlertDialog(onDismissRequest={drawHelp=false}, title={Text("Check your selection request")},
            text={Text("Enter names for a draw, a team count and names, or a number range. Add a distinguishing detail if two people have the same name.")},
            confirmButton={TextButton(onClick={drawHelp=false}){Text("Edit request")}})
        var maskedText by remember { mutableStateOf<com.universal.agent.core.TextRedaction.Result?>(null) }
        var maskHelp by remember { mutableStateOf(false) }
        maskedText?.let { result ->
            AlertDialog(onDismissRequest={maskedText=null}, title={Text("Mask personal information")},
                text={Column(Modifier.heightIn(max=340.dp).verticalScroll(rememberScrollState())) {
                    Text("Masked: "+result.phones+" phone numbers, "+result.emails+" email addresses and "+result.ibans+" Turkish IBANs")
                    Text("Only recognized formats were masked. Review the remaining text before sharing.")
                    androidx.compose.foundation.text.selection.SelectionContainer{
                        Text(result.text,Modifier.padding(top=12.dp))
                    }
                }},
                confirmButton={TextButton(onClick={maskedText=null}){Text("Close")}})
        }
        if(maskHelp)AlertDialog(onDismissRequest={maskHelp=false},
            title={Text("Enter the text to mask")},
            text={Text("Include the text you want to mask. Zerage does not share it.")},
            confirmButton={TextButton(onClick={maskHelp=false}){Text("Edit request")}})
        var smsDraft by remember { mutableStateOf<com.universal.agent.core.SmsDraftCommand.Draft?>(null) }
        var smsDraftHelp by remember { mutableStateOf(false) }
        var smsDraftUnavailable by remember { mutableStateOf(false) }
        smsDraft?.let { draft ->
            AlertDialog(onDismissRequest={smsDraft=null},title={Text("SMS draft")},
                text={Column(Modifier.heightIn(max=290.dp).verticalScroll(rememberScrollState())) {
                    Text("Recipient: "+draft.recipient)
                    Text(draft.body)
                    Text("Zerage opens a draft in your default messaging app. You decide whether to send it.")
                }},
                confirmButton={TextButton(onClick={
                    smsDraftUnavailable=!com.universal.agent.core.SmsDraftLauncher.open(this@MainActivity,draft)
                    smsDraft=null
                }){Text("Open in Messages")}},
                dismissButton={TextButton(onClick={smsDraft=null}){Text("Cancel")}})
        }
        if(smsDraftUnavailable)AlertDialog(onDismissRequest={smsDraftUnavailable=false},
            title={Text("Could not open the SMS draft")},
            text={Text("Your default SMS app has no available draft screen. Zerage did not send a message.")},
            confirmButton={TextButton(onClick={smsDraftUnavailable=false}){Text("OK")}})
        if(smsDraftHelp)AlertDialog(onDismissRequest={smsDraftHelp=false},
            title={Text("Complete the SMS draft")},
            text={Text("Enter a full phone number and a message of up to 480 characters separated by a vertical bar (|).")},
            confirmButton={TextButton(onClick={smsDraftHelp=false}){Text("Edit request")}})
        var calendarDraft by remember { mutableStateOf<com.universal.agent.core.CalendarDraftCommand.Draft?>(null) }
        var calendarDraftHelp by remember { mutableStateOf(false) }
        var calendarDraftUnavailable by remember { mutableStateOf(false) }
        calendarDraft?.let { draft ->
            AlertDialog(onDismissRequest={calendarDraft=null},title={Text("Calendar draft")},
                text={Column {
                    Text(draft.title)
                    Text(draft.preview())
                    Text("The title and times will open in Calendar. The event is created only when you tap Save.")
                }},
                confirmButton={TextButton(onClick={
                    calendarDraftUnavailable=!com.universal.agent.core.CalendarDraftLauncher.launch(this@MainActivity,draft)
                    calendarDraft=null
                }){Text("Open in Calendar")}},
                dismissButton={TextButton(onClick={calendarDraft=null}){Text("Cancel")}})
        }
        if(calendarDraftUnavailable)AlertDialog(onDismissRequest={calendarDraftUnavailable=false},
            title={Text("Could not open the calendar draft")},
            text={Text("No compatible calendar app was found. Zerage did not save an event.")},
            confirmButton={TextButton(onClick={calendarDraftUnavailable=false}){Text("OK")}})
        if(calendarDraftHelp)AlertDialog(onDismissRequest={calendarDraftHelp=false},title={Text("Could not verify the date or time")},
            text={Text("Enter a date, then a start and end time or a start time with a duration. For end times after midnight, write “ertesi gün” before the end time. With no end or duration, Zerage uses 30 minutes.")},
            confirmButton={TextButton(onClick={calendarDraftHelp=false}){Text("Edit request")}})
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
            if(dest==null)rotationNote="Saving the copy was canceled."
            else if(copy==null)rotationNote="The copy is not ready. Nothing was written."
            else{
                rotationBusy=true
                rotationScope.launch{
                    val ok=withContext(Dispatchers.IO){com.universal.agent.core.PhotoCopy.writeBytes(contentResolver,copy.first,dest,copy.second.jpeg)}
                    rotationBusy=false
                    rotationNote=if(ok)"Rotated copy saved." else "Could not save the copy. An empty or incomplete file may remain in the selected folder."
                }
            }
        }
        val rotationOpen=androidx.activity.compose.rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->
            val turn=rotationRead
            rotationRead=null
            if(uri==null || turn==null)rotationNote="Photo selection canceled."
            else{
                rotationBusy=true
                rotationScope.launch{
                    val copy=withContext(Dispatchers.IO){com.universal.agent.core.PhotoRotation.create(contentResolver,uri,turn)}
                    rotationBusy=false
                    if(copy!=null)rotationReady=uri to copy
                    else rotationNote="Could not open this JPEG. Choose a JPEG up to 12 MB and 16 megapixels."
                }
            }
        }
        rotationPrompt?.let{request->
            AlertDialog(onDismissRequest={rotationPrompt=null},title={Text("Rotate photo")},
                text={Column{
                    if(request.turn==null){
                        Text("Which way should the photo rotate?")
                        com.universal.agent.core.PhotoRotation.Turn.entries.forEach{turn->
                            TextButton(onClick={rotationPrompt=com.universal.agent.core.PhotoRotation.Request(turn)}){Text(turn.label)}
                        }
                    }else Text("${request.turn.label}. Choose a JPEG. Zerage will create a separate copy and keep the original unchanged.")
                }},
                confirmButton={if(request.turn!=null)TextButton(onClick={
                    rotationPrompt=null
                    rotationRead=request.turn
                    if(runCatching {rotationOpen.launch(arrayOf("image/jpeg"))}.isFailure){
                        rotationRead=null;rotationNote="Could not open the Android photo picker."
                    }
                }){Text("Choose JPEG")}},
                dismissButton={TextButton(onClick={rotationPrompt=null}){Text("Cancel")}})
        }
        rotationReady?.let{pending->
            AlertDialog(onDismissRequest={rotationReady=null},title={Text("Rotated copy ready")},
                text={Column{
                    Text("Dimensions: ${pending.second.width} × ${pending.second.height} pixels")
                    androidx.compose.foundation.Image(pending.second.preview.asImageBitmap(),
                        contentDescription="Rotated photo preview",modifier=Modifier.fillMaxWidth().heightIn(max=190.dp))
                    Text("The new JPEG omits the original photo’s metadata, including location.")
                }},
                confirmButton={TextButton(onClick={
                    rotationReady=null
                    rotationSaving=pending
                    if(runCatching {rotationSave.launch("orbit-rotated-photo.jpg")}.isFailure){
                        rotationSaving=null;rotationNote="Could not open Android’s save dialog."
                    }
                }){Text("Save rotated copy")}},
                dismissButton={TextButton(onClick={rotationReady=null}){Text("Cancel")}})
        }
        rotationNote?.let{msg->
            AlertDialog(onDismissRequest={rotationNote=null},title={Text("Photo copy")},text={Text(msg)},
                confirmButton={TextButton(onClick={rotationNote=null}){Text("Close")}})
        }
        var downloadQuery by remember { mutableStateOf<com.universal.agent.core.DownloadFinder.Kind?>(null) }
        var downloadInfo by remember { mutableStateOf<String?>(null) }
        var downloadPending by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
        val downloadScope=rememberCoroutineScope()
        val downloadPicker=androidx.activity.compose.rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()){result->
            val uri=result.data?.data?.takeIf{result.resultCode==RESULT_OK}
            val kind=downloadPending?.let{saved->com.universal.agent.core.DownloadFinder.Kind.entries.firstOrNull{it.name==saved}}
            downloadPending=null
            if(uri==null || kind==null)downloadInfo="File selection canceled."
            else downloadScope.launch{
                val name=withContext(Dispatchers.IO){com.universal.agent.core.DownloadFinder.name(contentResolver,uri,kind)}
                downloadInfo=if(name!=null)"Selected file: $name" else "File selected, but Zerage could not verify its local name."
            }
        }
        downloadQuery?.let{kind->
            AlertDialog(onDismissRequest={downloadQuery=null},title={Text(kind.title)},
                text={Text(if(kind==com.universal.agent.core.DownloadFinder.Kind.PDF)
                    "Only PDFs can be selected in the Android file picker. If Downloads doesn’t open, select it from the side menu."
                    else "The Android file picker will open. If Downloads doesn’t open, select it from the side menu.")},
                confirmButton={TextButton(onClick={
                    downloadQuery=null
                    val opened=runCatching {
                        val intent=com.universal.agent.core.DownloadFinder.picker(packageManager,kind)
                        if(intent==null)false else{downloadPending=kind.name;downloadPicker.launch(intent);true}
                    }.getOrDefault(false)
                    if(!opened){downloadPending=null;downloadInfo="The system file picker is unavailable on this device."}
                }){Text("Show files")}},
                dismissButton={TextButton(onClick={downloadQuery=null}){Text("Cancel")}})
        }
        downloadInfo?.let{msg->
            AlertDialog(onDismissRequest={downloadInfo=null},title={Text("Downloads")},text={Text(msg)},
                confirmButton={TextButton(onClick={downloadInfo=null}){Text("Close")}})
        }
        var trashGuide by remember { mutableStateOf<com.universal.agent.core.TrashGuide.Request?>(null) }
        var trashLaunchNotice by remember { mutableStateOf(false) }
        trashGuide?.let{request->
            val sources=com.universal.agent.core.TrashGuide.choices(request)
            val installed=sources.filter{com.universal.agent.core.TrashGuide.launchIntent(packageManager,it)!=null}
            AlertDialog(onDismissRequest={trashGuide=null},title={Text("Find a deleted photo")},
                text={Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text("First check the trash in the app where you deleted the photo. Zerage does not inspect or restore photos.")
                    sources.forEach{source->
                        Text("${source.app}: ${source.path}")
                        if(source in installed)TextButton(onClick={
                            trashGuide=null
                            if(!com.universal.agent.core.TrashGuide.open(this@MainActivity,source))trashLaunchNotice=true
                        }){Text("Open ${source.app}")}
                    }
                    if(installed.isEmpty())Text(if(request.source!=null)
                        "This app is unavailable on your device. No other app was opened."
                        else "These apps are unavailable. Look for Trash or Recently deleted in your gallery.")
                    Text("If the photo is missing from the trash, check an earlier backup. Recovery is not guaranteed.")
                }},
                confirmButton={TextButton(onClick={trashGuide=null}){Text("Close")}})
        }
        if(trashLaunchNotice)AlertDialog(onDismissRequest={trashLaunchNotice=false},title={Text("Could not open the app")},
            text={Text("No other app was opened. No files were changed.")},
            confirmButton={TextButton(onClick={trashLaunchNotice=false}){Text("OK")}})
        var dialDraft by remember { mutableStateOf<String?>(null) }
        var dialNotice by remember { mutableStateOf<String?>(null) }
        dialDraft?.let{number->
            AlertDialog(onDismissRequest={dialDraft=null},title={Text("Prepare phone number")},
                text={Column {
                    Text(number)
                    Text("The number will appear in the Phone app. The call starts only when you tap Call.")
                }},
                confirmButton={TextButton(onClick={
                    dialDraft=null
                    if(!com.universal.agent.core.DialDraft.open(this@MainActivity,number))
                        dialNotice="Could not open the default Phone app. No call was placed."
                }){Text("Open dial pad")}},
                dismissButton={TextButton(onClick={dialDraft=null}){Text("Cancel")}})
        }
        dialNotice?.let{msg->
            AlertDialog(onDismissRequest={dialNotice=null},title={Text("Phone number")},text={Text(msg)},
                confirmButton={TextButton(onClick={dialNotice=null}){Text("OK")}})
        }
        var dailyAlarmDraft by remember { mutableStateOf<Pair<com.universal.agent.core.DailyAlarm.Draft,String>?>(null) }
        var dailyAlarmError by remember { mutableStateOf<String?>(null) }
        dailyAlarmDraft?.let{(draft,preview)->
            AlertDialog(onDismissRequest={dailyAlarmDraft=null},title={Text("Set a one-time alarm")},
                text={Text("Next occurrence: $preview. If you confirm, Android’s Clock app will set the alarm.")},
                confirmButton={TextButton(onClick={
                    val current=draft.preview(java.time.ZonedDateTime.now())
                    if(current!=preview){dailyAlarmDraft=draft to current}
                    else{
                        dailyAlarmDraft=null
                        if(!com.universal.agent.core.DailyAlarm.open(this@MainActivity,draft))
                            dailyAlarmError="Could not open a compatible Clock app. No alarm was set."
                    }
                }){Text("Set alarm")}},
                dismissButton={TextButton(onClick={dailyAlarmDraft=null}){Text("Cancel")}})
        }
        dailyAlarmError?.let{msg->
            AlertDialog(onDismissRequest={dailyAlarmError=null},title={Text("Alarm")},text={Text(msg)},
                confirmButton={TextButton(onClick={dailyAlarmError=null}){Text("OK")}})
        }
        var appNotificationDraft by remember { mutableStateOf<Pair<com.universal.agent.core.AppNotificationHelp.Request,com.universal.agent.core.AppNotificationHelp.Target>?>(null) }
        var appNotificationStatus by remember { mutableStateOf<String?>(null) }
        appNotificationDraft?.let{(request,target)->
            AlertDialog(onDismissRequest={appNotificationDraft=null},title={Text("Notifications for ${target.label}")},
                text={Text(if(request.diagnosis)
                    "Check notification permission and the relevant notification category. If both are on, check Do Not Disturb and the app’s own settings. Zerage won’t change any settings."
                    else "Android will open notification settings for this app only. Zerage won’t change any settings.")},
                confirmButton={TextButton(onClick={
                    appNotificationDraft=null
                    if(!com.universal.agent.core.AppNotificationHelp.open(this@MainActivity,request,target))
                        appNotificationStatus="Could not open this app’s notification settings. No settings were changed."
                }){Text("Open settings")}},
                dismissButton={TextButton(onClick={appNotificationDraft=null}){Text("Cancel")}})
        }
        appNotificationStatus?.let{msg->
            AlertDialog(onDismissRequest={appNotificationStatus=null},title={Text("App notifications")},text={Text(msg)},
                confirmButton={TextButton(onClick={appNotificationStatus=null}){Text("OK")}})
        }
        var dailyTimerDraft by remember { mutableStateOf<com.universal.agent.core.DailyTimer.Draft?>(null) }
        var dailyTimerError by remember { mutableStateOf<String?>(null) }
        dailyTimerDraft?.let{draft->
            AlertDialog(onDismissRequest={dailyTimerDraft=null},title={Text("Start timer")},
                text={Column{
                    Text("Duration: "+draft.duration())
                    draft.label?.let{Text("Name: "+it)}
                    Text("Confirm to send the timer request to your Clock app. This won’t create an alarm or calendar event.")
                }},
                confirmButton={TextButton(onClick={
                    dailyTimerDraft=null
                    if(!com.universal.agent.core.DailyTimer.open(this@MainActivity,draft))
                        dailyTimerError="Could not verify a compatible Clock app. The timer did not start."
                }){Text("Start in Clock")}},
                dismissButton={TextButton(onClick={dailyTimerDraft=null}){Text("Cancel")}})
        }
        dailyTimerError?.let{msg->
            AlertDialog(onDismissRequest={dailyTimerError=null},title={Text("Timer")},text={Text(msg)},
                confirmButton={TextButton(onClick={dailyTimerError=null}){Text("OK")}})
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
            if(dest==null)sliceMessage="Save canceled."
            else if(pending==null)sliceMessage="Could not verify the PDF. No file was written."
            else {
                sliceBusy=true
                sliceScope.launch{
                    val ok=withContext(Dispatchers.IO){
                        com.universal.agent.core.PhotoCopy.writeBytes(contentResolver,pending.first,dest,pending.second.bytes)
                    }
                    sliceMessage=if(ok)"Separate PDF saved." else "Could not save the PDF. An empty or incomplete file may remain in the selected folder."
                    sliceBusy=false
                }
            }
        }
        val sliceOpen=androidx.activity.compose.rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->
            val chosen=sliceReading
            sliceReading=null
            if(chosen!=null && uri==null)sliceMessage="PDF selection canceled."
            else if(chosen!=null && uri!=null){
                sliceBusy=true
                sliceScope.launch{
                    val result=withContext(Dispatchers.IO){com.universal.agent.core.PdfSlice.create(contentResolver,uri,chosen,cacheDir)}
                    when(result){
                        is com.universal.agent.core.PdfSlice.Result.Ready -> sliceReady=uri to result
                        is com.universal.agent.core.PdfSlice.Result.OutOfRange -> sliceMessage="This PDF has "+result.total+" pages. A requested page is missing. No file was created."
                        com.universal.agent.core.PdfSlice.Result.TooLarge -> sliceMessage="This PDF exceeds the 20 MB limit. No file was created."
                        com.universal.agent.core.PdfSlice.Result.Unreadable -> sliceMessage="Could not open the PDF. It may be encrypted or unsupported."
                    }
                    sliceBusy=false
                }
            }
        }
        slicePrompt?.let{pages->
            AlertDialog(onDismissRequest={slicePrompt=null},title={Text("Extract PDF pages")},
                text={Column {
                    Text("Selected pages: "+pages.joinToString(", "))
                    Text("The new PDF contains images of the selected pages. Selectable text, links and form fields won’t carry over. The original stays unchanged.")
                }},
                confirmButton={TextButton(enabled=!sliceBusy && sliceReading==null,onClick={
                    slicePrompt=null
                    sliceReading=pages
                    try{sliceOpen.launch(arrayOf("application/pdf"))}
                    catch(_:android.content.ActivityNotFoundException){sliceReading=null;sliceMessage="Android’s file picker is unavailable."}
                    catch(_:SecurityException){sliceReading=null;sliceMessage="Could not open the Android file picker."}
                }){Text("Choose PDF")}},dismissButton={TextButton(onClick={slicePrompt=null}){Text("Cancel")}})
        }
        sliceReady?.let{doc->
            AlertDialog(onDismissRequest={sliceReady=null},title={Text("New PDF ready")},text={Column{
                Text("Page order: "+doc.second.pages.joinToString(", "))
                Text("PDF size: "+com.universal.agent.core.AttachmentLimit.format(doc.second.bytes.size.toLong()))
            }},confirmButton={TextButton(enabled=!sliceBusy && sliceSaving==null,onClick={
                sliceReady=null
                sliceSaving=doc
                try{sliceSave.launch("orbit-extracted-pages.pdf")}
                catch(_:android.content.ActivityNotFoundException){sliceSaving=null;sliceMessage="Android’s save dialog is unavailable."}
                catch(_:SecurityException){sliceSaving=null;sliceMessage="Could not open Android’s save dialog."}
            }){Text("Save new PDF")}},dismissButton={TextButton(onClick={sliceReady=null}){Text("Cancel")}})
        }
        sliceMessage?.let{message->AlertDialog(onDismissRequest={sliceMessage=null},title={Text("PDF pages")},
            text={Text(message)},confirmButton={TextButton(onClick={sliceMessage=null}){Text("OK")}})}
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
            if(dest==null)pdfMessage="Saving the PDF was canceled."
            else if(pending==null)pdfMessage="Could not verify the PDF. No file was written."
            else {
                pdfBusy=true
                pdfScope.launch {
                    val ok=withContext(Dispatchers.IO){
                        pending.first.isNotEmpty() && pending.first.none{com.universal.agent.core.PhotoPdf.sameDocument(it,dest)} &&
                            com.universal.agent.core.PhotoCopy.writeBytes(contentResolver,pending.first.first(),dest,pending.second.pdf)
                    }
                    pdfMessage=if(ok)"PDF saved." else "Could not save the PDF. An empty or incomplete file may remain in the selected folder."
                    pdfBusy=false
                }
            }
        }
        val pdfOpen=androidx.activity.compose.rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->
            val requested=pdfReading
            pdfReading=false
            if(requested && uri==null)pdfMessage="Photo selection canceled."
            else if(requested && uri!=null){
                pdfBusy=true
                pdfScope.launch {
                    val result=withContext(Dispatchers.IO){com.universal.agent.core.PhotoPdf.create(contentResolver,uri)}
                    if(result!=null)pdfReady=listOf(uri) to result
                    else pdfMessage="The JPEG is unreadable or too large. No PDF was created."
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
            if(requested && current!=null && uri==null)pdfPageNotice="Selection canceled. Previously added pages are still on the list."
            else if(requested && current!=null && uri!=null && current.size<com.universal.agent.core.PhotoPdf.MAX_PAGES){
                if(current.any{com.universal.agent.core.PhotoPdf.sameDocument(it.first,uri)})pdfPageNotice="This photo is already on the list."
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
                title={Text("Combine photos into one PDF")},
                text={Column(Modifier.heightIn(max=330.dp).verticalScroll(rememberScrollState())){
                    Text("Choose 2–5 JPEG photos, one at a time, in the order you want them to appear.")
                    if(pages.size<2)Text("Add at least two photos to create the PDF.")
                    pages.forEachIndexed{i,p->Text("Page "+(i+1)+": "+p.second)}
                    pdfPageNotice?.let{Text(it)}
                    TextButton(enabled=!pdfBusy && !addingPdfPage && pages.size<com.universal.agent.core.PhotoPdf.MAX_PAGES,onClick={
                        addingPdfPage=true
                        try{addPagePicker.launch(arrayOf("image/jpeg","image/png"))}
                        catch(_:android.content.ActivityNotFoundException){addingPdfPage=false;pdfPageNotice="Android’s photo picker is unavailable."}
                        catch(_:SecurityException){addingPdfPage=false;pdfPageNotice="Could not open the Android photo picker."}
                    }){Text("Add page")}
                    if(pages.isNotEmpty())TextButton(enabled=!pdfBusy,onClick={pdfPages=pages.dropLast(1);pdfPageNotice=null}){
                        Text("Remove last page")
                    }
                }},
                confirmButton={if(pages.size>=2)TextButton(enabled=!pdfBusy,onClick={
                    val inputs=pages.map{it.first}
                    pdfBusy=true
                    pdfScope.launch{
                        val result=withContext(Dispatchers.IO){com.universal.agent.core.PhotoPdf.createPages(contentResolver,inputs)}
                        if(result!=null){pdfPages=null;pdfReady=inputs to result}
                        else pdfPageNotice="Could not create the PDF. Check that each image is JPEG or PNG and no larger than 12 MB."
                        pdfBusy=false
                    }
                }){Text("Create PDF")}},
                dismissButton={TextButton(enabled=!pdfBusy,onClick={pdfPages=null;pdfPageNotice=null}){Text("Cancel")}})
        }
        if(pdfPrompt)AlertDialog(onDismissRequest={pdfPrompt=false},title={Text("Convert photo to PDF")},
            text={Text("Choose one JPEG. Zerage fits it on an A4 page without cropping. Zerage won’t change the original or send the file.")},
            confirmButton={TextButton(enabled=!pdfBusy && !pdfReading,onClick={
                pdfPrompt=false
                pdfReading=true
                try{pdfOpen.launch(arrayOf("image/jpeg"))}
                catch(_:android.content.ActivityNotFoundException){pdfReading=false;pdfMessage="Android’s photo picker is unavailable."}
                catch(_:SecurityException){pdfReading=false;pdfMessage="Could not open the Android photo picker."}
            }){Text("Choose JPEG")}},dismissButton={TextButton(onClick={pdfPrompt=false}){Text("Cancel")}})
        pdfReady?.let { doc ->
            AlertDialog(onDismissRequest={pdfReady=null},title={Text("PDF ready")},text={Column{
                Text(if(doc.second.pages>1) (doc.second.pages.toString()+" pages • A4") else if(doc.second.landscape)"1 page • A4 landscape" else "1 page • A4 portrait")
                Text("PDF size: "+com.universal.agent.core.AttachmentLimit.format(doc.second.pdf.size.toLong()))
                Text("Choose where to save the PDF. For private documents, use a folder on your device.")
            }},confirmButton={TextButton(enabled=!pdfBusy && pdfPending==null,onClick={
                pdfReady=null
                pdfPending=doc
                try{pdfSave.launch("orbit-document.pdf")}
                catch(_:android.content.ActivityNotFoundException){pdfPending=null;pdfMessage="Android’s save dialog is unavailable."}
                catch(_:SecurityException){pdfPending=null;pdfMessage="Could not open Android’s save dialog."}
            }){Text("Save PDF")}},dismissButton={TextButton(onClick={pdfReady=null}){Text("Cancel")}})
        }
        pdfMessage?.let{message->
            AlertDialog(onDismissRequest={pdfMessage=null},title={Text("PDF file")},text={Text(message)},
                confirmButton={TextButton(onClick={pdfMessage=null}){Text("OK")}})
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
            if(dest==null)photoMessage="Saving the copy was canceled."
            else if(pending==null)photoMessage="Could not verify the copy. Nothing was written."
            else{
                photoBusy=true
                photoScope.launch {
                    val ok=withContext(Dispatchers.IO){
                        com.universal.agent.core.PhotoCopy.write(contentResolver,pending.first,dest,pending.second)
                    }
                    photoMessage=if(ok)"Photo copy saved." else "Could not save the copy. An empty or incomplete file may remain in the selected folder."
                    photoBusy=false
                }
            }
        }
        val photoOpen=androidx.activity.compose.rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->
            val pending=photoPending
            photoPending=null
            if(pending!=null && uri==null) photoMessage="Photo selection canceled."
            else if(pending!=null && uri!=null){
                photoBusy=true
                photoScope.launch {
                    val result=withContext(Dispatchers.IO){com.universal.agent.core.PhotoCopy.create(contentResolver,uri,pending)}
                    when(result){
                        is com.universal.agent.core.PhotoCopy.Result.Ready -> photoReady=uri to result.copy
                        com.universal.agent.core.PhotoCopy.Result.NotSmaller -> photoMessage="Could not reduce the file size. No copy was saved."
                        com.universal.agent.core.PhotoCopy.Result.ReadFailed -> photoMessage="The JPEG is unreadable or too large. No copy was created."
                    }
                    photoBusy=false
                }
            }
        }
        photoPrompt?.let { width ->
            AlertDialog(onDismissRequest={photoPrompt=null},title={Text("Resize photo")},
                text={Text("Choose one JPEG. The longest side of the copy will be at most "+width+" pixels. Zerage won’t change the original or send the file.")},
                confirmButton={TextButton(enabled=!photoBusy && photoPending==null,onClick={
                    photoPrompt=null
                    photoPending=width
                    try{photoOpen.launch(arrayOf("image/jpeg"))}
                    catch(_:android.content.ActivityNotFoundException){photoPending=null;photoMessage="Android’s photo picker is unavailable."}
                    catch(_:SecurityException){photoPending=null;photoMessage="Could not open the Android photo picker."}
                }){Text("Choose JPEG")}},dismissButton={TextButton(onClick={photoPrompt=null}){Text("Cancel")}})
        }
        photoReady?.let{pending->
            AlertDialog(onDismissRequest={photoReady=null},title={Text("Smaller copy ready")},text={Column{
                Text("Dimensions in pixels: "+pending.second.width+" × "+pending.second.height)
                Text("Original: "+com.universal.agent.core.AttachmentLimit.format(pending.second.sourceSize.toLong()))
                Text("Copy: "+com.universal.agent.core.AttachmentLimit.format(pending.second.jpeg.size.toLong()))
                Text("Choose where to save the copy. For private photos, use a folder on your device.")
            }},confirmButton={TextButton(enabled=!photoBusy && photoSaving==null,onClick={
                photoReady=null
                photoSaving=pending
                try{photoSave.launch("orbit-small-photo.jpg")}
                catch(_:android.content.ActivityNotFoundException){photoSaving=null;photoMessage="Android’s save dialog is unavailable."}
                catch(_:SecurityException){photoSaving=null;photoMessage="Could not open Android’s save dialog."}
            }){Text("Save copy")}},dismissButton={TextButton(onClick={photoReady=null}){Text("Cancel")}})
        }
        photoMessage?.let{message->
            AlertDialog(onDismissRequest={photoMessage=null},title={Text("Photo copy")},text={Text(message)},
                confirmButton={TextButton(onClick={photoMessage=null}){Text("OK")}})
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
            if(pending!=null && uri==null)limitError="File selection canceled."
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
            AlertDialog(onDismissRequest={limitPrompt=null},title={Text("File size limit")},
                text={Column {
                    Text(check.label())
                    Text("Zerage checks only the reported size of the selected file. It won’t open, change or send the file.")
                }},
                confirmButton={TextButton(enabled=!limitBusy && limitPending==null,onClick={
                    limitPrompt=null
                    limitPending=check
                    try{fileLimitPicker.launch(arrayOf("*/*"))}
                    catch(_:android.content.ActivityNotFoundException){limitPending=null;limitError="Android’s file picker is unavailable."}
                    catch(_:SecurityException){limitPending=null;limitError="Could not open the Android file picker."}
                }){Text("Choose file")}},
                dismissButton={TextButton(onClick={limitPrompt=null}){Text("Cancel")}})
        }
        limitResult?.let { (check,bytes) ->
            val verdict=when(check.actual(bytes)){
                true -> "Within the limit"
                false -> "Over the limit"
                null -> "Could not verify the size"
            }
            AlertDialog(onDismissRequest={limitResult=null},title={Text(verdict)},text={Column{
                Text(check.label())
                if(bytes!=null)Text("File: "+com.universal.agent.core.AttachmentLimit.format(bytes))
                else Text("The file provider did not report a size. Zerage did not read the file contents.")
            }},confirmButton={TextButton(onClick={limitResult=null}){Text("Close")}})
        }
        limitError?.let { error ->
            AlertDialog(onDismissRequest={limitError=null},title={Text("File size limit")},text={Text(error)},
                confirmButton={TextButton(onClick={limitError=null}){Text("OK")}})
        }
        var imagePickPending by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
        var imagePrompt by remember { mutableStateOf(false) }
        var imageBusy by remember { mutableStateOf(false) }
        var imageInfo by remember { mutableStateOf<String?>(null) }
        var imageFacts by remember { mutableStateOf<com.universal.agent.core.ImageFacts.Facts?>(null) }
        val imageScope=rememberCoroutineScope()
        val infoPicker=androidx.activity.compose.rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->
            val expected=imagePickPending
            imagePickPending=false
            if(expected && uri==null) imageInfo="Photo selection canceled."
            else if(expected && uri!=null){
                imageBusy=true
                imageScope.launch {
                    val result=withContext(Dispatchers.IO){
                        com.universal.agent.core.AndroidImageFacts.inspect(contentResolver,uri)
                    }
                    imageFacts=result
                    if(result==null)imageInfo="Could not read the image header. Try another image, such as a PNG or JPEG."
                    imageBusy=false
                }
            }
        }
        if(imagePrompt) AlertDialog(onDismissRequest={imagePrompt=false},title={Text("Photo details")},
            text={Text("See pixel dimensions, format and file size. Zerage won’t change the image or send it to Groq.")},
            confirmButton={TextButton(enabled=!imagePickPending && !imageBusy,onClick={
                imagePrompt=false
                imagePickPending=true
                try{infoPicker.launch(arrayOf("image/*"))}
                catch(_:android.content.ActivityNotFoundException){imagePickPending=false;imageInfo="Android’s file picker is unavailable."}
                catch(_:SecurityException){imagePickPending=false;imageInfo="Could not open the Android file picker."}
            }){Text("Choose photo")}},
            dismissButton={TextButton(onClick={imagePrompt=false}){Text("Cancel")}})
        imageFacts?.let{facts->
            AlertDialog(onDismissRequest={imageFacts=null},title={Text("Photo details")},
                text={Column {
                    facts.rows().forEach{(label,value)->Text("$label: $value")}
                    Text("Dimensions reflect the stored orientation. They may differ from the rotated view.")
                }},
                confirmButton={TextButton(onClick={imageFacts=null}){Text("Close")}})
        }
        imageInfo?.let{info->
            AlertDialog(onDismissRequest={imageInfo=null},title={Text("Photo details")},text={Text(info)},
                confirmButton={TextButton(onClick={imageInfo=null}){Text("OK")}})
        }
        var readPickPending by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
        var readPrompt by remember { mutableStateOf(false) }
        var readingFile by remember { mutableStateOf(false) }
        var readInfo by remember { mutableStateOf<String?>(null) }
        val readScope=rememberCoroutineScope()
        val fileReader=androidx.activity.compose.rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){ uri ->
            val expected=readPickPending
            readPickPending=false
            if(expected && uri==null) readInfo="File selection canceled."
            else if(expected && uri!=null && uri.scheme=="content" && !uri.authority.isNullOrEmpty()){
                readingFile=true
                readScope.launch {
                    val answer=withContext(Dispatchers.IO) {
                        com.universal.agent.core.TextFileReader.read{ contentResolver.openInputStream(uri) }
                    }
                    when(answer){
                        is com.universal.agent.core.TextFileReader.Result.Text -> largePrint=answer.value
                        com.universal.agent.core.TextFileReader.Result.TooLarge -> readInfo="This file exceeds the 32 KB limit. Choose a smaller text file."
                        com.universal.agent.core.TextFileReader.Result.Empty -> readInfo="This file has no text to display."
                        com.universal.agent.core.TextFileReader.Result.Unsupported -> readInfo="Unsupported text format. Try UTF-8 or UTF-16 with a byte order mark."
                        com.universal.agent.core.TextFileReader.Result.Unreadable -> readInfo="Could not read the selected file."
                    }
                    readingFile=false
                }
            }else if(uri!=null)readInfo="Could not verify the file selection. No content was read."
        }
        if(readPrompt)AlertDialog(onDismissRequest={readPrompt=false},
            title={Text("Open text file")},
            text={Text("Zerage displays only the selected file in large text. It won’t change the file or send the contents to Groq.")},
            confirmButton={TextButton(enabled=!readPickPending && !readingFile,onClick={
                readPrompt=false
                readPickPending=true
                try{fileReader.launch(arrayOf("text/plain"))}
                catch(_:android.content.ActivityNotFoundException){readPickPending=false;readInfo="Android’s file picker is unavailable."}
                catch(_:SecurityException){readPickPending=false;readInfo="Could not open the Android file picker."}
            }){Text("Choose text file")}},
            dismissButton={TextButton(onClick={readPrompt=false}){Text("Cancel")}})
        readInfo?.let{info->
            AlertDialog(onDismissRequest={readInfo=null},title={Text("Text file")},text={Text(info)},
                confirmButton={TextButton(onClick={readInfo=null}){Text("OK")}})
        }
        var largePrintHelp by remember { mutableStateOf(false) }
        largePrint?.let { com.universal.agent.ui.LargePrintDialog(it){largePrint=null} }
        if(largePrintHelp)AlertDialog(onDismissRequest={largePrintHelp=false},
            title={Text("Enter the text to display")},
            text={Text("Include the text you want to see in large print.")},
            confirmButton={TextButton(onClick={largePrintHelp=false}){Text("Edit request")}})



        var photoPairLayout by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<com.universal.agent.core.PhotoPair.Layout?>(null) }
        com.universal.agent.ui.PhotoPairDialog(photoPairLayout){photoPairLayout=null}
        var shiftCommand by remember { mutableStateOf<String?>(null) }
        com.universal.agent.ui.ShiftLedgerDialog(shiftCommand){shiftCommand=null}
        var parcelPreview by remember { mutableStateOf<com.universal.agent.core.ParcelTracking.Request?>(null) }
        var parcelNote by remember { mutableStateOf<String?>(null) }
        var parcelCopied by remember { mutableStateOf(false) }
        parcelPreview?.let{q->
            AlertDialog(onDismissRequest={parcelPreview=null},title={Text("Track a package")},text={Column{
                Text(q.carrier.label)
                Text("Tracking code: "+q.code)
                Text(q.carrier.domain)
                Text("Zerage does not check your shipment status. Copy the code and paste it on the carrier’s official website.")
                TextButton(onClick={
                    parcelCopied=com.universal.agent.core.ParcelTracking.copy(this@MainActivity,q)
                    if(!parcelCopied){parcelPreview=null;parcelNote="Could not copy the code to the clipboard."}
                }){Text(if(parcelCopied)"Code copied" else "Copy code")}
            }},confirmButton={TextButton(onClick={
                parcelPreview=null
                if(!com.universal.agent.core.ParcelTracking.open(this@MainActivity,q.carrier))parcelNote="Could not open the tracking page."
            }){Text("Open official website")}},dismissButton={TextButton(onClick={parcelPreview=null}){Text("Cancel")}})
        }
        parcelNote?.let{msg->
            AlertDialog(onDismissRequest={parcelNote=null},title={Text("Track a package")},text={Text(msg)},
                confirmButton={TextButton(onClick={parcelNote=null}){Text("Close")}})
        }
        var localReminder by remember { mutableStateOf<com.universal.agent.core.LocalReminder.Request?>(null) }
        var wantsReminderCancel by remember { mutableStateOf<String?>(null) }
        var reminderNote by remember { mutableStateOf<String?>(null) }
        var reminderBusy by remember { mutableStateOf(false) }
        val reminderScope=rememberCoroutineScope()
        localReminder?.let{req->
            val old=com.universal.agent.core.LocalReminder.pending(this@MainActivity)
            AlertDialog(onDismissRequest={if(!reminderBusy)localReminder=null},title={Text("On-device reminder")},
                text={Column{
                    Text(req.text)
                    Text(com.universal.agent.core.LocalReminder.duration(req.seconds)+" from now")
                    if(old!=null)Text("This will replace your previous Zerage reminder.")
                    Text("Android may delay the notification. Restarting the phone or force-stopping Zerage may cancel the reminder.")
                }},
                confirmButton={TextButton(enabled=!reminderBusy,onClick={
                    reminderBusy=true
                    reminderScope.launch{
                        val value=withContext(Dispatchers.IO){com.universal.agent.core.LocalReminder.schedule(this@MainActivity,req)}
                        reminderBusy=false
                        localReminder=null
                        reminderNote=when(value){
                            com.universal.agent.core.LocalReminder.Result.SCHEDULED -> "Reminder set."
                            com.universal.agent.core.LocalReminder.Result.NO_NOTIFICATION -> "Notifications are off. No reminder was set."
                            com.universal.agent.core.LocalReminder.Result.FAILED -> "Could not set the reminder."
                        }
                    }
                }){Text("Set reminder")}},dismissButton={TextButton(enabled=!reminderBusy,onClick={localReminder=null}){Text("Cancel")}})
        }
        wantsReminderCancel?.let{label->
            AlertDialog(onDismissRequest={wantsReminderCancel=null},title={Text("Cancel Zerage reminder")},text={Text(label)},
                confirmButton={TextButton(onClick={
                    wantsReminderCancel=null
                    reminderScope.launch{
                        val ok=withContext(Dispatchers.IO){com.universal.agent.core.LocalReminder.cancel(this@MainActivity)}
                        reminderNote=if(ok)"Reminder canceled." else "Could not cancel the reminder."
                    }
                }){Text("Cancel reminder")}},dismissButton={TextButton(onClick={wantsReminderCancel=null}){Text("Cancel")}})
        }
        reminderNote?.let{msg->
            AlertDialog(onDismissRequest={reminderNote=null},title={Text("Zerage reminder")},text={Text(msg)},
                confirmButton={TextButton(onClick={reminderNote=null}){Text("Close")}})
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
                    if(raw==null)photoPrivacyResult="Could not read the photo" to "Choose a JPEG up to 12 MB."
                    else if(action==com.universal.agent.core.PhotoPrivacy.Action.INSPECT){
                        val fix=raw.fix
                        photoPrivacyResult=if(fix!=null)"Location saved in the photo" to fix.label()
                        else "Could not read the saved location" to "This copy has no readable GPS data. The file provider may have hidden it."
                    }else{
                        val copy=withContext(Dispatchers.IO){com.universal.agent.core.PhotoPrivacy.cleanCopy(raw)}
                        if(copy==null)photoPrivacyResult="Could not create a copy" to "The original photo was unchanged."
                        else cleanPhoto=uri to copy
                    }
                    photoPrivacyBusy=false
                }
            }else if(action!=null)photoPrivacyResult="Photo selection canceled" to "No photos were changed."
        }
        val cleanPhotoSave=androidx.activity.compose.rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/jpeg")){dest->
            val pending=cleanPhotoSaving
            cleanPhotoSaving=null
            if(pending!=null&&dest!=null){
                photoPrivacyBusy=true
                photoPrivacyScope.launch{
                    val ok=withContext(Dispatchers.IO){com.universal.agent.core.PhotoCopy.writeBytes(contentResolver,pending.first,dest,pending.second)}
                    photoPrivacyBusy=false
                    photoPrivacyResult=(if(ok)"JPEG copy saved without location data" else "Could not save the copy") to "The original photo was unchanged."
                }
            }else if(pending!=null)photoPrivacyResult="Save canceled" to "The original photo was unchanged."
        }
        photoPrivacyPrompt?.let{a->
            val reading=a==com.universal.agent.core.PhotoPrivacy.Action.INSPECT
            AlertDialog(onDismissRequest={photoPrivacyPrompt=null},title={Text(if(reading)"Check photo location" else "Photo copy without location")},
                text={Text(if(reading)"Zerage only reads GPS data in the JPEG. It won’t request your phone’s location or open a map."
                    else "The new JPEG also omits the capture date and device details. The image is recompressed and may be resized if it’s large.")},
                confirmButton={TextButton(onClick={
                    photoPrivacyPrompt=null;photoPrivacyPending=a
                    if(runCatching{photoPrivacyOpen.launch(com.universal.agent.core.FileCompare.picker().setType("image/jpeg"))}.isFailure){
                        photoPrivacyPending=null;photoPrivacyResult="Could not open the image picker" to "No action was taken."
                    }
                }){Text("Choose JPEG")}},dismissButton={TextButton(onClick={photoPrivacyPrompt=null}){Text("Cancel")}})
        }
        cleanPhoto?.let{copy->
            AlertDialog(onDismissRequest={cleanPhoto=null},title={Text("Copy ready without location data")},text={Text("Choose where to save the new copy.")},
                confirmButton={TextButton(onClick={
                    cleanPhoto=null;cleanPhotoSaving=copy
                    if(runCatching{cleanPhotoSave.launch("orbit-no-location.jpg")}.isFailure){
                        cleanPhotoSaving=null;photoPrivacyResult="Could not open the save dialog" to "The original was unchanged."
                    }
                }){Text("Save copy")}},dismissButton={TextButton(onClick={cleanPhoto=null}){Text("Cancel")}})
        }
        photoPrivacyResult?.let{(title,msg)->
            AlertDialog(onDismissRequest={photoPrivacyResult=null},title={Text(title)},text={Text(msg)},
                confirmButton={TextButton(onClick={photoPrivacyResult=null}){Text("Close")}})
        }
        var groceryRows by remember { mutableStateOf<List<com.universal.agent.core.GroceryList.Item>?>(null) }
        var groceryBusy by remember { mutableStateOf(false) }
        var groceryError by remember { mutableStateOf<String?>(null) }
        val groceryScope=rememberCoroutineScope()
        groceryRows?.let{rows->
            AlertDialog(onDismissRequest={if(!groceryBusy)groceryRows=null},title={Text("My shopping list")},
                text={Column(Modifier.verticalScroll(rememberScrollState())){
                    Text("Items left: "+rows.count{!it.done})
                    if(rows.isEmpty())Text("Your shopping list is empty.")
                    rows.forEach{row->
                        androidx.compose.foundation.layout.Row(
                            Modifier.fillMaxWidth().toggleable(value=row.done,enabled=!groceryBusy,role=Role.Checkbox,onValueChange={done->
                                if(!groceryBusy){
                                    groceryBusy=true
                                    groceryScope.launch{
                                        val updated=withContext(Dispatchers.IO){com.universal.agent.core.GroceryList.check(this@MainActivity,row.title,done)}
                                        groceryBusy=false
                                        if(updated==null)groceryError="Could not save the check mark."
                                        else groceryRows=updated
                                    }
                                }
                            }),verticalAlignment=androidx.compose.ui.Alignment.CenterVertically){
                            androidx.compose.material3.Checkbox(checked=row.done,onCheckedChange=null)
                            Text(row.title)
                        }
                    }
                }},confirmButton={TextButton(enabled=!groceryBusy,onClick={groceryRows=null}){Text("Close")}})
        }
        groceryError?.let{msg->
            AlertDialog(onDismissRequest={groceryError=null},title={Text("Shopping list")},text={Text(msg)},
                confirmButton={TextButton(onClick={groceryError=null}){Text("Close")}})
        }
        var zipPrompt by remember { mutableStateOf(false) }
        var zipPending by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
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
                    if(z==null)zipNotice="Could not read the archive. Choose a valid ZIP file up to 20 MiB."
                    else zipList=uri to z
                }
            }else if(zipPending)zipNotice="Archive selection canceled."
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
                    zipNotice=if(ok)"Separate copy saved." else "Could not save the copy. The ZIP file was unchanged."
                }
            }else if(x!=null)zipNotice="Saving the copy was canceled."
        }
        if(zipPrompt)AlertDialog(onDismissRequest={zipPrompt=false},title={Text("View ZIP contents")},
            text={Text("Choose a ZIP archive. Zerage will show the file list first.")},
            confirmButton={TextButton(onClick={
                zipPrompt=false;zipPending=true
                if(runCatching{zipOpen.launch(com.universal.agent.core.FileCompare.picker())}.isFailure){
                    zipPending=false;zipNotice="Could not open the file picker."
                }
            }){Text("Choose ZIP")}},dismissButton={TextButton(onClick={zipPrompt=false}){Text("Cancel")}})
        zipList?.let{(uri,z)->
            AlertDialog(onDismissRequest={zipList=null},title={Text("Files in this ZIP")},
                text={Column(Modifier.verticalScroll(rememberScrollState())){
                    Text("Files in archive: "+z.count+". Select a file to copy.")
                    if(z.ignored>0)Text(z.ignored.toString()+" file names were hidden because they were unsafe or duplicated.")
                    if(z.count-z.ignored>z.items.size)Text("Showing the first 50 files.")
                    z.items.forEach{entry->
                        if(entry.canExtract)TextButton(onClick={
                            zipList=null;zipBusy=true
                            zipScope.launch{
                                val bytes=withContext(Dispatchers.IO){com.universal.agent.core.ZipPreview.extract(cacheDir,z,entry)}
                                zipBusy=false
                                if(bytes!=null)zipPrepared=Triple(uri,entry.name,bytes)
                                else zipNotice="Could not safely extract the selected file."
                            }
                        }){Text(entry.path)}
                        else Text(entry.path+" (cannot copy)")
                    }
                }},confirmButton={TextButton(onClick={zipList=null}){Text("Close")}})
        }
        zipPrepared?.let{x->
            AlertDialog(onDismissRequest={zipPrepared=null},title={Text("ZIP entry ready to save")},
                text={Text(x.second+" • Choose where to save the copy. The archive stays unchanged.")},
                confirmButton={TextButton(onClick={
                    zipPrepared=null;zipSaving=x
                    if(runCatching{zipSave.launch("orbit-"+x.second)}.isFailure){zipSaving=null;zipNotice="Could not open the save dialog."}
                }){Text("Save copy")}},dismissButton={TextButton(onClick={zipPrepared=null}){Text("Cancel")}})
        }
        zipNotice?.let{notice->
            AlertDialog(onDismissRequest={zipNotice=null},title={Text("ZIP archive")},text={Text(notice)},
                confirmButton={TextButton(onClick={zipNotice=null}){Text("Close")}})
        }
        var invitePrompt by remember { mutableStateOf(false) }
        var invitePending by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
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
                        com.universal.agent.core.CalendarInvite.Result.Multiple -> inviteNotice="This file contains multiple events. Choose an invitation with a single event."
                        com.universal.agent.core.CalendarInvite.Result.Invalid -> inviteNotice="Could not read a valid calendar invitation."
                    }
                }
            }else if(pending)inviteNotice="File selection canceled."
        }
        if(invitePrompt)AlertDialog(onDismissRequest={invitePrompt=false},title={Text("Read calendar invitation")},
            text={Text("Choose a downloaded .ics file. Zerage will preview it without adding the event to your calendar or responding to the invitation.")},
            confirmButton={TextButton(onClick={
                invitePrompt=false;invitePending=true
                if(runCatching{invitePicker.launch(com.universal.agent.core.FileCompare.picker())}.isFailure){
                    invitePending=false;inviteNotice="Could not open the file picker."
                }
            }){Text("Choose invitation")}},dismissButton={TextButton(onClick={invitePrompt=false}){Text("Cancel")}})
        inviteRead?.let{v->
            AlertDialog(onDismissRequest={inviteRead=null},title={Text("Invitation preview")},text={Column(Modifier.verticalScroll(rememberScrollState())){
                Text(v.title)
                Text("Starts: "+v.start)
                v.end?.let{Text("Ends: "+it)}
                if(v.place!=null)Text("Location: "+v.place) else Text("No location specified.")
                v.notes.forEach{Text(it)}
                Text("No event was added and no response was sent.")
            }},confirmButton={TextButton(onClick={inviteRead=null}){Text("Close")}})
        }
        inviteNotice?.let{notice->
            AlertDialog(onDismissRequest={inviteNotice=null},title={Text("Calendar invitation")},text={Text(notice)},
                confirmButton={TextButton(onClick={inviteNotice=null}){Text("Close")}})
        }
        var mapPreview by remember { mutableStateOf<String?>(null) }
        var mapWebPreview by remember { mutableStateOf<String?>(null) }
        var mapNotice by remember { mutableStateOf<String?>(null) }
        mapPreview?.let{query->
            AlertDialog(onDismissRequest={mapPreview=null},title={Text("Search maps")},text={Column{
                Text(query)
                Text("If you confirm, Zerage sends only this search to your maps app. Zerage won’t read your location.")
            }},confirmButton={TextButton(onClick={
                mapPreview=null
                if(!com.universal.agent.core.MapLookup.open(this@MainActivity,query,web=false))mapWebPreview=query
            }){Text("Open in maps")}},dismissButton={TextButton(onClick={mapPreview=null}){Text("Cancel")}})
        }
        mapWebPreview?.let{query->
            AlertDialog(onDismissRequest={mapWebPreview=null},title={Text("Could not open a maps app")},
                text={Column{Text(query);Text("You can open the same search using a Google Maps web link.")}},
                confirmButton={TextButton(onClick={
                    mapWebPreview=null
                    if(!com.universal.agent.core.MapLookup.open(this@MainActivity,query,web=true))mapNotice="No app was found to open the web link."
                }){Text("Open Google Maps")}},dismissButton={TextButton(onClick={mapWebPreview=null}){Text("Cancel")}})
        }
        mapNotice?.let{notice->
            AlertDialog(onDismissRequest={mapNotice=null},title={Text("Search maps")},text={Text(notice)},
                confirmButton={TextButton(onClick={mapNotice=null}){Text("Close")}})
        }
        var photoTextPrompt by remember { mutableStateOf(false) }
        var photoTextPending by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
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
                        com.universal.agent.core.PhotoText.Result.Blank -> photoTextNotice="No readable text found. Try a clearer photo or a closer shot."
                        com.universal.agent.core.PhotoText.Result.Unreadable -> photoTextNotice="Could not read the image. Choose a PNG, JPEG or WebP up to 16 MiB."
                    }
                }
            }else if(pending)photoTextNotice="Image selection canceled."
        }
        if(photoTextPrompt)AlertDialog(onDismissRequest={photoTextPrompt=false},title={Text("Read text from a photo")},
            text={Text("Choose an image. Zerage reads the text on your phone without sending the image to Groq.")},
            confirmButton={TextButton(onClick={
                photoTextPrompt=false;photoTextPending=true
                if(runCatching{photoTextPicker.launch(com.universal.agent.core.PhotoText.picker())}.isFailure){
                    photoTextPending=false;photoTextNotice="Could not open the image picker."
                }
            }){Text("Choose image")}},dismissButton={TextButton(onClick={photoTextPrompt=false}){Text("Cancel")}})
        if(photoTextBusy)AlertDialog(onDismissRequest={},title={Text("Reading image")},text={Text("Extracting text on your phone.")},confirmButton={})
        photoTextRead?.let{result->
            AlertDialog(onDismissRequest={photoTextRead=null},title={Text("Text from the photo")},
                text={Column(Modifier.verticalScroll(rememberScrollState())){
                    androidx.compose.foundation.text.selection.SelectionContainer{
                        Text(result.text,fontSize=22.sp)
                    }
                    if(result.shortened)Text("Showing the first 5,000 characters.")
                    Text("Check important details against the original photo.")
                }},confirmButton={TextButton(onClick={photoTextRead=null}){Text("Close")}})
        }
        photoTextNotice?.let{notice->
            AlertDialog(onDismissRequest={photoTextNotice=null},title={Text("Photo text")},text={Text(notice)},
                confirmButton={TextButton(onClick={photoTextNotice=null}){Text("Close")}})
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
                        com.universal.agent.core.AudioClip.Result.Outside -> clipNotice="Your selection extends beyond the end of the recording."
                        com.universal.agent.core.AudioClip.Result.Unsupported -> clipNotice="Could not trim the recording. Choose an M4A up to 20 MiB with one AAC audio track."
                    }
                }
            }else if(range!=null)clipNotice="Recording selection canceled."
        }
        val clipSave=androidx.activity.compose.rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("audio/mp4")){dest->
            val pending=clipSavePending
            clipSavePending=null
            if(pending!=null && dest!=null){
                clipBusy=true
                clipScope.launch{
                    val ok=withContext(Dispatchers.IO){com.universal.agent.core.PhotoCopy.writeBytes(contentResolver,pending.first,dest,pending.second)}
                    clipBusy=false
                    clipNotice=if(ok)"Audio clip saved as a separate M4A file." else "Could not save the copy. The original recording was not overwritten."
                }
            }else if(pending!=null)clipNotice="Save canceled."
        }
        clipPrompt?.let{range->
            AlertDialog(onDismissRequest={clipPrompt=null},title={Text("Trim audio recording")},
                text={Column{Text(range.label());Text("Choose an M4A (AAC) recording. Zerage won’t change or send the original.")}},
                confirmButton={TextButton(onClick={
                    clipPrompt=null
                    clipInput=range
                    if(runCatching{clipOpen.launch(com.universal.agent.core.AudioClip.picker())}.isFailure){
                        clipInput=null;clipNotice="Could not open the file picker."
                    }
                }){Text("Choose recording")}},
                dismissButton={TextButton(onClick={clipPrompt=null}){Text("Cancel")}})
        }
        clipReady?.let{ready->
            AlertDialog(onDismissRequest={clipReady=null},title={Text("Audio clip ready")},
                text={Text("The cut aligns with AAC frame boundaries. The original file is unchanged.")},
                confirmButton={TextButton(onClick={
                    clipReady=null;clipSavePending=ready
                    if(runCatching{clipSave.launch("orbit-audio-clip.m4a")}.isFailure){clipSavePending=null;clipNotice="Could not open the save dialog."}
                }){Text("Save copy")}},dismissButton={TextButton(onClick={clipReady=null}){Text("Cancel")}})
        }
        clipNotice?.let{notice->
            AlertDialog(onDismissRequest={clipNotice=null},title={Text("Audio recording")},text={Text(notice)},
                confirmButton={TextButton(onClick={clipNotice=null}){Text("Close")}})
        }
        var screenDimming by remember { mutableStateOf<List<String>?>(null) }
        screenDimming?.let{rows->
            AlertDialog(onDismissRequest={screenDimming=null},title={Text("Why might the screen be dim?")},
                text={Column{rows.forEach{Text(it)}}},confirmButton={TextButton(onClick={screenDimming=null}){Text("Close")}})
        }
        var batteryTemperatureReport by remember { mutableStateOf<String?>(null) }
        batteryTemperatureReport?.let{result->
            AlertDialog(onDismissRequest={batteryTemperatureReport=null},title={Text("Battery temperature")},text={Column{
                Text(result)
                Text("This reading is for the battery. It does not show the CPU temperature or explain why the device is warm.")
            }},confirmButton={TextButton(onClick={batteryTemperatureReport=null}){Text("Close")}})
        }
        var keyboardReport by remember { mutableStateOf<String?>(null) }
        keyboardReport?.let{result->
            AlertDialog(onDismissRequest={keyboardReport=null},title={Text("Current on-screen keyboard")},text={Column{
                Text(result)
                Text("Zerage did not change the keyboard or read what you typed.")
            }},confirmButton={TextButton(onClick={keyboardReport=null}){Text("Close")}})
        }
        var scanQrPrompt by remember { mutableStateOf(false) }
        var scanQrBusy by remember { mutableStateOf(false) }
        var scanQrPending by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
        var scanQrOutput by remember { mutableStateOf<Pair<String,String>?>(null) }
        val scanQrScope=rememberCoroutineScope()
        val scanQrPicker=androidx.activity.compose.rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()){activity->
            val pending=scanQrPending
            scanQrPending=false
            val uri=activity.data?.data?.takeIf{activity.resultCode==android.app.Activity.RESULT_OK}
            if(pending){
                if(uri==null)scanQrOutput="QR scan canceled" to "No image was opened."
                else{
                    scanQrBusy=true
                    scanQrScope.launch{
                        val result=withContext(Dispatchers.IO){com.universal.agent.core.ScreenshotQr.read(contentResolver,uri)}
                        scanQrBusy=false
                        scanQrOutput=when(result){
                            is com.universal.agent.core.ScreenshotQr.Result.Text -> "QR code contents" to result.content
                            com.universal.agent.core.ScreenshotQr.Result.NoCode -> "No QR code found" to "Choose a screenshot that shows the entire code."
                            com.universal.agent.core.ScreenshotQr.Result.Multiple -> "Multiple QR codes found" to "Choose an image containing only the code you want to read."
                            com.universal.agent.core.ScreenshotQr.Result.UnsafeText -> "Could not display QR code contents" to "The code is too long or contains characters that alter how the text appears."
                            com.universal.agent.core.ScreenshotQr.Result.InvalidImage -> "Could not read the image" to "Choose a PNG, JPEG or WebP image up to 16 MB."
                        }
                    }
                }
            }
        }
        if(scanQrPrompt)AlertDialog(onDismissRequest={scanQrPrompt=false},title={Text("Read a QR code from a screenshot")},
            text={Text("Choose one screenshot or photo. Zerage reads the QR code on your phone without opening any links.")},
            confirmButton={TextButton(onClick={
                scanQrPrompt=false
                scanQrPending=true
                if(runCatching{scanQrPicker.launch(com.universal.agent.core.ScreenshotQr.picker())}.isFailure){
                    scanQrPending=false
                    scanQrOutput="Could not open the image picker" to "No files were read."
                }
            }){Text("Choose image")}},dismissButton={TextButton(onClick={scanQrPrompt=false}){Text("Cancel")}})
        scanQrOutput?.let{(title,content)->
            AlertDialog(onDismissRequest={scanQrOutput=null},title={Text(title)},text={Column(Modifier.verticalScroll(rememberScrollState())){
                Text(content)
                if(title=="QR code contents")Text("The code is displayed as plain text. No link was opened.")
            }},confirmButton={TextButton(onClick={scanQrOutput=null}){Text("Close")}})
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
                    compareResult="Comparison canceled" to "No files were changed."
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
                            com.universal.agent.core.FileCompare.Result.IDENTICAL -> "The two files have identical contents"
                            com.universal.agent.core.FileCompare.Result.DIFFERENT -> "The two files have different contents"
                            com.universal.agent.core.FileCompare.Result.SAME_SELECTION -> "You selected the same file twice"
                            com.universal.agent.core.FileCompare.Result.TOO_LARGE -> "File too large to compare"
                            com.universal.agent.core.FileCompare.Result.UNREADABLE -> "Could not compare the files"
                        }
                        val detail=if(result==com.universal.agent.core.FileCompare.Result.TOO_LARGE)
                            "Choose two files of 16 MiB or less each."
                        else "Zerage did not change, delete or send the files."
                        compareResult=title to detail
                    }
                }else closeCompare()
            }
        }
        if(compareStep!=0){
            val step=compareStep
            val button=if(step==1)"Choose first file" else "Choose second file"
            AlertDialog(onDismissRequest={closeCompare()},title={Text("Compare two files")},
                text={Text(if(step==1)"Zerage reads and compares both files on this phone. The files stay unchanged."
                    else "First file selected. Now choose the second file.")},
                confirmButton={TextButton(onClick={
                    compareStep=0
                    comparePending=step
                    if(runCatching{comparisonPicker.launch(com.universal.agent.core.FileCompare.picker())}.isFailure){
                        closeCompare()
                        compareResult="Could not open the file picker" to "No files were changed."
                    }
                }){Text(button)}},
                dismissButton={TextButton(onClick={closeCompare()}){Text("Cancel")}})
        }
        compareResult?.let{(title,details)->
            AlertDialog(onDismissRequest={compareResult=null},title={Text(title)},text={Text(details)},
                confirmButton={TextButton(onClick={compareResult=null}){Text("Close")}})
        }
        var appVersion by remember { mutableStateOf<com.universal.agent.core.InstalledAppVersion.Report?>(null) }
        var appVersionNotice by remember { mutableStateOf<String?>(null) }
        appVersion?.let{report->
            AlertDialog(onDismissRequest={appVersion=null},title={Text("${report.label} version")},
                text={Column{
                    Text(if(report.version!=null)"Installed version: ${report.version}" else "Could not read the installed version name.")
                    Text("This is the version installed on your phone. Zerage did not check the store for updates.")
                }},
                confirmButton={TextButton(onClick={appVersion=null}){Text("Close")}})
        }
        appVersionNotice?.let{msg->
            AlertDialog(onDismissRequest={appVersionNotice=null},title={Text("App version")},text={Text(msg)},
                confirmButton={TextButton(onClick={appVersionNotice=null}){Text("Close")}})
        }
        var contactPreview by remember { mutableStateOf<com.universal.agent.core.ContactDraft.Draft?>(null) }
        var contactNotice by remember { mutableStateOf<String?>(null) }
        contactPreview?.let{draft->
            AlertDialog(onDismissRequest={contactPreview=null},title={Text("Contact draft")},
                text={Column{
                    Text(draft.name)
                    Text(draft.phone)
                    Text("Zerage fills in the new contact form. The contact is added only when you tap Save.")
                }},
                confirmButton={TextButton(onClick={
                    contactPreview=null
                    if(!com.universal.agent.core.ContactDraft.open(this@MainActivity,draft))
                        contactNotice="Could not open a compatible Contacts app. No contact was saved."
                }){Text("Open in Contacts")}},
                dismissButton={TextButton(onClick={contactPreview=null}){Text("Cancel")}})
        }
        contactNotice?.let{msg->
            AlertDialog(onDismissRequest={contactNotice=null},title={Text("Contact draft")},text={Text(msg)},
                confirmButton={TextButton(onClick={contactNotice=null}){Text("Close")}})
        }
        var linkQrReady by remember { mutableStateOf<Triple<String,String?,android.graphics.Bitmap>?>(null) }
        var linkQrSaving by remember { mutableStateOf<android.graphics.Bitmap?>(null) }
        var linkQrNote by remember { mutableStateOf<String?>(null) }
        var linkQrBusy by remember { mutableStateOf(false) }
        val linkQrScope=rememberCoroutineScope()
        val linkQrSaver=androidx.activity.compose.rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/png")){uri->
            val image=linkQrSaving
            linkQrSaving=null
            if(uri==null)linkQrNote="Saving the PNG was canceled."
            else if(image==null || uri.scheme!="content")linkQrNote="The QR code is not ready. Nothing was written."
            else{
                linkQrBusy=true
                linkQrScope.launch{
                    val ok=withContext(Dispatchers.IO){
                        runCatching {contentResolver.openOutputStream(uri,"wt")?.use{image.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)}==true}.getOrDefault(false)
                    }
                    linkQrBusy=false
                    linkQrNote=if(ok)"QR code saved as a PNG." else "Could not save the PNG."
                }
            }
        }
        linkQrReady?.let{(payload,domain,image)->
            AlertDialog(onDismissRequest={linkQrReady=null},title={Text(if(domain==null)"Text QR code" else "Link QR code")},
                text={Column(Modifier.verticalScroll(rememberScrollState())){
                    if(domain!=null)Text("Domain: "+domain)
                    Text(payload)
                    androidx.compose.foundation.Image(image.asImageBitmap(),contentDescription=if(domain==null)"QR code for the text" else "QR code for the link",
                        modifier=Modifier.fillMaxWidth().heightIn(max=270.dp))
                    Text(if(domain==null)"No text was sent. Anyone who scans the code can see the text." else "The link was neither opened nor sent.")
                }},
                confirmButton={TextButton(onClick={
                    linkQrReady=null
                    linkQrSaving=image
                    if(runCatching{linkQrSaver.launch(if(domain==null)"orbit-text-qr.png" else "orbit-link-qr.png")}.isFailure){
                        linkQrSaving=null;linkQrNote="Could not open Android’s save dialog."
                    }
                }){Text("Save PNG")}},
                dismissButton={TextButton(onClick={linkQrReady=null}){Text("Close")}})
        }
        linkQrNote?.let{msg->
            AlertDialog(onDismissRequest={linkQrNote=null},title={Text("QR code")},text={Text(msg)},
                confirmButton={TextButton(onClick={linkQrNote=null}){Text("Close")}})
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
                }){Text("Open settings")}},
                dismissButton={TextButton(onClick={lockPrivacy=null}){Text("Cancel")}})
        }
        if(lockPrivacyUnavailable)AlertDialog(onDismissRequest={lockPrivacyUnavailable=false},title={Text("Could not open notification settings")},
            text={Text("Search for lock screen notifications in Android settings. No settings were changed.")},
            confirmButton={TextButton(onClick={lockPrivacyUnavailable=false}){Text("Close")}})
        var capturePrompt by remember { mutableStateOf(false) }
        var captureBusy by remember { mutableStateOf(false) }
        var captureState by remember { mutableStateOf<Pair<String,String?>?>(null) }
        val captureScope=rememberCoroutineScope()
        val capturePicker=androidx.activity.compose.rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->
            if(uri==null)captureState="Photo selection canceled." to null
            else{
                captureBusy=true
                captureScope.launch{
                    val result=withContext(Dispatchers.IO){com.universal.agent.core.PhotoTakenTime.read(contentResolver,uri)}
                    captureBusy=false
                    captureState=when(result){
                        is com.universal.agent.core.PhotoTakenTime.Result.Known -> "Capture details: ${result.stamp.text}" to result.stamp.zone
                        com.universal.agent.core.PhotoTakenTime.Result.Missing -> "No valid capture date was found. The file date may differ from the capture date." to null
                        com.universal.agent.core.PhotoTakenTime.Result.Unreadable -> "Could not read this photo. Choose a JPEG up to 12 MB." to null
                    }
                }
            }
        }
        if(capturePrompt)AlertDialog(onDismissRequest={capturePrompt=false},title={Text("Photo capture date")},
            text={Text("Choose a JPEG. Zerage only checks the capture date and any recorded time zone offset. The file stays unchanged.")},
            confirmButton={TextButton(onClick={
                capturePrompt=false
                if(runCatching{capturePicker.launch(arrayOf("image/jpeg"))}.isFailure)
                    captureState="Could not open the Android photo picker." to null
            }){Text("Choose JPEG")}},
            dismissButton={TextButton(onClick={capturePrompt=false}){Text("Cancel")}})
        captureState?.let { (value,zone) ->
            AlertDialog(onDismissRequest={captureState=null},title={Text("Photo capture date")},
                text={Column{
                    Text(value)
                    if(zone!=null){
                        Text(zone)
                        Text("These details come from the photo’s metadata. They do not independently verify when the photo was taken.")
                    }
                }},
                confirmButton={TextButton(onClick={captureState=null}){Text("Close")}})
        }
        var backupCheck by remember { mutableStateOf<com.universal.agent.core.BackupCheck.Scope?>(null) }
        var backupFailure by remember { mutableStateOf(false) }
        backupCheck?.let{subject->
            val isPhone=subject==com.universal.agent.core.BackupCheck.Scope.PHONE
            val direct=isPhone && com.universal.agent.core.BackupCheck.hasDirect(this@MainActivity)
            AlertDialog(onDismissRequest={backupCheck=null},title={Text(subject.title)},
                text={Column(Modifier.verticalScroll(rememberScrollState())){
                    Text(subject.guide)
                    if(isPhone)Text(if(direct)"If the screen doesn’t open, search for Backup in Settings."
                        else "This device has no direct shortcut. In Settings, search for Backup.")
                    Text("Zerage won’t start a backup, restore data or change settings.")
                }},
                confirmButton={TextButton(onClick={
                    backupCheck=null
                    if(isPhone && !com.universal.agent.core.BackupCheck.openPhone(this@MainActivity))backupFailure=true
                }){Text(if(!isPhone)"Close" else if(direct)"Open backup settings" else "Open general settings")}},
                dismissButton={if(isPhone)TextButton(onClick={backupCheck=null}){Text("Cancel")}})
        }
        if(backupFailure)AlertDialog(onDismissRequest={backupFailure=false},title={Text("Could not open the backup screen")},
            text={Text("Search for Backup in your phone’s Settings app. No settings were changed.")},
            confirmButton={TextButton(onClick={backupFailure=false}){Text("Close")}})
        var permissionReport by remember { mutableStateOf<com.universal.agent.core.AppPermissionHelp.Report?>(null) }
        var permissionNotice by remember { mutableStateOf<String?>(null) }
        permissionReport?.let { report ->
            AlertDialog(onDismissRequest={permissionReport=null},title={Text("${report.target.label} • ${report.request.kind.label} permission")},
                text={Column(Modifier.verticalScroll(rememberScrollState())){
                    Text(report.state)
                    Text(report.guidance)
                    Text("Zerage won’t change permissions. You can manage them in Android settings.")
                }},
                confirmButton={TextButton(onClick={
                    permissionReport=null
                    if(!com.universal.agent.core.AppPermissionHelp.open(this@MainActivity,report))
                        permissionNotice="Could not open app info. No permissions were changed."
                }){Text("Open app info")}},
                dismissButton={TextButton(onClick={permissionReport=null}){Text("Cancel")}})
        }
        permissionNotice?.let{msg->
            AlertDialog(onDismissRequest={permissionNotice=null},title={Text("App permissions")},text={Text(msg)},
                confirmButton={TextButton(onClick={permissionNotice=null}){Text("Close")}})
        }
        var headphoneHelp by remember { mutableStateOf<com.universal.agent.core.HeadphoneHelp.Summary?>(null) }
        headphoneHelp?.let { result ->
            AlertDialog(onDismissRequest={headphoneHelp=null},title={Text("Headphones and media volume")},
                text={Column(Modifier.verticalScroll(rememberScrollState())){
                    Text("Outputs reported by Android: ${result.outputs}")
                    Text("Expected output for new media: ${result.route}")
                    Text("Media volume: ${result.volume}")
                    Text(result.advice)
                    Text("Zerage won’t play audio or change settings.")
                }},
                confirmButton={TextButton(onClick={headphoneHelp=null}){Text("Close")}})
        }
        var ringerHelp by remember { mutableStateOf<com.universal.agent.core.RingerHelp.Summary?>(null) }
        ringerHelp?.let { result ->
            AlertDialog(onDismissRequest={ringerHelp=null},title={Text("Why isn’t my phone ringing?")},
                text={Column {
                    Text("Ringer mode: "+result.mode)
                    Text("Ring volume: "+result.ring)
                    Text("Do Not Disturb: "+result.dnd)
                    Text(result.advice)
                }},
                confirmButton={TextButton(onClick={ringerHelp=null}){Text("Close")}})
        }
        var chargeHelp by remember { mutableStateOf<com.universal.agent.core.ChargeHelp.Summary?>(null) }
        chargeHelp?.let { charge ->
            AlertDialog(onDismissRequest={chargeHelp=null},title={Text("Charging status")},
                text={Column {
                    charge.percent?.let{Text("Battery: "+it+"%")}
                    Text(charge.finding)
                    Text(charge.next)
                }},
                confirmButton={TextButton(onClick={chargeHelp=null}){Text("Close")}})
        }
        var internetHelp by remember { mutableStateOf<com.universal.agent.core.InternetHelp.Summary?>(null) }
        internetHelp?.let { result ->
            AlertDialog(onDismissRequest={internetHelp=null},title={Text("Internet connection")},
                text={Column {
                    Text(result.finding)
                    Text(result.next)
                    Text("Zerage did not change your connection or send an external test request.")
                }},
                confirmButton={TextButton(onClick={internetHelp=null}){Text("Close")}})
        }
        var deviceStatus by remember { mutableStateOf<List<Pair<String,String>>?>(null) }
        deviceStatus?.let { rows ->
            AlertDialog(onDismissRequest={deviceStatus=null},title={Text("Phone status")},
                text={Column {
                    rows.forEach { (label, value) -> Text("$label: $value") }
                    Text("Connection details reflect Android’s most recent check.")
                }},
                confirmButton={TextButton(onClick={deviceStatus=null}){Text("Close")}})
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
                }){ Text("Open settings") } },
                dismissButton={ TextButton(onClick={settingsPage=null}){Text("Cancel")} }
            )
        }
        if(settingsUnavailable) AlertDialog(
            onDismissRequest={settingsUnavailable=false},
            title={Text("Could not open this settings page")},
            text={Text("Zerage could not access the requested Android settings page on this device. No settings were changed.")},
            confirmButton={TextButton(onClick={settingsUnavailable=false}){Text("OK")}}
        )
        if (privateStop) AlertDialog(
            onDismissRequest = { privateStop = false },
            title = { Text("No text was sent to Groq") },
            text = { Text("Zerage couldn’t handle this request locally or send it safely. Try rephrasing it without private information, links or codes.") },
            confirmButton = { TextButton(onClick = { privateStop = false }) { Text("OK") } }
        )
        if (fontHelp) AlertDialog(
            onDismissRequest = { fontHelp = false },
            title = { Text("How to make text larger") },
            text = { Text(checkNotNull(com.universal.agent.core.GroqIntent.HELP_FONT.guidance)) },
            confirmButton = { TextButton(onClick = { fontHelp = false }) { Text("OK") } }
        )
        localHelp?.let { instructions ->
            AlertDialog(onDismissRequest = { localHelp = null },
                title = { Text("How it works") }, text = { Text(instructions) },
                confirmButton = { TextButton(onClick = { localHelp = null }) { Text("OK") } })
        }
        fun appConsent(command: String, hint: com.universal.agent.core.GroqAppHint? = null) =
            PendingAppConsent(command,AgentController.accessSession.current.value,settings.providerId,settings.providerLabel,settings.model,hint)
        fun canStartApprovedApp(approved: PendingAppConsent): Boolean =
            AgentController.accessSession.current.value == approved.authorization &&
                (approved.binding?.let { it.appSettings(settings) != null }
                    ?: (settings.providerId == approved.providerId && settings.model == approved.model)) &&
                AgentAccessibilityService.instance?.unlocked() == true &&
                AgentAccessibilityService.instance?.agentInForeground() == true
        pendingGroqFallback?.let { approved ->
            val effective=approved.binding?.appSettings(settings) ?: settings.takeIf {approved.binding==null}
            com.universal.agent.ui.CloudTaskApproval(approved.providerLabel, approved.command, dismiss = { pendingGroqFallback = null },
                groqFallback = true, appHint = approved.appHint, reviewedHandoff = approved.binding != null, imageModel=approved.model,
                visionAvailable=effective?.let(com.universal.agent.grok.ProviderFactory::visionSupported)==true,
                imageEnabled=true) { pkg, automatic, reuseImages, liveLayout ->
                pendingGroqFallback = null
                if (canStartApprovedApp(approved)) {
                    AgentController.start(this@MainActivity, approved.command, cloud = true, targetPackage = pkg, groqAppFallback = true, appProvider = approved.binding, automaticAppSteps = automatic, reuseTaskImages = reuseImages, shareLiveLayout = liveLayout)
                } else AgentState.log("The provider, model or session changed. Review the task again. No app screen was shared.")
            }
        }
        pendingScope?.let { approved ->
            com.universal.agent.ui.CloudTaskApproval(approved.providerLabel, approved.command, dismiss = { pendingScope = null },
                reviewedHandoff = true, imageModel=approved.model,
                visionAvailable=com.universal.agent.grok.ProviderFactory.visionSupported(settings),
                imageEnabled=true) { pkg, automatic, reuseImages, liveLayout ->
                pendingScope = null
                if (canStartApprovedApp(approved)) {
                    val reviewed = com.universal.agent.core.ReviewedAppControl.eligible(approved.command,pkg)
                    val binding = if (reviewed) com.universal.agent.core.CloudTaskBinding(approved.providerId,approved.model) else null
                    AgentController.start(this@MainActivity,approved.command,cloud=true,targetPackage=pkg,
                        groqAppFallback=reviewed,appProvider=binding,directReviewedApp=reviewed,automaticAppSteps=automatic,reuseTaskImages=reuseImages,shareLiveLayout=liveLayout)
                } else AgentState.log("The provider, model or session changed. Review the task again. No app screen was shared.")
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
                confirmButton = { TextButton(onClick = { textOutput = null }) { Text("Close") } }
            )
        }
        if(showTextHelp) AlertDialog(
            onDismissRequest={showTextHelp=false},
            title={Text(com.universal.agent.core.LocalTextTools.helpTitle)},
            text={Text(com.universal.agent.core.LocalTextTools.help)},
            confirmButton={TextButton(onClick={showTextHelp=false}){Text("Edit request")}}
        )
        if (rejectedList) AlertDialog(
            onDismissRequest = { rejectedList = false },
            title = { Text(com.universal.agent.core.LightPlan.rejectedListTitle) },
            text = { Text(com.universal.agent.core.LightPlan.listInstructions) },
            confirmButton = { TextButton(onClick = { rejectedList = false }) { Text("Edit request") } }
        )
        if (needsConnection) AlertDialog(
            onDismissRequest = { needsConnection = false },
            title = { Text(if(settings.hasSavedProviderKey) "This task needs a connection" else "No API key for ${settings.providerLabel}") },
            text = { Text("Check your ${settings.providerLabel} API key and permissions in Settings. Tasks like “Is Wi-Fi on?” work offline.") },
            confirmButton = { TextButton(onClick = { needsConnection = false; page = 1 }) { Text("Settings") } },
            dismissButton = { TextButton(onClick = { needsConnection = false }) { Text("Cancel") } }
        )
        fun launchNamedApp(rawCommand: String): Boolean {
            if (AgentState.running.value || isFinishing || isDestroyed) return false
            val pm = packageManager
            val result = com.universal.agent.core.LocalAppLaunch.resolve(rawCommand) {
                pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
                    .mapNotNull { entry ->
                        val pkg = entry.activityInfo.packageName
                        if (pkg == packageName || !entry.activityInfo.exported) null
                        else com.universal.agent.core.LocalAppLaunch.Target(pkg, entry.loadLabel(pm).toString())
                    }
            }
            when (result) {
                is com.universal.agent.core.LocalAppLaunch.Resolution.Open -> {
                    val intent = pm.getLaunchIntentForPackage(result.target.pkg)
                    if (intent == null || runCatching { startActivity(intent) }.isFailure)
                        android.widget.Toast.makeText(this@MainActivity, "Couldn't open that app.",
                            android.widget.Toast.LENGTH_SHORT).show()
                    return true
                }
                com.universal.agent.core.LocalAppLaunch.Resolution.Ambiguous -> {
                    android.widget.Toast.makeText(this@MainActivity,
                        "More than one app has that name. Enter the package name to choose one.",
                        android.widget.Toast.LENGTH_LONG).show()
                    return true
                }
                com.universal.agent.core.LocalAppLaunch.Resolution.NotMatched -> return false
            }
        }
        fun submitOrbitCommand(rawCommand: String, previewOnly: Boolean = false) {
                val input = if (previewOnly) rawCommand else com.universal.agent.core.CommandCatalog.canonical(
                    com.universal.agent.ui.QuickTask.canonical(rawCommand)
                )
                if (!previewOnly && (com.universal.agent.core.ScopedSearchCommand.parse(rawCommand) != null ||
                        com.universal.agent.core.ScopedAppChange.parse(rawCommand) != null ||
                        com.universal.agent.core.ScopedReversibleChange.parse(rawCommand) != null)) {
                    if (settings.groqTextReady && settings.directGroqAvailableForResearch && settings.cloudConsent &&
                        settings.billingConfirmed) pendingGroqFallback = appConsent(rawCommand)
                    else needsConnection = true
                    return
                }
                val command=com.universal.agent.core.EverydayWording.rewrite(input)
                val route = if (previewOnly) TaskRouting.previewRoute(command) ?: return
                    else TaskRouting.choose(command, settings.plannerReady, settings.agentReady, settings.directGroqPlanner,
                        groqFirst = settings.groqTextReady)
                when (route) {
                    TaskRouting.Route.GROQ_FIRST -> AgentController.start(this@MainActivity, command, cloud = false,
                        groqFirst = true, onLocalPreview = { example ->
                            if (!isFinishing && !isDestroyed && lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED))
                                submitOrbitCommand(example, previewOnly = true)
                        }, onScopedGroqTask = { handoff ->
                            if (!isFinishing && !isDestroyed) {
                                handoff.binding.appSettings(settings)?.let { provider ->
                                    pendingGroqFallback = PendingAppConsent(
                                        command, AgentController.accessSession.current.value,
                                        provider.providerId, provider.providerLabel, provider.model,
                                        handoff.appHint, handoff.binding
                                    )
                                }
                            }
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
                        else dialNotice="Enter one number. Short codes, asterisks, hash signs and extensions aren’t supported."
                    }
                    TaskRouting.Route.DAILY_ALARM -> {
                        val alarm=com.universal.agent.core.DailyAlarm.parse(command)
                        if(alarm!=null)dailyAlarmDraft=alarm to alarm.preview(java.time.ZonedDateTime.now())
                        else dailyAlarmError="Enter a specific time, such as 7 AM or 19:00."
                    }
                    TaskRouting.Route.APP_NOTIFICATION_HELP -> {
                        val request=com.universal.agent.core.AppNotificationHelp.parse(command)
                        if(request!=null){
                            val matches=com.universal.agent.core.AppNotificationHelp.resolve(request,
                                com.universal.agent.core.AppNotificationHelp.visibleApps(this@MainActivity))
                            if(matches.size==1)appNotificationDraft=request to matches.single()
                            else appNotificationStatus=if(matches.isEmpty())
                                "No matching app was found. Enter the exact name shown on your home screen."
                                else "Multiple apps share this name. No settings were opened."
                        }
                    }
                    TaskRouting.Route.DAILY_TIMER -> {
                        val t=com.universal.agent.core.DailyTimer.parse(command)
                        if(t!=null)dailyTimerDraft=t
                        else dailyTimerError="Enter a single duration between 1 second and 60 minutes."
                    }
                    TaskRouting.Route.PDF_SLICE -> if(!sliceBusy && sliceReading==null && sliceSaving==null){
                        val p=com.universal.agent.core.PdfSlice.parse(command)
                        if(p!=null)slicePrompt=p
                        else sliceMessage="Enter up to five distinct page numbers in the order you want them."
                    }
                    TaskRouting.Route.MULTI_PHOTO_PDF -> if(!pdfBusy && !addingPdfPage && pdfPending==null){pdfPages=emptyList();pdfPageNotice=null}
                    TaskRouting.Route.PHOTO_PDF -> if(!pdfBusy && !pdfReading && pdfPending==null)pdfPrompt=true
                    TaskRouting.Route.PHOTO_COPY -> {
                        if(!photoBusy && photoPending==null && photoSaving==null) {
                            val cap=com.universal.agent.core.PhotoCopy.limit(command)
                            if(cap!=null)photoPrompt=cap
                            else photoMessage="Enter a value between 320 and 1,600 pixels for the longest side."
                        }
                    }
                    TaskRouting.Route.ATTACHMENT_LIMIT -> {
                        if(!limitBusy && limitPending==null) {
                            val check=com.universal.agent.core.AttachmentLimit.parse(command)
                            if(check!=null)limitPrompt=check
                            else limitError="Enter a limit such as 5 MB or 2.5 MB. Don’t use thousands separators."
                        }
                    }
                    TaskRouting.Route.IMAGE_FACTS -> {
                        if(com.universal.agent.core.ImageFacts.accepts(command)){
                            if(!imagePickPending && !imageBusy)imagePrompt=true
                        }else imageInfo="Specify that you want to check photo dimensions, then choose one photo."
                    }
                    TaskRouting.Route.TEXT_READER -> {
                        if(com.universal.agent.core.TextFileReader.accepts(command)){
                            if(!readPickPending && !readingFile)readPrompt=true
                        }else readInfo="Ask to open a text file in large print, then select the file."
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
                        if(q==null)parcelNote="Check the carrier and tracking code. Zerage supports PTT, Yurtiçi Kargo and Aras Kargo."
                        else{parcelCopied=false;parcelPreview=q}
                    }
                    TaskRouting.Route.LOCAL_REMINDER -> {
                        if(!reminderBusy){
                            if(com.universal.agent.core.LocalReminder.isStatus(command)){
                                val current=com.universal.agent.core.LocalReminder.pending(this@MainActivity)
                                reminderNote=if(current==null)"No Zerage reminder is pending." else "Pending reminder: "+current
                            }else if(com.universal.agent.core.LocalReminder.isCancel(command)){
                                val current=com.universal.agent.core.LocalReminder.pending(this@MainActivity)
                                if(current==null)reminderNote="No Zerage reminder is pending."
                                else wantsReminderCancel=current
                            }else{
                                val q=com.universal.agent.core.LocalReminder.parse(command)
                                if(q==null)reminderNote="Include a title and a delay between 5 seconds and 24 hours."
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
                            if(request==null)groceryError="Enter the items to add to your shopping list."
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
                                    if(rows==null)groceryError="Could not read or save the list. You can keep up to 60 items."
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
                        if(query==null)mapNotice="Enter a place name and, if needed, the city."
                        else mapPreview=query
                    }
                    TaskRouting.Route.PHOTO_TEXT -> {
                        if(!photoTextBusy && !photoTextPending){photoTextRead=null;photoTextNotice=null;photoTextPrompt=true}
                    }
                    TaskRouting.Route.AUDIO_CLIP -> {
                        if(!clipBusy && clipInput==null && clipSavePending==null){
                            val range=com.universal.agent.core.AudioClip.parse(command)
                            if(range==null)clipNotice="Enter a valid range of up to 2 minutes."
                            else clipPrompt=range
                        }
                    }
                    TaskRouting.Route.SCREEN_DIMMING -> {
                        screenDimming=com.universal.agent.core.ScreenDimming.read(this@MainActivity)
                    }
                    TaskRouting.Route.BATTERY_TEMPERATURE_REPORT -> {
                        batteryTemperatureReport=runCatching{
                            com.universal.agent.core.BatteryStatus.read(this@MainActivity,com.universal.agent.core.PhoneTask.Action.BATTERY_TEMPERATURE)
                        }.getOrDefault("Android could not verify the battery temperature.")
                    }
                    TaskRouting.Route.CURRENT_KEYBOARD -> {
                        val label=com.universal.agent.core.CurrentKeyboard.read(this@MainActivity)
                        keyboardReport=if(label!=null)"Currently selected: "+label else "Could not verify the current on-screen keyboard."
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
                            else appVersionNotice=if(matches.isEmpty())"No matching app was found. Enter the exact name shown on your home screen."
                                else "Multiple apps share this name. None was selected."
                        }
                    }
                    TaskRouting.Route.CONTACT_DRAFT -> {
                        val draft=com.universal.agent.core.ContactDraft.parse(command)
                        if(draft!=null)contactPreview=draft
                        else contactNotice="Enter one name and one number separated by a vertical bar (|)."
                    }
                    TaskRouting.Route.LINK_QR, TaskRouting.Route.TEXT_QR -> if(!linkQrBusy && linkQrSaving==null) {
                        val isTextQr=com.universal.agent.core.TextQr.isRequest(command)
                        val target=if(isTextQr)null else com.universal.agent.core.LinkQr.parse(command)
                        val literal=if(isTextQr)com.universal.agent.core.TextQr.payload(command) else target?.url
                        if(literal==null)linkQrNote=if(isTextQr)"Enter a short message to turn into a QR code."
                            else "Enter one HTTPS link without embedded credentials, such as https://example.org."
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
                                if(bitmap==null)linkQrNote="Could not create the QR code." else linkQrReady=Triple(literal,target?.domain,bitmap)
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
                            else permissionNotice=if(found.isEmpty())"No matching app was found. Enter the exact name shown on your home screen."
                                else "Multiple apps share this name. No app settings were opened."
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
                    TaskRouting.Route.SCOPED_APP -> pendingScope = appConsent(command)
                    TaskRouting.Route.FORMAT_REJECTED -> rejectedList = true
                    TaskRouting.Route.UNAVAILABLE -> needsConnection = true
                }
        }
        com.universal.agent.ui.OrbitTaskScreen(settings,
            onStart = { submitOrbitCommand(it) }, onLocalLaunch = { launchNamedApp(it) },
            onCollectDailyRewards={useModel->AgentController.startDailyRewards(this@MainActivity,useModel)},
            onStop={AgentController.stop()},onReturn={moveTaskToBack(true)},
            onSettings={page=1},onTools={page=2},onAccessibility={startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))})
    }
    @Composable private fun LegacyHome(reopenSetup: () -> Unit,initialTab:Int,onBack:()->Unit) {
        var tab by remember(initialTab) { mutableIntStateOf(initialTab) }
        SideEffect { if(tab>0) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE) else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            Column(Modifier.padding(horizontal=24.dp, vertical=20.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                TextButton(onClick=onBack){Text("‹  Zerage",style=MaterialTheme.typography.titleLarge)}
            }
            Row(Modifier.fillMaxWidth().padding(horizontal=16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Task", "Settings", "Tools").forEachIndexed { i, label -> FilterChip(selected = tab==i, onClick={if(i==0)onBack() else tab=i}, label={Text(label)}) }
            }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                if(tab == 1) {
                    Text("Connection and privacy", style=MaterialTheme.typography.titleLarge)
                    ApiSettings()
                    HorizontalDivider()
                    Button(onClick={startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))}) {Text("Android control service")}
                    HorizontalDivider()
                    run {
                        var shizukuState by remember { mutableStateOf(com.universal.agent.vd.ShizukuBridge.state(this@MainActivity)) }
                        var vdEnabled by remember { mutableStateOf(settings.backgroundDisplayEnabled) }
                        DisposableEffect(Unit) {
                            val permListener = rikka.shizuku.Shizuku.OnRequestPermissionResultListener { _, _ ->
                                shizukuState = com.universal.agent.vd.ShizukuBridge.state(this@MainActivity)
                            }
                            runCatching { rikka.shizuku.Shizuku.addRequestPermissionResultListener(permListener) }
                            onDispose {
                                runCatching { rikka.shizuku.Shizuku.removeRequestPermissionResultListener(permListener) }
                            }
                        }
                        Text("Background display", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Run tasks on a separate virtual screen while you keep using your phone. Optional — requires Shizuku.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Shizuku: ${shizukuState.label}", style = MaterialTheme.typography.bodyMedium)
                            TextButton(onClick = {
                                shizukuState = com.universal.agent.vd.ShizukuBridge.state(this@MainActivity)
                            }) { Text("Refresh") }
                        }
                        when (shizukuState) {
                            com.universal.agent.vd.ShizukuBridge.State.NOT_INSTALLED -> {
                                Button(onClick = { com.universal.agent.vd.ShizukuBridge.openInstallPage(this@MainActivity) }) {
                                    Text("Install Shizuku")
                                }
                            }
                            com.universal.agent.vd.ShizukuBridge.State.STOPPED -> {
                                OutlinedButton(onClick = { com.universal.agent.vd.ShizukuBridge.openShizukuApp(this@MainActivity) }) {
                                    Text("Open Shizuku")
                                }
                            }
                            com.universal.agent.vd.ShizukuBridge.State.NEEDS_PERMISSION -> {
                                Button(onClick = { com.universal.agent.vd.ShizukuBridge.requestPermission() }) {
                                    Text("Grant Shizuku permission")
                                }
                            }
                            com.universal.agent.vd.ShizukuBridge.State.READY -> {
                                Row(
                                    Modifier.fillMaxWidth().toggleable(
                                        value = vdEnabled,
                                        role = Role.Switch,
                                        onValueChange = {
                                            vdEnabled = it
                                            settings.backgroundDisplayEnabled = it
                                        }
                                    ),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text("Use background virtual display", style = MaterialTheme.typography.bodyMedium)
                                    Switch(checked = vdEnabled, onCheckedChange = null)
                                }
                            }
                        }
                    }
                    HorizontalDivider()
                    OutlinedButton(onClick={if(Build.VERSION.SDK_INT>=33) notifications.launch(Manifest.permission.POST_NOTIFICATIONS)}) { Text("Notification permission") }
                    OutlinedButton(onClick={folderPicker.launch(if(settings.treeUri.isNotBlank()) android.net.Uri.parse(settings.treeUri) else android.provider.DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:Documents"))}) {Text("Choose a folder")}
                    Text("File tools only work in the folder you choose. They cannot delete files. Uninstalling Zerage removes local settings and the API key. Documents created in your folder remain there.", style=MaterialTheme.typography.bodySmall)
                    OutlinedButton(onClick=reopenSetup) {Text("Open setup guide")}
                    var clearDialog by remember { mutableStateOf(false) }
                    OutlinedButton(onClick={clearDialog=true}) {Text("Delete API key and local settings")}
                    if (clearDialog) {
                        val scope = rememberCoroutineScope()
                        var clearing by remember { mutableStateOf(false) }
                        var failed by remember { mutableStateOf(false) }
                        AlertDialog(
                            onDismissRequest = { if (!clearing) clearDialog = false },
                            title = { Text("Delete local data") },
                            text = { Text(if (failed) "Some local data could not be deleted. Try again."
                                else "This will delete your API key, preferences, local workflows, task history and replay recordings.") },
                            confirmButton = {
                                TextButton(enabled = !clearing, onClick = {
                                    clearing = true
                                    AgentController.stop()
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
                                }) { Text(if (clearing) "Deleting…" else "Delete") }
                            },
                            dismissButton = { TextButton(enabled = !clearing, onClick = { clearDialog = false }) { Text("Cancel") } }
                        )
                    }
                } else {
                    RoutineControls()
                    HorizontalDivider()
                    Text("${ToolCatalog.all.size} available tools", style=MaterialTheme.typography.titleMedium)
                    ToolCatalog.all.forEach { def -> Text(def.name + "  ·  " + def.fields.keys.joinToString(), style=MaterialTheme.typography.bodySmall) }
                    HorizontalDivider()
                    Text("This version does not support real-time gameplay, root access, bypassing banking protections, private app data or on-device language models. Zerage captures screenshots using Android’s accessibility API on Android 11 and later, subject to your image permissions.", style=MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
    @Composable private fun ApiSettings() {
        var providerId by remember(settings.providerId) { mutableStateOf(settings.providerId) }
        val running by AgentState.running.collectAsState()
        Text("AI provider", style=MaterialTheme.typography.titleMedium)
        listOf("gemini" to "Gemini", "groq" to "Groq", "openrouter" to "OpenRouter", "typhoon" to "Typhoon AI", "zai" to "Z.ai", "claude" to "Claude", "xai" to "xAI Grok").chunked(2).forEach { providerRow ->
            Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                providerRow.forEach { (id,label) ->
                FilterChip(selected=providerId==id, enabled=!running, onClick={settings.providerId=id;providerId=id;AgentState.api.value="Provider selected • Test your connection"}, label={Text(label)})
                }
            }
        }
        Text("Gemini: aistudio.google.com; Groq: console.groq.com; OpenRouter: openrouter.ai; Typhoon: opentyphoon.ai; Z.ai: z.ai; Claude: platform.claude.com  •  xAI Grok: console.x.ai\nEach provider requires its own keys and models.",style=MaterialTheme.typography.bodySmall)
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
        var quotaFallback by remember {mutableStateOf(settings.acceptQuotaFallback)}
        var automaticImages by remember {mutableStateOf(settings.automaticTaskImages)}
        var busy by remember { mutableStateOf(false) }
        var models by remember { mutableStateOf<List<String>>(emptyList()) }
        val api by AgentState.api.collectAsState()
        val taskRunning by AgentState.running.collectAsState()
        Text(when (settings.providerId) { "claude" -> "Claude / Messages API"; "xai" -> "xAI Grok / Responses API"; else -> settings.providerLabel + " / Chat Completions API" }, style=MaterialTheme.typography.titleMedium)
        if (settings.catalogProvider) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = textFirst, enabled = !taskRunning && !busy,
                    onCheckedChange = { textFirst = it; settings.groqTextFirst = it; if (!it) AgentController.stop() },
                    modifier = Modifier.semantics { contentDescription = settings.providerLabel + " text interpretation" })
                Text(settings.providerLabel + " text interpretation")
            }
            Text("Zerage tries your phone first. If an eligible request isn’t recognized, Zerage asks before sending only its text to the selected provider. No screens or files are shared by this step.", style = MaterialTheme.typography.bodySmall)
            TextButton(enabled = !taskRunning && !busy, onClick = {
                com.universal.agent.core.VerifiedPhrases.clear(this@MainActivity)
                AgentState.api.value = "Saved queries cleared."
            }) { Text("Clear saved queries") }
        }
        if(!hasKey) Text("No API key is saved for ${settings.providerLabel}. Add one or select another configured provider. Local tasks still work.",style=MaterialTheme.typography.bodySmall)
        OutlinedTextField(value=key, onValueChange={key=it}, label={Text(if(hasKey) "New key (current key hidden)" else "${settings.providerLabel} API key")}, visualTransformation=PasswordVisualTransformation(), keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Password), singleLine=true, modifier=Modifier.fillMaxWidth())
        OutlinedTextField(value=model, onValueChange={model=it;settings.model=it;billing=settings.billingConfirmed;AgentState.api.value="Model changed • Test again"}, label={Text("Model")}, readOnly=settings.catalogProvider, enabled=!taskRunning && !busy, singleLine=true, modifier=Modifier.fillMaxWidth())
        if (settings.providerId in com.universal.agent.grok.QuotaFallbackPolicy.order) {
            val free = com.universal.agent.grok.QuotaFallbackPolicy.isFree(settings.providerId,model)
            Row(verticalAlignment=Alignment.CenterVertically) {
                Checkbox(checked=quotaFallback && free,enabled=free && !taskRunning && !busy,
                    onCheckedChange={ quotaFallback=it; settings.acceptQuotaFallback=it })
                Text("Use as a free quota backup")
            }
            Text("If another provider hits its limit, Zerage may send the command text here. App access asks separately. Requires a saved key and text permission.",style=MaterialTheme.typography.bodySmall)
        }
        if(settings.catalogProvider) {
            Text("Choose model",style=MaterialTheme.typography.bodyMedium)
            settings.modelOptions.forEach { id ->
                val label = if(settings.providerId=="zai") id + if(id==com.universal.agent.grok.ZaiCloud.PAID_MODEL) " (paid)" else " (free)" else id
                FilterChip(selected=model==id,enabled=!taskRunning && !busy,onClick={
                    settings.model=id; model=settings.model; billing=settings.billingConfirmed
                    AgentState.api.value="Model selected. Test your connection."
                },label={Text(label)})
            }
        }
        if(models.isNotEmpty()) {
            Text("Models available on your account. Test the connection to check compatibility.",style=MaterialTheme.typography.bodySmall)
            models.take(25).forEach { name -> TextButton(enabled=!taskRunning && !busy,onClick={model=name;settings.model=name;billing=settings.billingConfirmed;AgentState.api.value="Model selected • Test again"}) {Text(name)} }
        }
        Button(onClick={
            runCatching {
                settings.saveKey(key)
                key = ""
                hasKey = settings.readKey().isNotBlank()
                AgentState.api.value = "Key saved securely • Test your connection"
            }.onFailure { e ->
                android.util.Log.w("Orbit", "saveKey failed for ${settings.providerId}: ${e.javaClass.simpleName}: ${e.message}")
                AgentState.api.value = e.message?.takeIf { it.isNotBlank() } ?: "Could not save the key"
            }
        }, enabled=key.isNotBlank() && !busy) { Text("Save key securely") }
        if (api.isNotBlank()) Text(api, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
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
            }) { Text("Backup Groq keys (${backupCount ?: "—"}/8)") }
            if (showBackups) AlertDialog(
                onDismissRequest = { backupKey = ""; showBackups = false },
                title = { Text("Add a backup Groq key") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Keys are encrypted on this device. Keys from the same Groq organization share a quota.")
                        Text(backupCount?.let { "Saved backup keys: $it/8" } ?: "Could not read saved backup keys.")
                        OutlinedTextField(value = backupKey, onValueChange = { backupKey = it; backupError = "" },
                            label = { Text("New backup key") }, singleLine = true,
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
                            backupError = "Enter a valid Groq key."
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
                                backupError = if (added) "" else "This key is already saved."
                                if (added) {
                                    backupKey = ""
                                    AgentState.api.value = "Backup key saved and encrypted. The connection hasn’t been tested yet."
                                }
                            }.onFailure { backupError = "Could not save the backup key." }
                        }
                    }) { Text("Save backup key securely") }
                },
                dismissButton = { TextButton(onClick = { backupKey = ""; showBackups = false }) { Text("Close") } }
            )
        }
        Row {Checkbox(checked=consent,onCheckedChange={consent=it;settings.cloudConsent=it;if(!it)AgentController.stop()});Text("I agree to send requests and on-screen text to ${settings.providerLabel} for cloud tasks.",Modifier.padding(top=10.dp),style=MaterialTheme.typography.bodySmall)}
        Text(when(settings.providerId) {
            "gemini" -> "Use a Google AI Studio Gemini API key (starts with AIza or AQ.). Supports text and vision with generous free-tier limits."
            "groq" -> "Check Groq Console for your limits. The local counter does not show remaining quota."
            "zai" -> "Use a Z.ai general API key. The paid model is opt-in; Zerage never switches models automatically."
            "claude" -> "Use an Anthropic Console API key. Claude API usage may be billed separately."
            "typhoon" -> "Typhoon uses text and app accessibility labels, not screenshots. Zerage does not switch providers automatically."
            "openrouter" -> "Zerage uses only the selected free OpenRouter model. If unavailable, the task stops."
            else -> "Check xAI Console billing before using cloud tasks. The local counter does not prevent charges."
        },style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.secondary)
        Row {Checkbox(checked=billing,onCheckedChange={billing=it;settings.billingConfirmed=it;if(!it)AgentController.stop()});Text("I’ve checked the provider’s account details, limits and terms of use.",Modifier.padding(top=10.dp),style=MaterialTheme.typography.bodySmall)}
        if(com.universal.agent.grok.OrbitModels.vision(settings.providerId,model)) Row {Checkbox(checked=images,onCheckedChange={images=it;settings.imageConsent=it;if(!it){automaticImages=false;AgentController.stop()}});Text("Use image analysis when needed. Zerage asks before each capture by default.",Modifier.padding(top=10.dp),style=MaterialTheme.typography.bodySmall)}
        if(images && com.universal.agent.grok.OrbitModels.vision(settings.providerId,model)) Row {Checkbox(checked=automaticImages,onCheckedChange={automaticImages=it;settings.automaticTaskImages=it;if(!it)AgentController.stop()});Text("Send images without further approval during AI tasks I start. MCP sessions still require approval for each image.",Modifier.padding(top=10.dp),style=MaterialTheme.typography.bodySmall)}
        if(settings.providerId=="openrouter") Text("Zerage does not switch to a paid model.",style=MaterialTheme.typography.bodySmall)
        if(settings.providerId=="groq") Text("Zerage uses your selected Groq model and never switches models automatically.",style=MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            if(settings.providerId !in setOf("typhoon","zai","claude","gemini")) OutlinedButton(enabled=hasKey && !busy, onClick={busy=true;scope.launch{try{val available=ProviderFactory.create(settings).models();models=if(settings.catalogProvider) settings.modelOptions.filter { it in available }.also { check(it.isNotEmpty()) {"No compatible model is available on this account."} } else available;model=settings.model;AgentState.api.value="Model list loaded"}catch(e:Exception){AgentState.api.value=e.message?:"Connection error"}finally{busy=false}}}) {Text("Load models")}
            Button(enabled=hasKey && consent && billing && !busy && !taskRunning, onClick={
                busy=true;scope.launch {
                    try {
                        settings.requests++
                        val def=ToolCatalog.all.first{it.name=="get_device_info"}
                        val apiProvider=ProviderFactory.prepare(settings);model=settings.model
                        val response=apiProvider.respond(JSONArray().put(JSONObject().put("role","user").put("content","Call get_device_info. This is a tool protocol connectivity test.")),JSONArray().put(def.function()),"Return exactly one tool call.",JSONObject().put("type","function").put("name","get_device_info"))
                        val output=response.getJSONArray("output")
                        check((0 until output.length()).any{output.getJSONObject(it).optString("type")=="function_call" && output.getJSONObject(it).optString("name")=="get_device_info"}){"The model did not return a tool call"}
                        AgentState.api.value="Connected • Tool call verified ($model)"
                    }catch(e:Exception){AgentState.api.value=e.message?:"API test failed"}finally{busy=false}
                }
            }) {Text(if(busy) "Please wait…" else "Test connection")}
        }
        Text(api, style=MaterialTheme.typography.bodySmall)
        Text("Requests counted on this device: ${settings.requests}. Each task allows up to 120 steps. This counter does not show your remaining quota.",style=MaterialTheme.typography.bodySmall)
    }
}
