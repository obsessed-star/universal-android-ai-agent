package com.universal.agent.core

import org.json.JSONObject
import java.util.Locale

/** Receiving folders on an observed mailbox. A "Gifts" control elsewhere remains ambiguous. */
object RewardMailTabs {
    private val titles = setOf("posta", "mail", "mailbox")
    private val folders = setOf(
        "sistem", "system", "gelen kutusu", "inbox", "hediyeler", "gifts"
    )

    fun entries(screen: JSONObject): List<JSONObject> {
        val nodes = screen.optJSONArray("nodes") ?: return emptyList()
        val width = screen.optInt("width")
        val height = screen.optInt("height")
        if (width <= 0 || height <= 0) return emptyList()
        val visible = (0 until nodes.length()).mapNotNull { nodes.optJSONObject(it) }.filter {
            !it.optBoolean("focusedLocalText") && !it.optBoolean("password") && !it.optBoolean("editable")
        }
        if (visible.none { node ->
                caption(node) in titles && node.optJSONArray("bounds")?.optInt(1)?.let { it in 0..height / 8 } == true
            }) return emptyList()
        val tabs = visible.filter { node ->
            val bounds = node.optJSONArray("bounds") ?: return@filter false
            caption(node) in folders && node.optString("id").isNotBlank() &&
                bounds.optInt(0) >= 0 && bounds.optInt(2) <= width / 4 && bounds.optInt(1) > height / 8
        }
        return if (tabs.map(::caption).distinct().size >= 2) tabs else emptyList()
    }

    private fun caption(node: JSONObject) =
        node.optString("text").ifBlank { node.optString("description") }.trim().lowercase(Locale.ROOT)
}
