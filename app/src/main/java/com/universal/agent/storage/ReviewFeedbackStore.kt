package com.universal.agent.storage

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Optional research records contain only normalized decisions and known Settings section IDs. */
internal class ReviewFeedbackStore(context: Context) {
    private val prefs = context.getSharedPreferences("orbit_review_feedback_v1", Context.MODE_PRIVATE)
    var enabled: Boolean
        get() = prefs.getBoolean("consent", false)
        set(value) { prefs.edit().putBoolean("consent", value).apply() }

    private fun entries(): JSONArray = runCatching { JSONArray(prefs.getString("records", "[]")) }.getOrElse { JSONArray() }

    fun record(action: String, requestedSection: String?, appliedSection: String?, decision: String) {
        if (!enabled) return
        val previous = entries()
        val records = JSONArray().put(JSONObject().put("action", action).put("decision", decision)
            .put("requestedSection", requestedSection ?: JSONObject.NULL)
            .put("appliedSection", appliedSection ?: JSONObject.NULL))
        for (i in 0 until minOf(previous.length(), 199)) records.put(previous.getJSONObject(i))
        prefs.edit().putString("records", records.toString()).apply()
    }

    fun size(): Int = entries().length()
    fun export(): String = JSONObject().put("version", 1).put("examples", entries()).toString(2)
    fun delete() { prefs.edit().remove("records").apply() }
    fun clear() { prefs.edit().clear().apply() }
}
