package com.universal.agent.core

import java.util.Locale
import org.json.JSONObject

/** Local actions require a whole-command match. Saved workflows still contain only Settings steps. */
object LocalTaskPlanner {
    fun supports(command: String): Boolean = LightPlan.parse(command) != null

    private val turkish = Locale.forLanguageTag("tr")
    private val spaces = Regex("""\s+""")
    private val navigation = Regex(
        """(?:(?:lütfen|bana) )?(?:(?:telefonun|telefon|telefonumun|telefonumdaki|sistem) )?""" +
            """(.+) (?:aç|göster|bul|gir|git|(?:açar mısın|açabilir misin|gösterir misin|gösterebilir misin)\??)(?: lütfen)?"""
    )
    private val settingsPage = Regex("""(?:(.+) )?ayar(?:lar|ları|larını|lara|larına|larımı|larıma)?""")

    private val subjects = mapOf(
        "" to "general", "bluetooth" to "bluetooth", "mavi diş" to "bluetooth",
        "wifi" to "wifi", "wi-fi" to "wifi", "wi fi" to "wifi", "wıfı" to "wifi", "wı-fı" to "wifi",
        "wı fı" to "wifi", "kablosuz" to "wifi", "kablosuz ağ" to "wifi", "internet" to "wifi",
        "ekran" to "display", "görüntü" to "display", "ses" to "sound", "ses ve titreşim" to "sound",
        "sesler ve titreşim" to "sound", "erişilebilirlik" to "accessibility", "depolama" to "storage",
        "depolama alanı" to "storage", "uygulama" to "apps", "uygulamalar" to "apps"
    )
    private val foldedSubjects = subjects.mapKeys { LocalSpelling.fold(it.key) }
    private val appListLabels = setOf("tüm uygulamaları", "yüklü uygulamaları", "uygulama listesini")
    private val foldedAppListLabels = appListLabels.map(LocalSpelling::fold).toSet()
    private val foldedNavigation = Regex(LocalSpelling.foldLetters(navigation.pattern))
    private val foldedSettingsPage = Regex(LocalSpelling.foldLetters(settingsPage.pattern))
    // This opens the Android Settings page, not the Accessibility Menu shortcut or a service.
    private val accessibilityNavigation = Regex("""(?:erişilebilirlik|erişebilirlik) (?:menü(?:sü|sünü|süne)|bölüm(?:ü|ünü|üne)|ekran(?:ı|ını|ına))""")
    private val foldedAccessibilityNavigation = Regex(LocalSpelling.foldLetters(accessibilityNavigation.pattern))

    fun section(command: String): String? = sectionInternal(command, false)

    internal fun spellingFallback(command: String): String? = sectionInternal(command, true)

    private fun sectionInternal(command: String, tolerant: Boolean): String? {
        val original = command.trim().trimEnd('.', '!').lowercase(turkish).replace(spaces, " ").replace('‑', '-')
        val text = if (tolerant) LocalSpelling.fold(original) else original
        val page = (if (tolerant) foldedNavigation else navigation).matchEntire(text)?.groupValues?.get(1) ?: return null
        if (page in (if (tolerant) foldedAppListLabels else appListLabels)) return "apps"
        if ((if (tolerant) foldedAccessibilityNavigation else accessibilityNavigation).matches(page)) return "accessibility"
        val subject = (if (tolerant) foldedSettingsPage else settingsPage).matchEntire(page)?.groupValues?.get(1) ?: return null
        if (subject == (if (tolerant) "erisebilirlik" else "erişebilirlik")) return "accessibility"
        return (if (tolerant) foldedSubjects else subjects)[subject]
    }

    private val titles = mapOf(
        "general" to setOf("settings", "ayarlar"),
        "bluetooth" to setOf("bluetooth", "connected devices", "bağlı cihazlar"),
        "wifi" to setOf("wi-fi", "wi‑fi", "wifi", "wlan", "internet", "kablosuz"),
        "display" to setOf("display", "display & touch", "display & brightness", "display and brightness", "ekran", "ekran ve dokunma", "ekran ve parlaklık"),
        "sound" to setOf("sound", "sound & vibration", "sound and vibration", "sounds and vibration", "ses", "ses ve titreşim", "sesler ve titreşim"),
        "accessibility" to setOf("accessibility", "erişilebilirlik"),
        "storage" to setOf("storage", "depolama"),
        "apps" to setOf("apps", "applications", "app management", "all apps", "uygulamalar", "uygulama yönetimi", "tüm uygulamalar")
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
            val turkishTitle = title.lowercase(turkish)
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
            val viewId = resource.removePrefix("${expectedPackage}:id/")
            (viewId in headingIds && (rootTitle in headings || turkishTitle in headings)) ||
                (section == "general" && viewId == "search_bar_title" && (rootTitle in homeSearchTitles || turkishTitle in homeSearchTitles))
        }
    }

    fun label(section: String) = when(section) {
        "bluetooth" -> "Bluetooth"
        "wifi" -> "Wi-Fi"
        "display" -> "Ekran"
        "sound" -> "Ses"
        "accessibility" -> "Erişilebilirlik"
        "storage" -> "Depolama"
        "apps" -> "Uygulama"
        else -> "Genel"
    }
}
