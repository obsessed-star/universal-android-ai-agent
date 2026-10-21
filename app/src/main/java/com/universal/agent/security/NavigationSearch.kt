package com.universal.agent.security

object NavigationSearch {
    fun allowed(pkg: String, viewId: String, text: String): Boolean =
        pkg in setOf("com.android.settings", "com.android.settings.intelligence") &&
            viewId.substringAfter(":id/") in setOf("search_src_text", "search_edit_text", "search_field", "search_query") &&
            text.length <= 120 && '\n' !in text && '\r' !in text
}
