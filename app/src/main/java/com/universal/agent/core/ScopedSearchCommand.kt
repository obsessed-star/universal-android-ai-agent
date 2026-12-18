package com.universal.agent.core

/** One user-supplied query for a named application; never an arbitrary editor or a send action. */
internal object ScopedSearchCommand {
    data class Request(val app: String, val query: String)
    private val english = Regex("""(?i)^(?:please\s+)?search\s+in\s+([\p{L}\p{N} ._-]{1,60}?)\s+for\s+["“]([^"“”\r\n]{1,120})["”][.!?]?$""")
    private val turkish = Regex("""(?iu)^(?:lütfen\s+)?([\p{L}\p{N} ._-]{1,60}?)\s+(?:içinde|icinde)\s+["“]([^"“”\r\n]{1,120})["”]\s+ara[.!?]?$""")
    private val searchIds = setOf("search_src_text", "search_edit_text", "search_field", "search_query",
        "search_input", "search_text", "search_omnibox_edit_text", "search_omnibox_text_box", "query_field")

    fun parse(command: String): Request? {
        if (command.length > 210 || command.any(Char::isISOControl)) return null
        val match = english.matchEntire(command.trim()) ?: turkish.matchEntire(command.trim()) ?: return null
        val app = match.groupValues[1].trim()
        val query = match.groupValues[2]
        return Request(app, query).takeIf { app.isNotBlank() && query.isNotBlank() }
    }

    fun allowedField(packageName: String, viewId: String): Boolean =
        packageName.isNotBlank() && viewId.startsWith("$packageName:id/") &&
            viewId.substringAfter(":id/") in searchIds
}
