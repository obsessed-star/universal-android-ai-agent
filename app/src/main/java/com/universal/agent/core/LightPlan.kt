package com.universal.agent.core

/** A plan contains only the capabilities Orbit knows how to authorize and verify. */
internal sealed interface LightStep {
    data class Settings(val section: String) : LightStep
    data class Phone(val action: PhoneTask.Action) : LightStep
    data class Chrome(val request: ChromeTask.Request) : LightStep
    data class Local(val action: LocalAction) : LightStep
}

internal object LightPlan {
    private val separator = Regex("""(?:,?\s+(?:ve sonra|sonra|ardından|daha sonra)\s+|,\s*|\s+ve\s+)""", RegexOption.IGNORE_CASE)
    private val words = Regex("""\s+""")
    private val cloudIds = mapOf(
        "SETTINGS" to "general", "DISPLAY" to "display", "WIFI" to "wifi", "BLUETOOTH" to "bluetooth",
        "STORAGE" to "storage", "APPS" to "apps", "SOUND" to "sound", "ACCESSIBILITY" to "accessibility"
    )

    // No model-provided arguments, package names, coordinate taps or permission changes.
    fun suggestion(id: String): LightStep? = cloudIds[id]?.let { LightStep.Settings(it) } ?: when(id) {
        "HOME" -> LightStep.Phone(PhoneTask.Action.HOME)
        "WIFI_STATUS" -> LightStep.Phone(PhoneTask.Action.WIFI_STATUS)
        "STORAGE_FREE" -> LightStep.Phone(PhoneTask.Action.STORAGE_FREE)
        "CHROME" -> LightStep.Chrome(ChromeTask.Request(ChromeTask.Action.OPEN))
        "NEW_TAB" -> LightStep.Chrome(ChromeTask.Request(ChromeTask.Action.NEW_TAB))
        else -> null
    }

    fun preview(step: LightStep): String = when (step) {
        is LightStep.Settings -> LocalTaskPlanner.label(step.section) + " ayarlarını aç"
        is LightStep.Phone -> when (step.action) {
            PhoneTask.Action.HOME -> "Ana ekrana dön"
            PhoneTask.Action.WIFI_STATUS -> "Wi-Fi durumunu göster"
            PhoneTask.Action.STORAGE_FREE -> "Boş alanı göster"
            else -> error("Sunucu bu uygulamayı açamaz")
        }
        is LightStep.Chrome -> when(step.request.action) {
            ChromeTask.Action.OPEN -> "Chrome'u aç"
            ChromeTask.Action.NEW_TAB -> "Chrome'da yeni sekme aç"
            else -> error("Sunucu bu tarayıcı işlemini başlatamaz")
        }
        is LightStep.Local -> when (step.action) {
            LocalAction.BRIGHTNESS_UP -> "Ekran parlaklığını küçük bir adım artır"
            LocalAction.FONT_UP -> "Telefon yazılarını bir kademe büyüt"
            LocalAction.MEDIA_UP -> "Medya sesini bir kademe yükselt"
            LocalAction.MEDIA_MAX -> "Medya sesini en yüksek seviyeye çıkar"
            LocalAction.RING_UP -> "Zil sesini bir kademe yükselt"
            LocalAction.RING_MAX -> "Zil sesini en yüksek seviyeye çıkar"
            else -> error("Bu işlem yalnızca cihazdan başlatılabilir")
        }
    }

    fun parse(command: String): List<LightStep>? {
        if (command.isBlank() || command.length > 480 || command.any { it.isISOControl() }) return null
        val text = command.trim().replace(words, " ")
        single(text)?.let { return listOf(it) }
        // Resolve the entire request before acting. Never split a URL, query or quoted text into commands.
        if (text.contains("://") || text.contains('"') || text.contains('“')) return null
        val parts = separator.split(text)
        if (parts.size !in 2..3) return null
        return parts.map { part ->
            val step = single(part) ?: return null
            if (step is LightStep.Local || (step is LightStep.Chrome && step.request.value.isNotEmpty())) return null
            step
        }
    }

    private fun single(text: String): LightStep? {
        LocalTaskPlanner.section(text)?.let { return LightStep.Settings(it) }
        PhoneTask.parse(text)?.let { return LightStep.Phone(it) }
        ChromeTask.request(text)?.let { return LightStep.Chrome(it) }
        LocalAction.parse(text)?.let { return LightStep.Local(it) }
        if (!LocalSpelling.eligible(text)) return null
        LocalTaskPlanner.spellingFallback(text)?.let { return LightStep.Settings(it) }
        return PhoneTask.spellingFallback(text)?.let { LightStep.Phone(it) }
    }
}
