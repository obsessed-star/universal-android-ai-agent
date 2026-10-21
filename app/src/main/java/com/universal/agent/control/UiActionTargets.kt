package com.universal.agent.control

import org.json.JSONArray
import org.json.JSONObject

/** Link captions to their real clickable container; do not repeatedly tap inert text. */
object UiActionTargets {
    fun resolve(nodes: JSONArray, id: String, maxCaptionGap: Int): String {
        val all=(0 until nodes.length()).map { nodes.getJSONObject(it) }
        val label=all.firstOrNull { it.optString("id") == id } ?: return id
        if(label.optBoolean("clickable") || label.optBoolean("editable")) return id
        val ancestors=all.filter { it.optBoolean("clickable") && id.startsWith(it.optString("id")+".") }
        ancestors.maxByOrNull { it.optString("id").length }?.let { return it.getString("id") }
        val b=label.optJSONArray("bounds") ?: return id
        val parent=id.substringBeforeLast('.',"")
        return all.filter { candidate ->
            val c=candidate.optJSONArray("bounds") ?: return@filter false
            val overlap=minOf(b.getInt(2),c.getInt(2))-maxOf(b.getInt(0),c.getInt(0))
            candidate.optBoolean("clickable") && candidate.optString("id").substringBeforeLast('.',"") == parent &&
                overlap > 0 && overlap.toDouble()/maxOf(1,minOf(b.getInt(2)-b.getInt(0),c.getInt(2)-c.getInt(0))) >= .65 &&
                b.getInt(1)-c.getInt(3) in 0..maxCaptionGap
        }.minByOrNull { b.getInt(1)-it.getJSONArray("bounds").getInt(3) }?.getString("id") ?: id
    }
}
