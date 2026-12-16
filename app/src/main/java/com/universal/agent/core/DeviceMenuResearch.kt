package com.universal.agent.core

import com.universal.agent.control.AgentAccessibilityService
import com.universal.agent.security.ActionAuthorization
import com.universal.agent.security.AgentAccessMode
import com.universal.agent.security.CloudPrivacy
import com.universal.agent.storage.SecureSettings
import com.universal.agent.tools.AndroidToolExecutor
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import org.json.JSONObject

/** A single Settings navigation attempt. Search text never becomes an Android command. */
internal class DeviceMenuResearch(
    private val service: AgentAccessibilityService,
    private val executor: AndroidToolExecutor,
    private val authorization: ActionAuthorization,
    private val run: TaskRun
) {
    // Only successful public row names live in memory. A session, locale or OS change invalidates them.
    private data class Verified(val session: java.util.UUID, val phone: PhoneProfile, val target: String)
    private companion object {
        val recent = object : LinkedHashMap<Verified, List<String>>() {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Verified, List<String>>?) = size > 12
        }
    }
    private val settings = SecureSettings(service)
    private fun profile() = PhoneProfile.current(service.resources.configuration.locales[0])

    private suspend fun active() {
        currentCoroutineContext().ensureActive()
        if (!service.unlocked() || AgentController.accessSession.current.value != authorization ||
            AgentAccessibilityService.instance !== service) throw TaskFailure(TaskResult.PERMISSION_REVOKED,"The session changed.")
    }

    suspend fun locate(target: String) {
        active()
        check(DeviceMenuPlan.supported(target))
        val profile = profile()
        val title = DeviceMenuPlan.title(target)
        val pkg = executor.settingsPackage("general") ?: error("Could not find system settings.")
        val start = service.foregroundPackage()
        check(start == pkg || service.agentInForeground()) { "The active app changed. Lookup stopped." }
        val cacheKey = Verified(authorization.sessionId, profile, target)
        val known = recent.remove(cacheKey)
        if (known != null) {
            if (!service.approval.confirm("Open the menu previously verified on this phone?\nSettings → " +
                    known.joinToString(" → "))) throw ActionDeclined()
            active()
            check(service.foregroundPackage()==start && profile()==profile)
            recent[cacheKey] = open(pkg, target, known)
            return
        }
        // Exact app-owned battery/notification rows can be tried without web lookup.
        // They still require normal approval and verified destination; no switches are touched.
        val localRoute = DeviceMenuPlan.route(target, profile.language, null)
        if (localRoute != null) {
            if (!service.approval.confirm("Open this setting on your phone?\nSettings → " +
                    localRoute.labels.joinToString(" → ") + "\nNo settings will be changed.")) throw ActionDeclined()
            active()
            check(service.foregroundPackage()==start && profile()==profile) { "The device or screen changed." }
            run.event("menuSource", android.os.SystemClock.elapsedRealtime(), "local")
            if (target == "battery" && openBatteryOverview(pkg)) return
            recent[cacheKey] = open(pkg, target, localRoute.labels)
            return
        }
        if (!settings.directGroqAvailableForResearch) throw TaskFailure(TaskResult.HUMAN_INTERVENTION_REQUIRED,
            "Could not find the path to $title. Web lookup requires a Groq key, permission to share data and approval to use your quota.")
        if (!service.approval.confirm("Let Groq search the web for this phone's settings menus?\n" +
            "${profile.description}\nSetting: $title\nOnly these device details and the setting name will be sent. Your screen stays private. This uses your Groq quota.")) {
            throw ActionDeclined()
        }
        suspend fun unchanged() {
            active()
            check(service.foregroundPackage()==start && settings.directGroqAvailableForResearch && profile()==profile) {
                "The device, screen or data sharing permissions changed."
            }
        }
        unchanged()
        val key = settings.readKey()
        check(key.isNotBlank()) { "Groq key not found." }
        AgentState.log("Looking up the menu for $title on this device")
        run.requests++
        settings.requests++
        val reply = try {
            GroqDeviceSearch().search(key, DeviceMenuPlan.question(profile,target))
        } catch (failure: GroqDeviceSearch.Unverified) {
            if (target !in setOf("battery", "notifications")) throw failure
            null
        }
        unchanged()
        val route = DeviceMenuPlan.route(target, profile.language, reply)
            ?: error("Could not find a reliable menu path for this model. No action was taken.")
        val path = route.labels
        val reason = if (!route.fromWeb) "Web results were inconclusive. Search for the setting on your phone?"
            else "Check this menu path on your phone?"
        run.event("menuSource", android.os.SystemClock.elapsedRealtime(), if (route.fromWeb) "web" else "local")
        if (!service.approval.confirm("$reason\nSettings → " +
                path.joinToString(" → ") + "\nChanging a setting requires separate approval.")) throw ActionDeclined()
        unchanged()
        recent[cacheKey] = open(pkg, target, path)
    }

    private suspend fun openBatteryOverview(pkg: String): Boolean {
        val intent = Intent(Intent.ACTION_POWER_USAGE_SUMMARY).setPackage(pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val match = service.packageManager.resolveActivity(intent,
            PackageManager.MATCH_SYSTEM_ONLY or PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo ?: return false
        if (!match.exported || match.packageName != pkg) return false
        active()
        try {
            service.startActivity(intent)
        } catch (_: android.content.ActivityNotFoundException) {
            return false
        }
        repeat(24) {
            delay(200)
            active()
            if (service.foregroundPackage() == pkg) {
                val screen = runCatching { service.snapshot() }.getOrNull()
                if (screen != null && !CloudPrivacy.blockedScreen(screen) &&
                    DeviceMenuPlan.verifiedPage(screen, pkg, "battery")) return true
            }
        }
        throw TaskFailure(TaskResult.HUMAN_INTERVENTION_REQUIRED, "Battery settings opened, but Orbit could not verify the target screen.")
    }

    private suspend fun open(pkg: String, target: String, path: List<String>): List<String> {
        val opened = executor.execute("open_settings",JSONObject().put("section","general"))
        check(opened.optBoolean("ok") && opened.optString("requestedSection")=="general" &&
            opened.optString("expectedPackage")==pkg) { "Settings did not open or the destination changed." }
        repeat(20) {
            if (service.foregroundPackage() != pkg) delay(100)
        }
        return follow(pkg, target, path)
    }

    private suspend fun follow(pkg: String, target: String, path: List<String>): List<String> {
        suspend fun screen(): JSONObject {
            active()
            check(service.foregroundPackage()==pkg) { "You left system settings." }
            val s = service.snapshot()
            check(s.optString("package")==pkg && !CloudPrivacy.blockedScreen(s)) { "Could not verify the screen." }
            return s
        }
        var traversed = path
        for ((index, label) in path.withIndex()) {
            var found = false
            for (attempt in 0..4) {
                delay(440)
                val snapshot = screen()
                val window = snapshot.getInt("windowId")
                val exact = DeviceMenuPlan.row(snapshot, pkg, label)
                val alternative = if (index == 0 && exact == null) DeviceMenuPlan.alternative(snapshot, pkg, target) else null
                if (alternative != null) {
                    if (!service.approval.confirm("Orbit found a different menu on this phone. Open it?\nSettings → $alternative"))
                        throw ActionDeclined()
                    traversed = listOf(alternative)
                    delay(250)
                }
                val selected = alternative ?: label
                val id = exact ?: alternative?.let { DeviceMenuPlan.row(snapshot, pkg, it) }
                if (id != null) {
                    val live = screen()
                    check(live.getInt("windowId")==window && id==DeviceMenuPlan.row(live,pkg,selected)) { "The menu changed." }
                    val node = service.resolve(id)
                    check(node.packageName==pkg && node.windowId==window && node.isVisibleToUser &&
                        node.isEnabled && node.isClickable && !node.isCheckable && !node.isEditable &&
                        node.className?.toString() !in setOf("android.widget.Switch","android.widget.Button","android.widget.CheckBox"))
                    check(executor.execute("tap",JSONObject().put("id",id)).optBoolean("ok")) { "Could not open the menu." }
                    found = true
                    break
                }
                val scroll = DeviceMenuPlan.scrollId(snapshot) ?: break
                if (attempt == 4) break
                if (authorization.mode == AgentAccessMode.HUMAN && !service.approval.confirm("Scroll down in Settings?")) throw ActionDeclined()
                if (!screen().let { it.optInt("windowId")==window && DeviceMenuPlan.scrollId(it)==scroll }) break
                val node = service.resolve(scroll)
                if (node.packageName!=pkg || node.windowId!=window || !node.isScrollable ||
                    !node.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)) break
            }
            if (!found) throw TaskFailure(TaskResult.HUMAN_INTERVENTION_REQUIRED,
                "Could not verify the suggested menu “$label” on this phone.")
            if (traversed != path) break
        }
        // Only verify the final heading in a separate OEM panel. Never perform a tap there.
        val panel = if (target=="battery") service.packageManager.resolveActivity(
            Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS), PackageManager.MATCH_SYSTEM_ONLY or PackageManager.MATCH_DEFAULT_ONLY
        )?.activityInfo?.takeIf { it.exported }?.packageName else null
        repeat(12) {
            delay(220)
            active()
            val destination = service.foregroundPackage() ?: return@repeat
            if (destination!=pkg && destination!=panel) return@repeat
            val now = runCatching { service.snapshot() }.getOrNull() ?: return@repeat
            if (now.optString("package") != destination || CloudPrivacy.blockedScreen(now)) return@repeat
            val nodes = now.getJSONArray("nodes")
            if (DeviceMenuPlan.verifiedPage(now,destination,target) || LocalTaskPlanner.verify(target,destination,now) || (0 until nodes.length()).any {
                val n = nodes.getJSONObject(it)
                val view = n.optString("viewId")
                view.startsWith("$destination:id/") && view.substringAfterLast('/') in setOf("action_bar_title","base_sink_page_primary_title","toolbar","collapsing_toolbar") &&
                    !n.optBoolean("clickable") && !n.has("source") && DeviceMenuPlan.key(n.optString("text"))==DeviceMenuPlan.key(traversed.last())
            }) return traversed
        }
        throw TaskFailure(TaskResult.HUMAN_INTERVENTION_REQUIRED,"The menu opened, but Orbit could not verify the target heading.")
    }
}
