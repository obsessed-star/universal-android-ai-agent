package com.universal.agent.storage

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

internal class TaskRunStore(context: Context) {
    private val prefs = context.getSharedPreferences("task_run_metrics_v1", Context.MODE_PRIVATE)
    private fun records(): JSONArray = runCatching { JSONArray(prefs.getString("runs", "[]")) }.getOrElse { JSONArray() }

    fun add(report: JSONObject) {
        val previous = records()
        val retained = JSONArray().put(report)
        for (i in 0 until minOf(19, previous.length())) retained.put(previous.getJSONObject(i))
        prefs.edit().putString("runs", retained.toString()).apply()
    }

    fun recent(): List<JSONObject> {
        val entries = records()
        return (0 until entries.length()).mapNotNull(entries::optJSONObject)
    }

    fun clear() { prefs.edit().clear().apply() }
}
