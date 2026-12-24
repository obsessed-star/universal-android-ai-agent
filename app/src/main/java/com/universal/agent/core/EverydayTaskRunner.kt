package com.universal.agent.core

import android.Manifest
import android.content.ComponentName
import android.content.ActivityNotFoundException
import android.content.pm.ApplicationInfo
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.SystemClock
import android.provider.AlarmClock
import android.graphics.Bitmap
import android.graphics.Rect
import kotlinx.coroutines.CancellationException
import android.provider.Settings
import android.view.accessibility.AccessibilityNodeInfo
import com.universal.agent.control.AgentAccessibilityService
import com.universal.agent.tools.AndroidToolExecutor
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.util.Locale

internal object EverydayTaskRunner {
    private const val system = PackageManager.MATCH_SYSTEM_ONLY or PackageManager.MATCH_DEFAULT_ONLY
    private const val timerLabel = "Zerage timer"
    private const val zteClock = "zte.com.cn.alarmclock"
    private const val zteSaver = "com.zte.powersavemode"
    private const val captionsPackage = "com.google.android.as"
    private const val oneHanded = "android.settings.action.ONE_HANDED_SETTINGS"
    private const val colorMotion = "android.settings.ACCESSIBILITY_COLOR_MOTION_SETTINGS"
    private fun failure(message: String): Nothing = throw TaskFailure(TaskResult.HUMAN_INTERVENTION_REQUIRED, message)

    fun preview(task: EverydayTask) = when (task) {
        is EverydayTask.Panel -> SystemPanels.preview(task.target)
        is EverydayTask.CalendarDay -> CalendarDayTask.preview(task.target)
        is EverydayTask.FilteredPick -> FilteredFilePicker.preview(task.kind,task.albums)
        is EverydayTask.Downloads -> DownloadsTask.preview(task)
        is EverydayTask.ClockView -> ClockTabs.preview(task)
        is EverydayTask.Calculation -> "Calculate in Calculator: ${task.expression}"
        is EverydayTask.Timer -> "Start a timer for ${task.seconds} seconds without setting an alarm"
        is EverydayTask.Page -> "Open ${task.label} without changing any settings"
        EverydayTask.ChromeMic -> "Check Chrome's Android microphone permission"
        EverydayTask.DefaultBrowser -> "Show the default Android browser"
    }

    suspend fun run(task: EverydayTask, service: AgentAccessibilityService, executor: AndroidToolExecutor,
                    active: () -> Unit, priorReadings: List<String> = emptyList()): String {
        active()
        val pm = service.packageManager
        return when (task) {
            is EverydayTask.Panel -> SystemPanels.run(task.target,service,active)
            is EverydayTask.CalendarDay -> CalendarDayTask.run(task,service,active)
            is EverydayTask.FilteredPick -> FilteredFilePicker.run(task.kind, service, active,task.albums)
            is EverydayTask.Downloads -> DownloadsTask.run(task, service, active)
            is EverydayTask.ClockView -> ClockTabs.run(task, service, active)
            is EverydayTask.Calculation -> CalculatorTaskRunner.run(task, service, active)
            is EverydayTask.Timer -> timer(task.seconds, service, active)
            is EverydayTask.Page -> navigate(task, service, executor, active, priorReadings)
            EverydayTask.ChromeMic -> {
                val info = try { pm.getPackageInfo(ChromeTask.PACKAGE, PackageManager.GET_PERMISSIONS) }
                catch (_: PackageManager.NameNotFoundException) { failure("Chrome is unavailable on this device. Microphone permission was not changed.") }
                if (info.requestedPermissions?.contains(Manifest.permission.RECORD_AUDIO) != true)
                    "This version of Chrome does not request microphone access from Android."
                else if (pm.checkPermission(Manifest.permission.RECORD_AUDIO, ChromeTask.PACKAGE) == PackageManager.PERMISSION_GRANTED)
                    "Chrome has Android microphone permission. Websites need separate permission."
                else "Chrome does not have Android microphone permission. Websites need separate permission."
            }
            EverydayTask.DefaultBrowser -> {
                // Only resolve a reserved address. No page, request, network or app is opened.
                val probe = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.invalid/")).addCategory(Intent.CATEGORY_BROWSABLE)
                val candidates = pm.queryIntentActivities(probe, PackageManager.MATCH_DEFAULT_ONLY or PackageManager.GET_RESOLVED_FILTER)
                val actual = pm.resolveActivity(probe, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo
                val browser = actual?.takeIf { resolved -> candidates.any { candidate ->
                    candidate.filter?.let { it.countDataAuthorities() == 0 && it.hasDataScheme("https") } == true && candidate.activityInfo.packageName == resolved.packageName &&
                        candidate.activityInfo.name == resolved.name
                } } ?: failure("Could not verify a default browser. No links were opened.")
                val label = browser.applicationInfo.loadLabel(pm).toString().filterNot(Char::isISOControl).take(70)
                "Default browser: $label"
            }
        }
    }

    private fun trusted(service: AgentAccessibilityService, intent: Intent): ComponentName? =
        service.packageManager.resolveActivity(intent, system)?.activityInfo?.takeIf { it.exported &&
            (it.permission.isNullOrBlank() || service.checkSelfPermission(it.permission) == PackageManager.PERMISSION_GRANTED) }
            ?.let { ComponentName(it.packageName, it.name) }

    private fun open(service: AgentAccessibilityService, intent: Intent, target: ComponentName, menu: Boolean = false): Boolean {
        val flags = Intent.FLAG_ACTIVITY_NEW_TASK or (if (menu) Intent.FLAG_ACTIVITY_CLEAR_TOP else 0)
        return try {
            service.startActivity(Intent(intent).setComponent(target).addFlags(flags))
            true
        } catch (_: SecurityException) {
            false
        } catch (_: ActivityNotFoundException) {
            false
        }
    }

    private suspend fun timer(seconds: Int, service: AgentAccessibilityService, active: () -> Unit): String {
        check(seconds in 1..3600)
        val intent = Intent(AlarmClock.ACTION_SET_TIMER).putExtra(AlarmClock.EXTRA_LENGTH, seconds)
            .putExtra(AlarmClock.EXTRA_MESSAGE, timerLabel).putExtra(AlarmClock.EXTRA_SKIP_UI, false)
        val component = trusted(service, intent) ?: failure("No system Clock app on this device supports timers.")
        if (!service.approval.confirm(preview(EverydayTask.Timer(seconds)))) throw ActionDeclined()
        active()
        if (!service.agentInForeground()) failure("The Zerage screen changed. The timer did not start.")
        val started = SystemClock.elapsedRealtime()
        if (!open(service, intent, component)) failure("Android did not allow Zerage to send a timer request to this Clock app.")
        var first: Int? = null
        val verified = withTimeoutOrNull(7_000L) {
            while (true) {
                active()
                val s = observe(service, component.packageName)
                val elapsed = ((SystemClock.elapsedRealtime() - started) / 1000).toInt()
                val value = s?.let { timerValue(it, seconds, elapsed) } ?: if (component.packageName == zteClock) {
                    zteTimerValue(service, started, seconds, active)
                } else null
                if (value != null && first?.let { value < it } == true) break
                if (value != null) first = value
                delay(180)
            }
            true
        }
        if (verified != true) failure("Zerage requested a timer for ${seconds} seconds but could not verify the countdown. Check the Clock app before starting another timer.")
        return "Timer started for ${seconds} seconds. No alarm was set."
    }

    private fun activeRoot(service: AgentAccessibilityService, pkg: String): AccessibilityNodeInfo? =
        service.rootInActiveWindow?.takeIf { it.packageName?.toString() == pkg && it.refresh() }

    private fun matchingNodes(root: AccessibilityNodeInfo, id: String) =
        root.findAccessibilityNodeInfosByViewId(id).filter { it.isVisibleToUser && it.windowId == root.windowId }

    private fun zteCountdownBounds(root: AccessibilityNodeInfo): Rect? {
        val pause = matchingNodes(root, "$zteClock:id/start_button").singleOrNull() ?: return null
        if (!pause.isEnabled || normalize(pause.contentDescription?.toString().orEmpty()) !in setOf("duraklat","pause")) return null
        val canvas = matchingNodes(root, "$zteClock:id/circleView").singleOrNull()
            ?.takeIf { it.className?.toString() == "android.view.SurfaceView" } ?: return null
        return Rect().also(canvas::getBoundsInScreen).takeUnless { it.isEmpty }
    }

    private suspend fun zteTimerValue(service: AgentAccessibilityService, started: Long, duration: Int, active: () -> Unit): Int? {
        val root = activeRoot(service, zteClock) ?: return null
        val bounds = zteCountdownBounds(root) ?: return null
        val bitmap = try { service.screenshot() } catch (e: CancellationException) { throw e } catch (_: Exception) { return null }
        var crop: Bitmap? = null
        try {
            active()
            val live = activeRoot(service, zteClock) ?: return null
            if (live.windowId != root.windowId || zteCountdownBounds(live) != bounds) return null
            if (bounds.left < 0 || bounds.top < 0 || bounds.right > bitmap.width || bounds.bottom > bitmap.height ||
                bounds.width() < 40 || bounds.height() < 40 || bounds.width() * bounds.height() > bitmap.width * bitmap.height / 2) return null
            val insetX = bounds.width() / 6
            val insetY = bounds.height() / 6
            crop = Bitmap.createBitmap(bitmap, bounds.left+insetX, bounds.top+insetY,
                bounds.width()-2*insetX,bounds.height()-2*insetY)
            val capturedSeconds = ((SystemClock.elapsedRealtime() - started) / 1000).toInt()
            val rows = service.readLocalCrop(crop)
            active()
            if (activeRoot(service, zteClock)?.windowId != root.windowId) return null
            return (0 until rows.length()).mapNotNull { index -> rows.optJSONObject(index)?.optString("text") }
                .mapNotNull(::parseTime).filter { it in (duration-capturedSeconds-2).coerceAtLeast(1)..duration }
                .distinct().singleOrNull()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return null
        } finally {
            if (crop !== bitmap) crop?.recycle()
            bitmap.recycle()
        }
    }

    private fun parseTime(label: String): Int? {
        val value = Regex("""^(?:(\d{1,2}):)?(\d{1,2}):(\d{2})$""")
            .matchEntire(label.trim().replace(Regex("""\s*:\s*"""), ":")) ?: return null
        val (h,m,s) = value.destructured
        val minutes = m.toInt()
        val seconds = s.toInt()
        if (minutes >= 60 || seconds >= 60) return null
        return (h.toIntOrNull() ?: 0) * 3600 + minutes * 60 + seconds
    }

    private fun normalize(text: String) = LocalSpelling.fold(text.lowercase(Locale.forLanguageTag("tr"))).trim()
    private fun nodes(screen: JSONObject): List<JSONObject> = screen.optJSONArray("nodes")?.let { array ->
        (0 until array.length()).mapNotNull(array::optJSONObject)
    }.orEmpty().filterNot { it.has("source") || it.optBoolean("password") || it.optBoolean("editable") }

    internal fun timerValue(screen: JSONObject, requested: Int, elapsed: Int): Int? {
        val rows = nodes(screen)
        val labels = rows.flatMap { listOf(it.optString("text"), it.optString("description")) }
        val pkg = screen.optString("package")
        val aosp = pkg == "com.android.deskclock"
        val dedicatedFields = rows.filter { it.optString("viewId") == "$pkg:id/timer_time_text" && it.optBoolean("clickable") }
        if (aosp && (dedicatedFields.size != 1 || rows.count { it.optString("viewId") == "$pkg:id/timer_label" &&
                normalize(it.optString("text")) == normalize(timerLabel) } != 1)) return null
        if (!aosp && (labels.none { normalize(it) == normalize(timerLabel) } ||
                labels.none { normalize(it) in setOf("pause","pause timer","duraklat","zamanlayiciyi duraklat") })) return null
        // AOSP exposes Pause as a node action label, not as text. The caller still
        // requires two decreasing readings from the identified, labeled timer.
        val displayed = if (aosp) dedicatedFields.map { it.optString("text") } else labels
        return displayed.mapNotNull(::parseTime).filter { it in (requested - elapsed - 2).coerceAtLeast(1)..requested }.distinct().singleOrNull()
    }

    private fun observe(service: AgentAccessibilityService, pkg: String): JSONObject? =
        if (service.foregroundPackage() == pkg) runCatching { service.snapshot() }.getOrNull()
            ?.takeIf { it.optString("package") == pkg } else null

    private val titles = mapOf(
        EverydayTask.Page.LIVE_CAPTION to listOf("Live Caption", "Canlı Altyazı", "Anlık Altyazı", "Canlı altyazılar"),
        EverydayTask.Page.COLOR_CORRECTION to listOf("Color correction", "Colour correction", "Renk düzeltme", "Renk ayarlama"),
        EverydayTask.Page.ONE_HANDED to listOf("One-handed mode", "One handed mode", "Tek el modu", "Tek elle kullanım", "Tek elle kullanım modu"),
        EverydayTask.Page.ACCESSIBILITY to listOf("Erişilebilirlik", "Accessibility"),
        EverydayTask.Page.DISPLAY to listOf("Ekran", "Display", "Ekran ve parlaklık", "Display & brightness"),
        EverydayTask.Page.ABOUT_DEVICE to listOf("Telefon hakkında", "About phone", "About device", "Cihaz hakkında"),
        EverydayTask.Page.DATE_TIME to listOf("Tarih ve saat","Date & time","Date and time"),
        EverydayTask.Page.LANGUAGE to listOf("Diller","Dil ve bölge","Languages","Language & region","Language and region"),
        EverydayTask.Page.LOCATION to listOf("Konum","Location"),
        EverydayTask.Page.BATTERY_SAVER to listOf("Güç Tasarrufu","Pil Tasarrufu","Battery Saver","Power saving","Power Saver")
    )
    private val colorParent = listOf("Color and motion","Colour and motion", "Renk ve hareket", "Visibility enhancements","Görünürlük geliştirmeleri")
    private val captionParent = listOf("Captions", "Hearing enhancements", "Altyazılar", "İşitme geliştirmeleri")
    private val oneParents = listOf("Öne Çıkan", "Features", "System", "Sistem", "Gestures", "Hareketler", "Advanced features", "Gelişmiş özellikler",
        "Additional settings", "Ek ayarlar", "Shortcuts & accessibility", "Kısayollar ve erişilebilirlik")

    internal fun isPage(screen: JSONObject, page: EverydayTask.Page, pkg: String): Boolean {
        if (screen.optString("package") != pkg) return false
        val labels = titles.getValue(page).map(::normalize).toSet()
        return nodes(screen).any {
            val id = it.optString("viewId").substringAfterLast('/')
            id in setOf("action_bar_title","collapsing_toolbar","toolbar","app_bar_title","entity_header_title","base_sink_page_primary_title")
                && !it.optBoolean("clickable") && normalize(it.optString("text").ifBlank { it.optString("description") }) in labels
        }
    }

    private suspend fun navigate(page: EverydayTask.Page, service: AgentAccessibilityService, executor: AndroidToolExecutor,
                                 active: () -> Unit, priorReadings: List<String>): String {
        val settings = trusted(service, Intent(Settings.ACTION_SETTINGS)) ?: failure("Could not verify the Android Settings app.")
        val action = preview(page)
        val message = if (priorReadings.isEmpty()) action else
            "Your phone reported the following.\n" + priorReadings.joinToString("\n") + "\n\n" + action
        if (!service.approval.confirm(message)) throw ActionDeclined()
        active()
        if (!service.agentInForeground()) failure("The Zerage screen changed. Settings did not open.")
        page.settingsAction?.let { return openDirectPage(page, it, settings.packageName, service, active) }
        val direct = when (page) {
            EverydayTask.Page.ONE_HANDED -> oneHanded
            EverydayTask.Page.COLOR_CORRECTION -> colorMotion
            EverydayTask.Page.LIVE_CAPTION -> null
            else -> error("Direct page handled separately")
        }
        val directIntent = direct?.let(::Intent)
        val handler = directIntent?.let { trusted(service, it) }?.takeIf { it.packageName == settings.packageName }
        val starts = listOfNotNull(directIntent?.takeIf { handler != null }) + when (page) {
            EverydayTask.Page.LIVE_CAPTION -> listOf(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS), Intent(Settings.ACTION_SOUND_SETTINGS))
            EverydayTask.Page.COLOR_CORRECTION -> listOf(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            EverydayTask.Page.ONE_HANDED -> listOf(Intent(Settings.ACTION_SETTINGS), Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            else -> error("Direct page handled separately")
        }
        for (intent in starts) {
            active()
            val target = trusted(service, intent)?.takeIf { it.packageName == settings.packageName } ?: continue
            if (!open(service, intent, target, menu = true)) continue
            val found = followKnownRows(service, executor, settings.packageName, page, active)
            if (found) return "Opened ${page.label}. No settings were changed."
            if (service.foregroundPackage() != settings.packageName && !service.agentInForeground()) break
        }
        failure("Could not find or verify ${page.label} on this device. No settings were changed.")
    }

    private suspend fun openDirectPage(
        page: EverydayTask.Page, action: String, settingsPackage: String,
        service: AgentAccessibilityService, active: () -> Unit
    ): String {
        val intent = Intent(action).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK)
        val handler = trusted(service,intent)
            ?.takeIf { it.packageName == settingsPackage ||
                (page == EverydayTask.Page.BATTERY_SAVER && it.packageName == zteSaver) }
            ?: failure("This device has no settings screen for ${page.label}.")
        if (!open(service,intent,handler,menu=true)) failure("Android did not allow Zerage to open ${page.label}.")
        var stable = 0
        val verified = withTimeoutOrNull(6000L) {
            while (stable < 2) {
                delay(220)
                active()
                val screen = observe(service,handler.packageName)
                stable = if (screen != null && isPage(screen,page,handler.packageName)) stable+1 else 0
            }
            true
        }
        if (verified != true) failure(page.label + " could not be verified. No settings were changed.")
        return page.label + " opened. No settings were changed."
    }

    internal fun isGoogleLiveCaptionPage(screen: JSONObject, exactMenuActivated: Boolean = false): Boolean {
        if (screen.optString("package") != captionsPackage) return false
        val rows = nodes(screen)
        val toggleLabel = setOf("canli altyazi'yi kullan", "use live caption")
        return rows.count { it.optString("viewId") == "$captionsPackage:id/switch_text" &&
            !it.optBoolean("clickable") && normalize(it.optString("text")) in toggleLabel } == 1 && (exactMenuActivated ||
            rows.any { it.optString("viewId") == "android:id/title" && !it.optBoolean("clickable") &&
                (normalize(it.optString("text")).startsWith("canli altyazi cihazinizdaki konusmayi algilar") ||
                 normalize(it.optString("text")).startsWith("live caption detects speech")) })
    }

    private fun liveCaptionActive(service: AgentAccessibilityService, exactMenuActivated: Boolean): Boolean {
        val root = activeRoot(service,captionsPackage) ?: return false
        val rows = org.json.JSONArray()
        for (id in listOf("$captionsPackage:id/switch_text","android:id/title")) {
            matchingNodes(root,id).filterNot { it.isEditable || it.isPassword }.forEach { node ->
                rows.put(JSONObject().put("viewId",id).put("text",node.text?.toString().orEmpty())
                    .put("clickable",node.isClickable))
            }
        }
        return isGoogleLiveCaptionPage(JSONObject().put("package",captionsPackage).put("nodes",rows),exactMenuActivated)
    }

    private fun installedSystemCaptions(pm: PackageManager): Boolean = runCatching {
        pm.getApplicationInfo(captionsPackage, 0).flags and
            (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
    }.getOrDefault(false)

    private suspend fun followKnownRows(service: AgentAccessibilityService, executor: AndroidToolExecutor, pkg: String,
                                        page: EverydayTask.Page, active: () -> Unit): Boolean {
        val parents = when(page) {
            EverydayTask.Page.LIVE_CAPTION -> captionParent
            EverydayTask.Page.COLOR_CORRECTION -> colorParent
            EverydayTask.Page.ONE_HANDED -> oneParents
            else -> emptyList()
        }
        val seen = mutableSetOf<String>()
        var scrolls = 0
        var entered = false
        repeat(18) {
            delay(270)
            active()
            if (page == EverydayTask.Page.LIVE_CAPTION && installedSystemCaptions(service.packageManager)) {
                if (liveCaptionActive(service, entered) || observe(service,captionsPackage)?.let { isGoogleLiveCaptionPage(it,entered) } == true) return true
            }
            val s = observe(service,pkg) ?: return@repeat
            if (isPage(s, page, pkg)) return true
            if (entered) return@repeat
            val candidates = titles.getValue(page) + parents.filterNot { it in seen }
            val row = candidates.firstNotNullOfOrNull { title -> DeviceMenuPlan.row(s, pkg, title)?.let { title to it } }
            if (row != null) {
                val (label,id) = row
                val live = observe(service,pkg) ?: return false
                val w = s.optInt("windowId",-1)
                if (w == -1 || live.optInt("windowId") != w || DeviceMenuPlan.row(live,pkg,label) != id) return false
                val node = service.resolve(id)
                if (node.packageName?.toString()!=pkg || node.windowId!=w || !node.isVisibleToUser || !node.isEnabled ||
                    !node.isClickable || node.isCheckable || node.isEditable ||
                    node.className?.toString() in setOf("android.widget.Switch","android.widget.Button","android.widget.CheckBox")) return false
                active()
                entered = label in titles.getValue(page)
                if (!executor.execute("tap",JSONObject().put("id",id)).optBoolean("ok")) {
                    if (page != EverydayTask.Page.LIVE_CAPTION || label !in titles.getValue(page)) return false
                }
                seen += label
                scrolls = 0
            } else if (scrolls < 3) {
                val scroll = DeviceMenuPlan.scrollId(s) ?: return@repeat
                val w = s.optInt("windowId",-1)
                val live = observe(service,pkg) ?: return false
                if (w == -1 || live.optInt("windowId") != w || DeviceMenuPlan.scrollId(live) != scroll) return false
                val node = service.resolve(scroll)
                if (node.packageName?.toString()!=pkg || node.windowId!=w || !node.isScrollable) return false
                active()
                scrolls++
                if (!node.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)) scrolls = 3
            }
        }
        return false
    }
}
