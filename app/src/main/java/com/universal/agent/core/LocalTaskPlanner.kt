package com.universal.agent.core

import java.util.Locale

/** Only explicit settings navigation belongs to the offline demonstration. */
object LocalTaskPlanner {
    fun section(command: String): String? {
        val text = command.lowercase(Locale.forLanguageTag("tr")).trim().trimEnd('.', '!').replace("wi-fi", "wifi")
        val match = Regex("^(?:telefonun |telefon |sistem )?(?:(bluetooth|wifi|wi fi|ekran|görüntü|depolama|uygulama) )?ayar(?:lar|ları|larını|lara|larına|larımı|larını)? (?:aç|göster|bul|gir)$").matchEntire(text) ?: return null
        return when(match.groupValues[1]) {
            "bluetooth" -> "bluetooth"; "wifi", "wi fi" -> "wifi"; "ekran", "görüntü" -> "display"
            "depolama" -> "storage"; "uygulama" -> "apps"; else -> "general"
        }
    }
    fun label(section: String) = when(section) {
        "bluetooth" -> "Bluetooth"; "wifi" -> "Wi-Fi"; "display" -> "Ekran"; "storage" -> "Depolama"; "apps" -> "Uygulama"; else -> "Genel"
    }
}
