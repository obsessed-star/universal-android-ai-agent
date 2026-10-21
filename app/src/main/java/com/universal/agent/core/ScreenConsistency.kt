package com.universal.agent.core

import org.json.JSONObject

object ScreenConsistency {
    fun canExecute(name: String, before: JSONObject, after: JSONObject, args: JSONObject = JSONObject()): Boolean {
        if(before.optString("package") != after.optString("package")) return false
        if(before.optInt("windowId",-1) != after.optInt("windowId",-1)) return false
        // Scrolling a still-visible list does not rely on old row IDs or labels.
        if(name in setOf("swipe","finish_task")) return true
        if(name in setOf("tap", "type_text") && args.optString("id").isNotBlank()) {
            fun target(screen: JSONObject): JSONObject? {
                return com.universal.agent.control.UiElements.find(screen.getJSONArray("nodes"),args.getString("id"))
            }
            val old=target(before) ?: return false
            val current=target(after) ?: return false
            return listOf("text", "description", "viewId", "bounds", "editable", "clickable", "actionId").all { old.opt(it)?.toString() == current.opt(it)?.toString() }
        }
        return signature(before) == signature(after)
    }
    /** Clock ticks must not invalidate a plan, but a changed app, target or list must. */
    fun signature(screen: JSONObject): String {
        val nodes=screen.getJSONArray("nodes")
        return screen.getString("package") + (0 until nodes.length()).map { nodes.getJSONObject(it) }
            .filterNot { it.optString("text").matches(Regex("\\d{1,2}:\\d{2}(?::\\d{2})?")) }
            .joinToString { listOf(it.optString("id"),it.optString("text"),it.optString("description"),it.optJSONArray("bounds"),it.optBoolean("clickable")).toString() }
    }
}
