package com.universal.agent.core

import android.view.accessibility.AccessibilityNodeInfo
import com.universal.agent.control.AgentAccessibilityService
import com.universal.agent.security.AgentActionPolicy
import com.universal.agent.tools.AndroidToolExecutor
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import org.json.JSONObject

/** Only the calls tab. Do not read chats, use a recent contact, switch accounts or place a call. */
internal object WhatsAppCalls {
    private const val pkg = "com.whatsapp"
    private val tabs = listOf("calls_tab", "tab_calls", "menuitem_calls", "navigation_calls", "bottom_nav_calls")
    private fun handoff(reason: String): Nothing = throw TaskFailure(TaskResult.HUMAN_INTERVENTION_REQUIRED, reason)

    private fun tab(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        if (root.packageName != pkg) return null
        return tabs.flatMap { root.findAccessibilityNodeInfosByViewId("$pkg:id/$it") }.singleOrNull {
            it.packageName == pkg && it.isVisibleToUser && it.isEnabled && it.isClickable &&
                (it.contentDescription?.toString() in setOf("Aramalar","Calls") || it.text?.toString() in setOf("Aramalar","Calls"))
        }
    }

    suspend fun open(service: AgentAccessibilityService, executor: AndroidToolExecutor, ensureActive: () -> Unit): Nothing {
        ensureActive()
        if (service.packageManager.getLaunchIntentForPackage(pkg) == null) {
            handoff("WhatsApp is unavailable. No call placed.")
        }
        check(executor.execute("launch_app", JSONObject().put("package", pkg)).optBoolean("ok")) {
            "Couldn't open WhatsApp. No video call started."
        }
        var opened = false
        var requested = false
        repeat(28) {
            delay(200)
            ensureActive()
            if (service.foregroundPackage() != pkg) {
                if (opened) handoff("WhatsApp left the foreground. No call placed.")
                return@repeat
            }
            opened = true
            val root = service.rootInActiveWindow?.takeIf { it.packageName == pkg } ?: return@repeat
            if (root.findAccessibilityNodeInfosByViewId("$pkg:id/eula_accept").isNotEmpty()) {
                handoff("WhatsApp requires setup. Zerage did not accept terms or place a call.")
            }
            val calls = tab(root) ?: return@repeat
            if (calls.isSelected) handoff("WhatsApp Calls is open. Choose a contact. No call placed.")
            if (requested) return@repeat
            if (AgentActionPolicy.requiresApproval(AgentController.accessSession.current.value.mode, "tap") &&
                !service.approval.confirm("Open the Calls tab in WhatsApp?")) throw ActionDeclined()
            currentCoroutineContext().ensureActive()
            ensureActive()
            val live = service.rootInActiveWindow?.let(::tab)
            if (service.foregroundPackage() != pkg || live == null || live.windowId != calls.windowId ||
                live.isSelected || !live.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                handoff("The Calls tab changed. No call placed.")
            }
            requested = true
        }
        check(opened) { "Couldn't verify that WhatsApp opened." }
        handoff("WhatsApp opened. Couldn't verify the Calls tab. No contact selected or call placed.")
    }
}
