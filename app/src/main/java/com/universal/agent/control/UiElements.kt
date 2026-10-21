package com.universal.agent.control

import org.json.JSONArray
import org.json.JSONObject

object UiElements {
    fun find(nodes: JSONArray, value: String): JSONObject? {
        if(value.isBlank()) return null
        val all=(0 until nodes.length()).map { nodes.getJSONObject(it) }
        all.firstOrNull { it.optString("id") == value }?.let { return it }
        val resourceMatches=all.filter { it.optString("viewId").isNotBlank() &&
            (it.optString("viewId") == value || it.optString("viewId").substringAfter(":id/") == value) }
        if(resourceMatches.size == 1) return resourceMatches.single()
        if(resourceMatches.isNotEmpty()) return null
        return all.filter { it.optString("text") == value || it.optString("description") == value }.singleOrNull()
    }
}
