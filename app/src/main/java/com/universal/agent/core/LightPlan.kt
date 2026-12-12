package com.universal.agent.core

import java.util.Locale

/** A plan contains only the capabilities Orbit knows how to authorize and verify. */
internal sealed interface LightStep {
    data class Settings(val section: String) : LightStep
    data class Phone(val action: PhoneTask.Action) : LightStep
    data class Chrome(val request: ChromeTask.Request) : LightStep
    data class Guide(val text: String) : LightStep
}

internal object LightPlan {
    private val tr = Locale.forLanguageTag("tr")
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
        is LightStep.Guide -> error("Sunucudan metin kabul edilmez")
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
            if (step is LightStep.Guide || (step is LightStep.Chrome && step.request.value.isNotEmpty())) return null
            step
        }
    }

    private fun single(text: String): LightStep? {
        LocalTaskPlanner.section(text)?.let { return LightStep.Settings(it) }
        PhoneTask.parse(text)?.let { return LightStep.Phone(it) }
        ChromeTask.request(text)?.let { return LightStep.Chrome(it) }
        val folded = text.lowercase(tr).trimEnd('?', '.', '!').replace('’', '\'')
        val guide = when (folded) {
            "whatsapp'ta görüntülü arama nasıl yapılır", "whatsapp üzerinden nasıl görüntülü ararım" ->
                "WhatsApp’ta görüşmek istediğin kişinin sohbetini aç. Üstteki kamera simgesine dokun. İzin sorulursa kamera ve mikrofon seçeneklerini kontrol et."
            "mhrs'de randevu almayı adım adım anlat", "mhrs'den nasıl randevu alırım", "mhrs randevusu nasıl alınır" ->
                "MHRS uygulamasında kendin giriş yap. Hastane randevusunu seç, il ve klinik belirle. Uygun gün ve saati seçip hastaneyi ve tarihi kontrol et. Son onayı sen ver."
            "tahlil sonuçlarıma nereden bakabilirim", "tahlil sonuçlarımı nerede görebilirim" ->
                "e-Nabız’a kendin giriş yap. Tahlillerim bölümünü açıp tarih aralığını seç. Giriş bilgilerini veya sonuçlarını buraya yazma."
            "telefonun zil sesini nasıl yükseltirim", "zil sesini nasıl yükseltirim" ->
                "Ses ayarlarını aç. Zil sesi düzeyi çubuğunu sağa kaydır. Ses gelmezse sessiz modu ve Rahatsız Etmeyin ayarını kontrol et."
            "yazıları nasıl büyütürüm", "yazı boyutunu nasıl büyütürüm" ->
                "Ekran ayarlarında Yazı boyutu seçeneğini bul. Bir kademe büyütüp örneği kontrol et. Aynı çubuktan eski boyuta dönebilirsin."
            else -> return null
        }
        return LightStep.Guide(guide)
    }
}
