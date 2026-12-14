package com.universal.agent.core

import android.view.accessibility.AccessibilityNodeInfo

/** Opening the clock app is not proof the requested tab is on screen. Never inspect alarm rows or change alarms. */
internal object AlarmDestination {
    private val supportedPackages = setOf("com.android.deskclock", "com.google.android.deskclock")
    private val titles = setOf("Alarm", "Alarms", "Alarmlar")
    private val markers = setOf("alarms_recycler_view", "alarms_list", "alarms_empty_view")

    fun matches(pkg: String, selectedTabLabels: List<String>, visibleViewIds: Set<String>): Boolean =
        pkg in supportedPackages && selectedTabLabels.singleOrNull() in titles &&
            markers.any { "$pkg:id/$it" in visibleViewIds }

    fun verify(root: AccessibilityNodeInfo?, pkg: String): Boolean {
        if (pkg !in supportedPackages || root?.packageName?.toString() != pkg) return false
        fun trusted(node: AccessibilityNodeInfo) =
            node.isVisibleToUser && node.packageName?.toString() == pkg && node.windowId == root.windowId
        val tabs = root.findAccessibilityNodeInfosByViewId("$pkg:id/tabs").singleOrNull(::trusted) ?: return false
        val selected = (0 until tabs.childCount).mapNotNull(tabs::getChild).filter { trusted(it) && it.isSelected }
            .map { it.contentDescription?.toString().orEmpty() }
        val ids = markers.map { "$pkg:id/$it" }.filter { id ->
            root.findAccessibilityNodeInfosByViewId(id).any(::trusted)
        }.toSet()
        return matches(pkg, selected, ids)
    }
}