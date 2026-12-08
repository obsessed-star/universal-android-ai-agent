package com.universal.agent.core

import org.json.JSONObject

/** Identifies an inline task pane by its visible requirement rows and bulk control. */
object RewardTaskRows {
    private val fraction = Regex("""(?<![0-9])([0-9]{1,7})\s*/\s*([0-9]{1,7})(?![0-9])""")

    data class Progress(val current: Long, val required: Long) {
        val complete get() = required > 0 && current == required
    }

    fun progress(caption: String): List<Progress> = fraction.findAll(caption).map {
        Progress(it.groupValues[1].toLong(), it.groupValues[2].toLong())
    }.toList()

    fun inlineProgress(screen: JSONObject, bulkButton: JSONObject): List<Progress> {
        val width = screen.optInt("width")
        val height = screen.optInt("height")
        val bulk = bulkButton.optJSONArray("bounds") ?: return emptyList()
        val nodes = screen.optJSONArray("nodes") ?: return emptyList()
        if (width <= 0 || height <= 0 || bulk.optInt(0) < width / 2 || bulk.optInt(1) < height * .65) return emptyList()
        val content = (0 until nodes.length()).mapNotNull { nodes.optJSONObject(it) }.filter { node ->
            val bounds = node.optJSONArray("bounds") ?: return@filter false
            !node.optBoolean("focusedLocalText") && !node.optBoolean("password") && !node.optBoolean("editable") &&
                bounds.optInt(0) >= width / 2 && bounds.optInt(1) > height * .12 &&
                bounds.optInt(3) < bulk.optInt(1)
        }
        val counters = content.mapNotNull { node ->
            val bounds = node.getJSONArray("bounds")
            val caption = node.optString("text").ifBlank { node.optString("description") }
            if (bounds.optInt(2) < bulk.optInt(0)) return@mapNotNull null
            val counters = progress(caption)
            if (counters.size != 1) return@mapNotNull null
            val y = centerY(node)
            val hasTaskCaption = caption.count(Char::isLetter) >= 5 || content.any { neighbor ->
                neighbor.getJSONArray("bounds").optInt(2) <= bounds.optInt(0) &&
                    kotlin.math.abs(centerY(neighbor) - y) <= height * .045 &&
                    neighbor.optString("text").count(Char::isLetter) >= 5
            }
            if (hasTaskCaption) y to counters.single() else null
        }
        return if (counters.size >= 2 &&
            counters.maxOf { it.first } - counters.minOf { it.first } >= height * .12
        ) counters.map { it.second } else emptyList()
    }

    private fun centerY(node: JSONObject): Int = node.getJSONArray("bounds").let { (it.optInt(1) + it.optInt(3)) / 2 }
}
