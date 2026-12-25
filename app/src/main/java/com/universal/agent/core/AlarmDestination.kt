package com.universal.agent.core

import android.view.accessibility.AccessibilityNodeInfo

/** Opening the clock app is not proof the requested tab is on screen. Never inspect alarm rows or change alarms. */
internal object AlarmDestination {
    internal const val zte = "zte.com.cn.alarmclock"
    private val supportedPackages = setOf("com.android.deskclock", "com.google.android.deskclock", zte)
    private val titles = setOf("Alarm", "Alarms", "Alarmlar")
    private val markers = setOf("alarms_recycler_view", "alarms_list", "alarms_empty_view")

    fun matches(pkg: String, selectedTabLabels: List<String>, visibleViewIds: Set<String>): Boolean =
        pkg in supportedPackages && selectedTabLabels.singleOrNull() in titles &&
            markers.any { "$pkg:id/$it" in visibleViewIds }

    fun zteAlarmTab(root: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        if (root?.packageName?.toString() != zte) return null
        val tabBar = root.findAccessibilityNodeInfosByViewId("$zte:id/tabBar").singleOrNull {
            it.isVisibleToUser && it.packageName?.toString() == zte && it.windowId == root.windowId
        } ?: return null
        val tab = tabBar.findAccessibilityNodeInfosByViewId("$zte:id/tab0").singleOrNull {
            it.windowId == root.windowId && it.isVisibleToUser && it.isEnabled && it.isClickable && !it.isEditable &&
                !it.isCheckable && !it.isPassword && it.packageName?.toString() == zte
        } ?: return null
        return tab.takeIf { (0 until it.childCount).mapNotNull(it::getChild).count { child ->
            child.isVisibleToUser && !child.isClickable && child.text?.toString() in titles
        } == 1 }
    }

    private fun selectedLabels(root: AccessibilityNodeInfo, pkg: String,
                               trusted: (AccessibilityNodeInfo) -> Boolean): List<String> {
        val tabs = root.findAccessibilityNodeInfosByViewId("$pkg:id/tabs").singleOrNull(trusted)
        if (tabs != null) {
            return (0 until tabs.childCount).mapNotNull(tabs::getChild)
                .filter { trusted(it) && it.isSelected }
                .map { it.contentDescription?.toString().orEmpty() }
        }
        // Fallback for Material3 BottomNavigationView / NavigationBar layouts without a legacy id/tabs container.
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        val labels = mutableListOf<String>()
        var visited = 0
        while (queue.isNotEmpty() && visited < 200) {
            val node = queue.removeFirst()
            visited++
            if (trusted(node) && node.isSelected) {
                val desc = node.contentDescription?.toString()?.trim()
                val text = node.text?.toString()?.trim()
                if (desc in titles) labels.add(desc!!)
                else if (text in titles) labels.add(text!!)
                else {
                    for (i in 0 until node.childCount) {
                        val child = node.getChild(i) ?: continue
                        val childText = child.text?.toString()?.trim()
                        if (trusted(child) && childText in titles) {
                            labels.add(childText!!)
                            break
                        }
                    }
                }
            }
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let(queue::add)
            }
        }
        return labels.distinct()
    }

    fun verify(root: AccessibilityNodeInfo?, pkg: String): Boolean {
        if (pkg !in supportedPackages || root?.packageName?.toString() != pkg) return false
        fun trusted(node: AccessibilityNodeInfo) =
            node.isVisibleToUser && node.packageName?.toString() == pkg && node.windowId == root.windowId
        if (pkg == zte) {
            val tab = zteAlarmTab(root) ?: return false
            val selected = (0 until tab.childCount).mapNotNull(tab::getChild).filter { trusted(it) && it.isSelected }
                .mapNotNull { it.text?.toString()?.takeIf(String::isNotBlank) }
            val visible = root.findAccessibilityNodeInfosByViewId("$pkg:id/alarms_list").any(::trusted)
            return visible && matches(pkg,selected,setOf("$pkg:id/alarms_list"))
        }
        val selected = selectedLabels(root, pkg, ::trusted)
        val ids = markers.map { "$pkg:id/$it" }.filter { id ->
            root.findAccessibilityNodeInfosByViewId(id).any(::trusted)
        }.toSet()
        return matches(pkg, selected, ids)
    }
}