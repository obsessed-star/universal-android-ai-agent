package com.universal.agent.core

import android.content.ComponentName
import android.content.Intent
import android.provider.Settings
import android.view.accessibility.AccessibilityNodeInfo
import android.view.inputmethod.InputMethodManager
import com.universal.agent.control.AgentAccessibilityService
import com.universal.agent.security.AgentActionPolicy
import com.universal.agent.tools.AndroidToolExecutor
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import org.json.JSONObject

/** Only the active Gboard's published preferences. No system font changes, keyboard switch or typing. */
internal object KeyboardSizeTask {
    private const val pkg = "com.google.android.inputmethod.latin"
    private const val title = "android:id/title"
    private val preferences = setOf("Tercihler", "Preferences")
    private val fontTitles = setOf("Yazı tipi boyutu", "Font size")
    private val bigger = setOf("Yazı tipi boyutunu büyüt", "Increase font size")
    private fun handoff(message: String): Nothing = throw TaskFailure(TaskResult.HUMAN_INTERVENTION_REQUIRED, message)

    private fun nodes(screen: JSONObject): List<JSONObject> {
        if (screen.optString("package") != pkg) return emptyList()
        val nodes = screen.getJSONArray("nodes")
        return (0 until nodes.length()).map { nodes.getJSONObject(it) }.filterNot { it.has("source") }
    }

    internal fun preferenceRow(screen: JSONObject): String? = nodes(screen).singleOrNull {
        it.optString("viewId") == title && it.optString("text") in preferences && it.optBoolean("enabled")
    }?.getString("id")

    internal data class Font(val window: Int, val summary: String, val button: String, val enabled: Boolean)

    internal fun font(screen: JSONObject): Font? {
        val items = nodes(screen)
        val index = items.indices.singleOrNull {
            items[it].optString("viewId") == title && items[it].optString("text") in fontTitles
        } ?: return null
        // Stop before the next preference, especially the similarly shaped emoji size controls.
        val row = items.drop(index + 1).takeWhile { it.optString("viewId") != title }
        val summary = row.firstOrNull()?.takeIf {
            !it.optBoolean("clickable") && !it.optBoolean("editable") && !it.optBoolean("password")
        }?.optString("text")?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val button = row.singleOrNull { it.optString("description") in bigger } ?: return null
        return Font(screen.getInt("windowId"), summary, button.getString("id"),
            button.optBoolean("enabled") && button.optBoolean("clickable"))
    }

    suspend fun raise(service: AgentAccessibilityService, executor: AndroidToolExecutor, ensureActive: () -> Unit): String {
        val mode = AgentController.accessSession.current.value.mode
        suspend fun approve(action: String, prompt: String) {
            if (AgentActionPolicy.requiresApproval(mode, action) && !service.approval.confirm(prompt)) throw ActionDeclined()
            currentCoroutineContext().ensureActive()
            ensureActive()
        }
        fun activeId() = Settings.Secure.getString(service.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
        ensureActive()
        val ime = activeId()
        val info = service.getSystemService(InputMethodManager::class.java).enabledInputMethodList
            .singleOrNull { it.id == ime && it.packageName == pkg }
            ?: handoff("Gboard is not your active keyboard. Zerage cannot change the key labels on this keyboard. The phone font size is unchanged.")
        val activity = info.settingsActivity?.takeIf { it.isNotBlank() } ?: handoff("Could not find Gboard settings.")
        approve("launch_app", "Open Gboard settings?")
        if (!service.agentInForeground() || activeId() != ime) handoff("The screen or keyboard changed.")
        service.startActivity(Intent().setComponent(ComponentName.createRelative(pkg, activity))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))

        fun screen(): JSONObject? {
            ensureActive()
            if (activeId() != ime) handoff("The active keyboard changed.")
            if (service.foregroundPackage() != pkg) return null
            return runCatching { service.snapshot() }.getOrNull()?.takeIf { it.optString("package") == pkg }
        }
        suspend fun await(test: (JSONObject) -> Boolean): JSONObject {
            repeat(25) {
                delay(200)
                screen()?.takeIf(test)?.let { return it }
            }
            handoff("Could not verify Gboard preferences.")
        }
        val home = await { preferenceRow(it) != null }
        val row = preferenceRow(home)
        if (row == null || screen()?.let(::preferenceRow) != row ||
            !executor.execute("tap", JSONObject().put("id", row)).optBoolean("ok")) handoff("Could not open preferences.")
        val prefs = await { page ->
            val headings = nodes(page).map { it.optString("text") }
            (preferenceRow(page) == null && (headings.any { it in preferences } ||
                ("Tuşlar" in headings && "Rakam satırı" in headings) || ("Keys" in headings && "Number row" in headings))) ||
                font(page) != null
        }
        val window = prefs.getInt("windowId")
        fun current() = screen()?.takeIf { it.optInt("windowId") == window } ?: handoff("The Gboard screen changed.")
        fun scrollId(page: JSONObject) = DeviceMenuPlan.scrollId(page)
        for (step in 0 until 5) {
            val page = current()
            if (font(page) != null) break
            val id = scrollId(page) ?: break
            approve("swipe", "Scroll to font size in Gboard preferences?")
            if (scrollId(current()) != id) handoff("The preferences list changed.")
            val list = service.resolve(id)
            if (list.packageName != pkg || list.windowId != window || !list.isScrollable ||
                !list.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)) break
            delay(550)
        }
        val before = font(current()) ?: handoff("Could not find the Gboard font size control.")
        if (!before.enabled) handoff("Gboard is already at the largest font size.")
        if (!service.approval.confirm("Increase the Gboard key labels by one size?")) throw ActionDeclined()
        currentCoroutineContext().ensureActive()
        if (font(current()) != before) handoff("Keyboard settings changed during approval.")
        val button = service.resolve(before.button)
        if (button.packageName != pkg || button.windowId != window || !button.isVisibleToUser || !button.isEnabled ||
            !button.isClickable || button.className?.toString() != "android.widget.Button" ||
            button.contentDescription?.toString() !in bigger || !button.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
            handoff("Could not enlarge the Gboard key labels.")
        }
        repeat(15) {
            delay(200)
            val after = screen()?.let(::font)
            if (after != null && after.window == window && after.summary != before.summary) {
                return "Increased the Gboard key labels by one size"
            }
        }
        handoff("Could not verify the Gboard font size increase. Zerage did not try again.")
    }
}
