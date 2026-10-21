package com.universal.agent.core

import org.json.JSONObject

object ScreenConsistency {
    fun canExecute(name: String, before: JSONObject, after: JSONObject): Boolean {
        if(before.optString("package") != after.optString("package")) return false
        if(before.optInt("windowId",-1) != after.optInt("windowId",-1)) return false
        // Scrolling a still-visible list does not rely on old row IDs or labels.
        if(name == "swipe") return true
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
