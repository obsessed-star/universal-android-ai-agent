package com.universal.agent.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.universal.agent.core.AgentController
import com.universal.agent.core.AgentState
import com.universal.agent.core.CommandCatalog
import com.universal.agent.security.AgentAccessMode
import com.universal.agent.storage.ChatMessage
import com.universal.agent.storage.SecureSettings
import kotlinx.coroutines.launch

private fun displayGoal(goal: String): String = CommandCatalog.display(QuickTask.display(goal))

@Composable
private fun DrawerRow(
    label: String,
    selected: Boolean = false,
    icon: @Composable (Color) -> Unit,
    onClick: () -> Unit
) {
    val bg = if (selected) ZeragePalette.BgRaised else Color.Transparent
    val fg = if (selected) ZeragePalette.TextPrimary else ZeragePalette.TextSecondary
    val iconColor = if (selected) ZeragePalette.TextPrimary else ZeragePalette.TextMuted
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(40.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .then(
                if (selected) Modifier.border(0.5.dp, ZeragePalette.BorderHairline, RoundedCornerShape(8.dp))
                else Modifier
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(Modifier.size(18.dp), contentAlignment = Alignment.Center) {
            icon(iconColor)
        }
        Text(
            text = label,
            fontSize = 14.sp,
            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun AssistantBubble(msg: ChatMessage) {
    var expanded by remember(msg.id) { mutableStateOf(false) }
    val dotColor = when {
        msg.status.equals("Verified", ignoreCase = true) -> ZeragePalette.SemanticOk
        msg.status.isNotBlank() && !msg.status.equals("Ready", ignoreCase = true) -> ZeragePalette.SemanticErr
        else -> null
    }
    val barColor = dotColor ?: ZeragePalette.BorderSubtle
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(end = 20.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .padding(top = 4.dp)
                    .width(2.dp)
                    .height(18.dp)
                    .background(barColor, RoundedCornerShape(1.dp))
            )
            Text(
                text = msg.text,
                modifier = Modifier
                    .weight(1f)
                    .semantics { liveRegion = LiveRegionMode.Polite },
                fontSize = 15.sp,
                lineHeight = 23.sp,
                color = ZeragePalette.TextPrimary
            )
        }
        if (msg.details.isNotEmpty() || dotColor != null) {
            Row(
                modifier = Modifier.padding(start = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (dotColor != null && msg.status.isNotBlank()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        StatusDot(color = dotColor, size = 5.dp)
                        Text(
                            text = msg.status,
                            fontSize = 12.sp,
                            color = ZeragePalette.TextMuted
                        )
                    }
                }
                if (msg.details.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable { expanded = !expanded }
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = if (expanded) "Hide" else "Details",
                            fontSize = 12.sp,
                            color = ZeragePalette.TextMuted
                        )
                        if (expanded) IconChevronUp(tint = ZeragePalette.TextMuted, size = 12.dp)
                        else IconChevronDown(tint = ZeragePalette.TextMuted, size = 12.dp)
                    }
                }
            }
        }
        if (expanded && msg.details.isNotEmpty()) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = ZeragePalette.BgDeep,
                border = BorderStroke(0.5.dp, ZeragePalette.BorderHairline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    msg.details.forEach { line ->
                        Text(
                            text = line,
                            fontSize = 11.sp,
                            lineHeight = 16.sp,
                            fontFamily = FontFamily.Monospace,
                            color = ZeragePalette.TextMuted
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun OrbitTaskScreen(
    settings: SecureSettings,
    onStart: (String) -> Unit,
    @Suppress("UNUSED_PARAMETER") onCollectDailyRewards: (Boolean) -> Unit,
    onStop: () -> Unit,
    onReturn: () -> Unit,
    onSettings: () -> Unit,
    @Suppress("UNUSED_PARAMETER") onTools: () -> Unit,
    onAccessibility: () -> Unit,
    onLocalLaunch: (String) -> Boolean = { false }
) {
    val running by AgentState.running.collectAsState()
    val connected by AgentState.connected.collectAsState()
    val context = androidx.compose.ui.platform.LocalContext.current
    var waitingForConnection by remember { mutableStateOf(false) }
    var pendingConnectionStart by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    fun permissionEnabled(): Boolean = android.provider.Settings.Secure.getString(
        context.contentResolver,
        android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
    ).orEmpty().split(':').any {
        android.content.ComponentName.unflattenFromString(it) == android.content.ComponentName(
            context,
            com.universal.agent.control.AgentAccessibilityService::class.java
        )
    }

    val status by AgentState.status.collectAsState()
    val threads by AgentState.threads.collectAsState()
    val activeThreadId by AgentState.activeThreadId.collectAsState()
    val activeMessages by AgentState.activeMessages.collectAsState()
    val accessMode by AgentController.accessMode.collectAsState()

    var permissionsMenu by remember { mutableStateOf(false) }
    var approveFullAccess by remember { mutableStateOf(false) }
    var command by rememberSaveable { mutableStateOf("") }
    var help by remember { mutableStateOf(false) }
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()

    fun submit(start: () -> Unit) {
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

    val connectionDotColor = when {
        running || waitingForConnection -> ZeragePalette.AccentAmber
        connected -> ZeragePalette.SemanticOk
        else -> ZeragePalette.SemanticErr
    }

    ModalNavigationDrawer(
        drawerState = drawer,
        drawerContent = {
            ModalDrawerSheet(
                drawerContainerColor = ZeragePalette.BgDeep,
                modifier = Modifier.width(276.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxHeight()
                        .safeDrawingPadding()
                        .padding(horizontal = 16.dp, vertical = 20.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        ZerageMark(size = 24.dp)
                        Text(
                            text = "Zerage",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = ZeragePalette.TextPrimary
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                    DrawerRow(
                        label = "New chat",
                        icon = { IconPlus(it) },
                        onClick = {
                            if (!running) {
                                pendingConnectionStart?.cancel()
                                command = ""
                                AgentState.startNewChat()
                            }
                            scope.launch { drawer.close() }
                        }
                    )
                    Spacer(Modifier.height(12.dp))
                    // Scrollable chat history
                    val historyScroll = rememberScrollState()
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .verticalScroll(historyScroll),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        threads.forEach { thread ->
                            val selected = thread.id == activeThreadId
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(38.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (selected) ZeragePalette.BgRaised else Color.Transparent)
                                    .clickable(enabled = !running) {
                                        AgentState.selectChat(thread.id)
                                        scope.launch { drawer.close() }
                                    }
                                    .padding(start = 12.dp, end = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = thread.title,
                                    modifier = Modifier.weight(1f),
                                    fontSize = 13.sp,
                                    fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                                    color = if (selected) ZeragePalette.TextPrimary else ZeragePalette.TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Box(
                                    modifier = Modifier
                                        .size(28.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .clickable(enabled = !running) { AgentState.deleteChat(thread.id) }
                                        .semantics { contentDescription = "Delete chat" },
                                    contentAlignment = Alignment.Center
                                ) {
                                    IconClose(tint = ZeragePalette.TextMuted, size = 12.dp)
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    HorizontalDivider(color = ZeragePalette.BorderHairline, thickness = 0.5.dp)
                    Spacer(Modifier.height(8.dp))
                    DrawerRow(
                        label = "Settings",
                        icon = { IconSettings(it) },
                        onClick = { scope.launch { drawer.close(); onSettings() } }
                    )
                }
            }
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(ZeragePalette.BgPage)
                .safeDrawingPadding()
                .imePadding()
        ) {
            // Top bar (56dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(role = Role.Button) { scope.launch { drawer.open() } }
                        .semantics { contentDescription = "Open menu" },
                    contentAlignment = Alignment.Center
                ) {
                    IconMenu(tint = ZeragePalette.TextSecondary, size = 18.dp)
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ZerageMark(size = 24.dp)
                    Text(
                        text = "Zerage",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = ZeragePalette.TextPrimary
                    )
                }
                Spacer(Modifier.weight(1f))
                Box {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = ZeragePalette.BgRaised,
                        border = BorderStroke(0.5.dp, ZeragePalette.BorderHairline),
                        modifier = Modifier
                            .height(32.dp)
                            .clickable { permissionsMenu = true }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            StatusDot(color = connectionDotColor, size = 6.dp)
                            Text(
                                text = accessMode.label,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = ZeragePalette.TextPrimary,
                                maxLines = 1
                            )
                            IconChevronDown(tint = ZeragePalette.TextMuted, size = 12.dp)
                        }
                    }
                    DropdownMenu(
                        expanded = permissionsMenu,
                        onDismissRequest = { permissionsMenu = false },
                        containerColor = ZeragePalette.BgRaised
                    ) {
                        AgentAccessMode.entries.forEach { mode ->
                            DropdownMenuItem(
                                text = { Text(mode.label, fontSize = 14.sp, color = ZeragePalette.TextPrimary) },
                                onClick = {
                                    permissionsMenu = false
                                    if (mode == AgentAccessMode.FULL && accessMode != mode) approveFullAccess = true
                                    else AgentController.changeAccessMode(mode)
                                }
                            )
                        }
                        if (accessMode != AgentAccessMode.DEFAULT || running) {
                            HorizontalDivider(color = ZeragePalette.BorderHairline, thickness = 0.5.dp)
                            DropdownMenuItem(
                                text = { Text("End session", fontSize = 14.sp, color = ZeragePalette.SemanticErr) },
                                onClick = {
                                    permissionsMenu = false
                                    AgentController.endAccessSession()
                                }
                            )
                        }
                    }
                }
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(role = Role.Button, onClick = onSettings)
                        .semantics { contentDescription = "Settings" },
                    contentAlignment = Alignment.Center
                ) {
                    IconSettings(tint = ZeragePalette.TextSecondary, size = 18.dp)
                }
            }
            HorizontalDivider(color = ZeragePalette.BorderHairline, thickness = 0.5.dp)

            // Main chat area
            val conversationScroll = rememberScrollState()
            LaunchedEffect(activeMessages.size, running) {
                if (activeMessages.isNotEmpty() || running) {
                    conversationScroll.animateScrollTo(conversationScroll.maxValue)
                }
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(conversationScroll)
                    .padding(horizontal = 20.dp, vertical = 20.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                if (activeMessages.isEmpty() && !running) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 140.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(18.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            Box(Modifier.width(36.dp).height(0.5.dp).background(ZeragePalette.BorderSubtle))
                            ZerageMark(size = 52.dp)
                            Box(Modifier.width(36.dp).height(0.5.dp).background(ZeragePalette.BorderSubtle))
                        }
                        Text(
                            text = "What can I do?",
                            fontSize = 24.sp,
                            lineHeight = 30.sp,
                            fontWeight = FontWeight.Medium,
                            color = ZeragePalette.TextPrimary
                        )
                    }
                } else {
                    activeMessages.forEach { msg ->
                        if (msg.role == "user") {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                Surface(
                                    shape = RoundedCornerShape(
                                        topStart = 18.dp,
                                        topEnd = 18.dp,
                                        bottomStart = 18.dp,
                                        bottomEnd = 6.dp
                                    ),
                                    color = ZeragePalette.BgRaised,
                                    border = BorderStroke(0.5.dp, ZeragePalette.BorderHairline),
                                    modifier = Modifier.widthIn(max = 316.dp)
                                ) {
                                    Text(
                                        text = displayGoal(msg.text),
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                                        fontSize = 14.sp,
                                        lineHeight = 20.sp,
                                        color = ZeragePalette.TextPrimary
                                    )
                                }
                            }
                        } else {
                            AssistantBubble(msg)
                        }
                    }
                    if (running) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(end = 24.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                StatusDot(color = ZeragePalette.AccentAmber, size = 6.dp)
                                Text(
                                    text = status.ifBlank { "Working…" },
                                    fontSize = 14.sp,
                                    lineHeight = 20.sp,
                                    color = ZeragePalette.TextSecondary,
                                    modifier = Modifier.weight(1f)
                                )
                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .clickable(onClick = onReturn)
                                        .padding(horizontal = 6.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text("Return", fontSize = 12.sp, color = ZeragePalette.TextSecondary)
                                    IconArrowUpRight(tint = ZeragePalette.TextMuted, size = 12.dp)
                                }
                            }
                            LinearProgressIndicator(
                                modifier = Modifier
                                    .fillMaxWidth(0.65f)
                                    .height(2.dp)
                                    .clip(RoundedCornerShape(1.dp)),
                                color = ZeragePalette.AccentAmber,
                                trackColor = ZeragePalette.BgRaised
                            )
                        }
                    }
                }
            }

            // Disconnected notice
            if (!connected) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { help = true }
                        .padding(horizontal = 20.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StatusDot(color = ZeragePalette.SemanticErr, size = 6.dp)
                    Text(
                        text = "Phone control disconnected · Tap to reconnect",
                        fontSize = 12.sp,
                        color = ZeragePalette.TextSecondary
                    )
                }
            }

            // Composer (single-row minimal alabaster pill)
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(top = 4.dp),
                shape = RoundedCornerShape(22.dp),
                color = ZeragePalette.BgSurface,
                border = BorderStroke(0.5.dp, ZeragePalette.BorderSubtle)
            ) {
                Row(
                    modifier = Modifier.padding(start = 18.dp, end = 10.dp, top = 10.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 36.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        BasicTextField(
                            value = command,
                            onValueChange = {
                                if (it.length <= 3000) {
                                    pendingConnectionStart?.cancel()
                                    command = it
                                }
                            },
                            enabled = !running,
                            modifier = Modifier
                                .fillMaxWidth()
                                .semantics { contentDescription = "Type a task for your phone" },
                            textStyle = LocalTextStyle.current.copy(
                                color = ZeragePalette.TextPrimary,
                                fontSize = 15.sp,
                                lineHeight = 22.sp
                            ),
                            cursorBrush = SolidColor(ZeragePalette.AccentAmber),
                            maxLines = 5,
                            decorationBox = { inner ->
                                Box {
                                    if (command.isBlank()) {
                                        Text(
                                            text = "Type a message…",
                                            color = ZeragePalette.TextMuted,
                                            fontSize = 15.sp
                                        )
                                    }
                                    inner()
                                }
                            }
                        )
                    }
                    val activeAction = running || command.isNotBlank()
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (activeAction) ZeragePalette.PrimaryActionBg else ZeragePalette.BgRaised)
                            .clickable(enabled = activeAction, role = Role.Button) {
                                if (running) {
                                    onStop()
                                    return@clickable
                                }
                                val submitted = command
                                command = ""
                                val normalized = com.universal.agent.core.EverydayWording.rewrite(
                                    CommandCatalog.canonical(QuickTask.canonical(submitted))
                                )
                                if (onLocalLaunch(submitted)) Unit
                                else if (com.universal.agent.core.ScopedSearchCommand.parse(submitted) != null) {
                                    submit { onStart(submitted) }
                                } else if (
                                    com.universal.agent.core.TextQr.isRequest(normalized) ||
                                    com.universal.agent.core.PhotoPair.parse(normalized) != null ||
                                    com.universal.agent.core.ShiftLedger.isRequest(normalized) ||
                                    com.universal.agent.core.ParcelTracking.isRequest(normalized) ||
                                    com.universal.agent.core.LocalReminder.isRequest(normalized) ||
                                    com.universal.agent.core.PhotoPrivacy.parse(normalized) != null ||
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
                                    com.universal.agent.core.InstalledAppVersion.parse(normalized) != null ||
                                    com.universal.agent.core.ContactDraft.isRequest(normalized) ||
                                    com.universal.agent.core.LinkQr.isRequest(normalized) ||
                                    com.universal.agent.core.PhotoRotation.parse(normalized) != null ||
                                    com.universal.agent.core.DownloadFinder.parse(normalized) != null ||
                                    com.universal.agent.core.TrashGuide.parse(normalized) != null ||
                                    com.universal.agent.core.DialDraft.isRequest(normalized) ||
                                    com.universal.agent.core.DailyAlarm.isRequest(normalized) ||
                                    com.universal.agent.core.AppNotificationHelp.parse(normalized) != null ||
                                    com.universal.agent.core.DailyTimer.isRequest(normalized) ||
                                    com.universal.agent.core.PdfSlice.isRequest(normalized) ||
                                    com.universal.agent.core.PhotoPdf.matchesMultiple(normalized) ||
                                    com.universal.agent.core.PhotoPdf.matches(normalized) ||
                                    com.universal.agent.core.PhotoCopy.isRequest(normalized) ||
                                    com.universal.agent.core.AttachmentLimit.isRequest(normalized) ||
                                    com.universal.agent.core.ImageFacts.isRequest(normalized) ||
                                    com.universal.agent.core.TextFileReader.isRequest(normalized)
                                ) {
                                    onStart(normalized)
                                } else if (com.universal.agent.core.TextFileExport.isRequest(normalized)) {
                                    onStart(normalized)
                                } else if (com.universal.agent.core.RandomChoice.isRequest(normalized)) {
                                    onStart(normalized)
                                } else if (com.universal.agent.core.TextRedaction.isRequest(normalized)) {
                                    onStart(normalized)
                                } else if (
                                    com.universal.agent.core.SmsDraftCommand.isRequest(normalized) ||
                                    com.universal.agent.core.CalendarDraftCommand.isRequest(normalized) ||
                                    com.universal.agent.core.CommandCatalog.isRequest(normalized) ||
                                    com.universal.agent.core.NoteCommand.isRequest(normalized) ||
                                    com.universal.agent.core.LargePrintCommand.isRequest(normalized) ||
                                    com.universal.agent.core.SpeechCommand.isRequest(normalized)
                                ) {
                                    onStart(normalized)
                                } else if (com.universal.agent.core.LocalTextTools.isRequest(normalized)) {
                                    onStart(normalized)
                                } else if (
                                    com.universal.agent.core.LockNoticePrivacy.parse(normalized) != null ||
                                    com.universal.agent.core.PhotoTakenTime.matches(normalized) ||
                                    com.universal.agent.core.BackupCheck.parse(normalized) != null ||
                                    com.universal.agent.core.AppPermissionHelp.parse(normalized) != null ||
                                    com.universal.agent.core.HeadphoneHelp.matches(normalized) ||
                                    com.universal.agent.core.RingerHelp.matches(normalized) ||
                                    com.universal.agent.core.ChargeHelp.matches(normalized) ||
                                    com.universal.agent.core.InternetHelp.matches(normalized) ||
                                    com.universal.agent.core.DeviceStatusSummary.matches(normalized) ||
                                    com.universal.agent.core.DirectSettingsPages.parse(normalized) != null
                                ) {
                                    onStart(normalized)
                                } else if (
                                    TaskRouting.choose(
                                        normalized, settings.plannerReady, settings.agentReady,
                                        settings.directGroqPlanner, settings.groqTextReady
                                    ) in setOf(
                                        TaskRouting.Route.UNAVAILABLE,
                                        TaskRouting.Route.PRIVATE_STOP,
                                        TaskRouting.Route.FORMAT_REJECTED
                                    )
                                ) {
                                    onStart(normalized)
                                } else submit { onStart(normalized) }
                            }
                            .semantics { contentDescription = if (running) "Stop" else "Start task" },
                        contentAlignment = Alignment.Center
                    ) {
                        val iconTint = if (activeAction) ZeragePalette.PrimaryActionFg else ZeragePalette.TextMuted
                        Box(Modifier.clearAndSetSemantics {}) {
                            if (running) IconStop(tint = iconTint, size = 16.dp)
                            else IconArrowUp(tint = iconTint, size = 18.dp)
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }

    LaunchedEffect(connected) { if (connected) help = false }
    val dialogContext = androidx.compose.ui.platform.LocalContext.current
    if (help && !connected) AlertDialog(
        onDismissRequest = { help = false },
        containerColor = ZeragePalette.BgSurface,
        title = { Text(if (permissionEnabled()) "Phone control is disconnected" else "Enable phone control", color = ZeragePalette.TextPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    if (permissionEnabled()) {
                        "Zerage is enabled in Android, but its phone control service is not connected. Open service settings and switch Zerage off and back on, then return here."
                    } else {
                        "Turn on the Zerage accessibility service in Android settings.\n\nIf Android shows \"Restricted settings\" / \"App access denied\": tap Open App Info below, enable \"Allow restricted settings\" (top-right ⋮ menu, or scroll to the bottom on Xiaomi/HyperOS), then return and open service settings."
                    },
                    color = ZeragePalette.TextSecondary
                )
                if (!permissionEnabled()) {
                    OutlinedButton(
                        onClick = {
                            help = false
                            runCatching {
                                val intent = android.content.Intent(
                                    android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    android.net.Uri.fromParts("package", dialogContext.packageName, null)
                                ).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                                dialogContext.startActivity(intent)
                            }
                        }
                    ) {
                        Text("Open App Info", color = ZeragePalette.TextPrimary)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { help = false; onAccessibility() }) { Text("Open service settings") } },
        dismissButton = { TextButton(onClick = { help = false }) { Text("Close", color = ZeragePalette.TextSecondary) } }
    )
    if (approveFullAccess) AlertDialog(
        onDismissRequest = { approveFullAccess = false },
        containerColor = ZeragePalette.BgSurface,
        title = { Text("Full Access for this session", color = ZeragePalette.TextPrimary) },
        text = {
            Text(
                "Zerage can take routine steps within your task without asking each time. Sensitive actions and image sharing still require separate permissions.",
                color = ZeragePalette.TextSecondary
            )
        },
        confirmButton = {
            TextButton(onClick = {
                AgentController.changeAccessMode(AgentAccessMode.FULL)
                approveFullAccess = false
            }) { Text("Allow for this session") }
        },
        dismissButton = { TextButton(onClick = { approveFullAccess = false }) { Text("Cancel", color = ZeragePalette.TextSecondary) } }
    )
}
