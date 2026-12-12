package com.universal.agent.core

import java.util.Locale
import org.json.JSONObject

/** Local actions require a whole-command match. Saved workflows still contain only Settings steps. */
object LocalTaskPlanner {
    fun supports(command: String): Boolean = section(command) != null || ChromeTask.parse(command) != null

    fun section(command: String): String? {
        val text = command.lowercase(Locale.forLanguageTag("tr")).trim().trimEnd('.', '!').replace("wi-fi", "wifi")
        val match = Regex("^(?:telefonun |telefon |sistem )?(?:(bluetooth|wifi|wi fi|ekran|görüntü|depolama|uygulama) )?ayar(?:lar|ları|larını|lara|larına|larımı|larını)? (?:aç|göster|bul|gir)$").matchEntire(text) ?: return null
        return when(match.groupValues[1]) {
            "bluetooth" -> "bluetooth"; "wifi", "wi fi" -> "wifi"; "ekran", "görüntü" -> "display"
            "depolama" -> "storage"; "uygulama" -> "apps"; else -> "general"
        }
    }
    private val titles = mapOf(
        "general" to setOf("settings", "ayarlar"),
        "bluetooth" to setOf("bluetooth", "connected devices", "bağlı cihazlar"),
        "wifi" to setOf("wi-fi", "wi‑fi", "wifi", "wlan", "internet", "kablosuz"),
        "display" to setOf("display", "display & touch", "ekran", "ekran ve dokunma"),
        "storage" to setOf("storage", "depolama"),
        "apps" to setOf("apps", "applications", "app management", "uygulamalar", "uygulama yönetimi")
    )
    val sections: Set<String> get() = titles.keys.toSet()
    private val headingIds = setOf("action_bar_title", "collapsing_toolbar", "toolbar", "settings_homepage_title", "base_sink_page_primary_title")

    private val homeSearchTitles = setOf("search settings", "ayarlarda ara", "ayarlarda arama yap")

    fun verify(section: String, expectedPackage: String, screen: JSONObject): Boolean {
        if (expectedPackage.isBlank() || screen.optString("package") != expectedPackage) return false
        val headings = titles[section] ?: return false
        val nodes = screen.optJSONArray("nodes") ?: return false
        return (0 until nodes.length()).any { index ->
            val node = nodes.optJSONObject(index) ?: return@any false
            val resource = node.optString("viewId")
            if (node.optBoolean("clickable")) return@any false
            val title = node.optString("text").ifBlank { node.optString("description") }.trim()
            val rootTitle = title.lowercase(Locale.ROOT)
            val turkishTitle = title.lowercase(Locale.forLanguageTag("tr"))
            if (section == "apps" && resource.isEmpty() && (rootTitle == "all apps" || turkishTitle == "tüm uygulamalar")) {
                // The AOSP Compose Settings list has no resource IDs in its top app bar.
                val bar = node.optString("id").substringBeforeLast('.', "")
                if (bar.isEmpty()) return@any false
                val labels = (0 until nodes.length()).mapNotNull { childIndex ->
                    val child = nodes.optJSONObject(childIndex) ?: return@mapNotNull null
                    child.optString("description").takeIf { child.optString("id").startsWith("$bar.") }
                }
                return@any labels.any { it in setOf("Navigate up", "Yukarı git") } && labels.any { it in setOf("Search", "Ara") }
            }
            if (!resource.startsWith("${expectedPackage}:id/")) return@any false
            val viewId = resource.substringAfterLast('/')
            (viewId in headingIds && (rootTitle in headings || turkishTitle in headings)) ||
                (section == "general" && viewId == "search_bar_title" && (rootTitle in homeSearchTitles || turkishTitle in homeSearchTitles))
        }
    }

    fun label(section: String) = when(section) {
        "bluetooth" -> "Bluetooth"; "wifi" -> "Wi-Fi"; "display" -> "Ekran"; "storage" -> "Depolama"; "apps" -> "Uygulama"; else -> "Genel"
    }
}
