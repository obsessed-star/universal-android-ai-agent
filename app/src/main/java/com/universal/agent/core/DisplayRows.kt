package com.universal.agent.core

import android.view.accessibility.AccessibilityNodeInfo
import com.universal.agent.control.AgentAccessibilityService
import com.universal.agent.security.AgentAccessMode
import kotlinx.coroutines.delay
import org.json.JSONObject

/** Find an off-screen control without sending a Settings page to a model. */
internal object DisplayRows {
    fun scrollId(screen: JSONObject, pkg: String): String? {
        if (!LocalTaskPlanner.verify("display",pkg,screen)) return null
        val id = DeviceMenuPlan.scrollId(screen) ?: return null
        val items = screen.getJSONArray("nodes")
        val node = (0 until items.length()).map(items::getJSONObject).singleOrNull { it.optString("id")==id } ?: return null
        if (node.optBoolean("editable") || node.optBoolean("password") || node.optBoolean("checkable")) return null
        return id
    }

    suspend fun seek(service: AgentAccessibilityService, pkg: String, ensure: () -> Unit, found: (JSONObject) -> Boolean) {
        var original: Int? = null
        for (index in 0..5) {
            delay(if (index == 0) 260 else 460)
            ensure()
            if (service.foregroundPackage() != pkg) return
            val screen = runCatching { service.snapshot() }.getOrNull() ?: return
            val window = screen.getInt("windowId")
            if (original == null) original = window
            if (window != original || found(screen) || index == 5) return
            val id = scrollId(screen,pkg) ?: return
            if (AgentController.accessSession.current.value.mode == AgentAccessMode.HUMAN &&
                !service.approval.confirm("Ekran ayarlarında aşağı kaydırılsın mı?")) throw ActionDeclined()
            ensure()
            if (service.foregroundPackage() != pkg) return
            val fresh = service.snapshot()
            if (fresh.optInt("windowId") != window || scrollId(fresh,pkg) != id || found(fresh)) return
            val node = runCatching { service.resolve(id) }.getOrNull() ?: return
            if (!node.isVisibleToUser || node.windowId != window || node.packageName != pkg || !node.isScrollable ||
                !node.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)) return
        }
    }
}
