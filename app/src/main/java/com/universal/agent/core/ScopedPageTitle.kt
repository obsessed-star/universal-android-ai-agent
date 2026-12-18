package com.universal.agent.core

import org.json.JSONObject

/** Page requests require an actual native heading, never a menu row visible on a parent page. */
internal object ScopedPageTitle {
    private val explicit = Regex(
        """(?i)^(?:please )?open\s+(?:the\s+)?(?:['‘’])?([\p{L}\p{N} &-]{2,70}?)(?:['‘’])?\s+(?:subpage|page|screen)(?:\s+in\s+[\p{L}\p{N} &-]{2,45})?(?:\s+without\s+(?:changing (?:anything|any settings)|modifying anything))?[.!?]?$"""
    )
    private val headingIds = setOf("action_bar_title", "base_sink_page_primary_title",
        "collapsing_toolbar_title", "toolbar_title", "screen_title", "page_title")

    private fun norm(text: String) = LocalSpelling.fold(text.lowercase(java.util.Locale.ROOT))
        .replace("&", " and ").replace(Regex("\\s+"), " ").trim()

    fun requested(command: String, settings: Boolean): Set<String> {
        val name = if (settings) ScopedAppNavigation.quotedPage(command) else null
        val normalized = norm(name ?: explicit.matchEntire(command.trim())?.groupValues?.get(1) ?: return emptySet())
        if (normalized.isBlank()) return emptySet()
        val result = mutableSetOf(normalized)
        if (settings) {
            // The command may include the parent category; verify the destination, not the parent.
            listOf("display ", "accessibility ", "apps ", "settings ").forEach {
                if (normalized.startsWith(it) && normalized.removePrefix(it).count(Char::isLetter) >= 4)
                    result += normalized.removePrefix(it)
            }
        }
        return result
    }

    fun heading(screen: JSONObject, titles: Set<String>): String? {
        if (titles.isEmpty()) return null
        val nodes = screen.optJSONArray("nodes") ?: return null
        val limit = screen.optInt("height", 0) * 18 / 100
        for (i in 0 until nodes.length()) {
            val node = nodes.optJSONObject(i) ?: continue
            val native = node.optString("source").isBlank()
            val caption = node.optString("text").trim()
            val viewId = node.optString("viewId").substringAfterLast('/')
            val top = node.optJSONArray("bounds")?.optInt(1, Int.MAX_VALUE) ?: Int.MAX_VALUE
            val ownId = node.optString("id")
            val actionId = node.optString("actionId")
            if (native && norm(caption) in titles && !node.optBoolean("clickable") &&
                !node.optBoolean("checkable") && !node.optBoolean("editable") &&
                (actionId.isBlank() || actionId == ownId) &&
                (viewId in headingIds || (node.optBoolean("heading") && top in 0..limit) ||
                    (screen.optString("package") == "com.android.settings" && viewId.isBlank() && top in 0..limit)))
                return caption
        }
        return null
    }
}
