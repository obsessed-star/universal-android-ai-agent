package com.universal.agent.core

/** A plan contains only the capabilities Orbit knows how to authorize and verify. */
internal sealed interface LightStep {
    data class Settings(val section: String) : LightStep
    data class Phone(val action: PhoneTask.Action) : LightStep
    data class Chrome(val request: ChromeTask.Request) : LightStep
    data class Local(val action: LocalAction) : LightStep
}

internal object LightPlan {
    private const val continuation = "(?:ve sonra|sonra|ardından|daha sonra)"
    private val questionBoundary = Regex("""\?\s+(?:$continuation\s+)?""", RegexOption.IGNORE_CASE)
    private val separator = Regex("""(?:${questionBoundary.pattern}|(?:,\s*|\s+)$continuation\s+|,\s*|\s+ve\s+)""", RegexOption.IGNORE_CASE)
    private val words = Regex("""\s+""")
    private val courtesyStart = Regex("""^(?:kusura bakma|bir ricam var|lütfen|lutfen),\s+""", RegexOption.IGNORE_CASE)
    private val courtesyEnd = Regex(""",\s*(?:olur mu|lütfen|lutfen)[?.!]*$""", RegexOption.IGNORE_CASE)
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
            PhoneTask.Action.BATTERY_LEVEL -> "Pil yüzdesini göster"
            PhoneTask.Action.STORAGE_FREE -> "Boş alanı göster"
            PhoneTask.Action.ALARMS -> "Kurulu alarmların listesini aç"
            PhoneTask.Action.CAMERA -> "Kamerayı aç (fotoğraf çekilmez)"
            PhoneTask.Action.PHOTOS -> "Galeriyi aç (fotoğraf paylaşılmaz)"
            PhoneTask.Action.CONTACTS -> "Kişiler uygulamasını aç"
            else -> error("Bu telefon işlemi önerilemez")
        }
        is LightStep.Chrome -> when(step.request.action) {
            ChromeTask.Action.OPEN -> "Chrome'u aç"
            ChromeTask.Action.NEW_TAB -> "Chrome'da yeni sekme aç"
            ChromeTask.Action.BACK -> "Chrome’da önceki sayfaya dön"
            ChromeTask.Action.SCROLL_DOWN -> "Chrome’da sayfayı aşağı kaydır"
            ChromeTask.Action.SEARCH -> "Chrome’da ara: ${step.request.value}"
            ChromeTask.Action.FIND -> "Chrome’da bu sayfada bul: ${step.request.value}"
            else -> error("Bu tarayıcı işlemi önerilemez")
        }
        is LightStep.Local -> when (step.action) {
            LocalAction.BRIGHTNESS_UP -> "Ekran parlaklığını küçük bir adım artır"
            LocalAction.FONT_UP -> "Telefon yazılarını bir kademe büyüt"
            LocalAction.MEDIA_UP -> "Medya sesini bir kademe yükselt"
            LocalAction.MEDIA_MAX -> "Medya sesini en yüksek seviyeye çıkar"
            LocalAction.RING_UP -> "Zil sesini bir kademe yükselt"
            LocalAction.RING_MAX -> "Zil sesini en yüksek seviyeye çıkar"
            LocalAction.FONT_OPEN -> "Yazı boyutu ayarını aç (boyut değişmez)"
            LocalAction.SCREENSHOT -> "Ekran görüntüsü al (Android izin isteyebilir)"
            LocalAction.PAGE_ZOOM -> "Yalnızca Chrome’daki sayfa metnini büyüt"
            LocalAction.KEYBOARD_UP -> "Klavyenin boyutunu büyüt"
            LocalAction.RECENT_PHOTO -> "Son fotoğrafı paylaşmadan aç"
            else -> error("Bu işlem yalnızca cihazdan başlatılabilir")
        }
    }

    private val numberPrefix = Regex("""^[0-9]{1,2}[.)](?:\s|$)""")
    private val inlineNumberBoundary = Regex(""" +(?=[0-9]{1,2}[.)](?: |$))""")

    private fun startsNumbered(command: String): Boolean = numberPrefix.containsMatchIn(command.trimStart())

    fun isFormatted(command: String): Boolean =
        startsNumbered(command) || command.any { it == '\n' || it == '\r' || it == ';' }

    const val rejectedListTitle = "Listeyi çalıştırmadım"
    const val listInstructions =
        "Her adımı ayrı satıra yaz. En fazla üç tanınan durum sorgusu veya ayar ekranı açma komutu birlikte çalışır."
    const val rejectedListMessage = "$rejectedListTitle. $listInstructions"

    /** Called only after full local parsing failed. Recognized fragments are evidence of a list, never steps to run. */
    fun expectsCompleteLocalPlan(command: String): Boolean {
        if (isFormatted(command)) return true
        if (command.length > 480) return false
        val text = command.trim().replace(words, " ")
        val breaks = separator.findAll(text).map { it.range }.toList()
        if (breaks.isEmpty()) return false
        var previousEnd = 0
        for (range in breaks) {
            val explicitConnector = range.any { text[it].isLetter() || text[it] == '?' }
            if (single(text.substring(0, range.first).trim()) != null ||
                single(text.substring(previousEnd, range.first).trim()) != null ||
                (explicitConnector && single(text.substring(range.last + 1).trim()) != null)) return true
            previousEnd = range.last + 1
        }
        return false
    }

    fun parse(command: String): List<LightStep>? {
        if (command.isBlank() || command.length > 480) return null
        val normalized = command.replace("\r\n", "\n")
        if (normalized.any { (it.isISOControl() && it != '\n') || Character.getType(it) == Character.FORMAT.toInt() }) return null
        if ('\n' !in normalized) {
            val text = normalized.trim().replace(words, " ")
            // A single explicit Chrome URL or search can legitimately contain a semicolon.
            val unwrapped = text.replace(courtesyStart, "").replace(courtesyEnd, "").trim()
            single(unwrapped)?.let { return listOf(it) }
            if (!isFormatted(text)) return ordinarySequence(text)
        }
        return formattedSequence(normalized.trim())
    }

    private fun ordinarySequence(text: String): List<LightStep>? {
        if (containsPayloadMarker(text)) return null
        val breaks = separator.findAll(text).map { it.range }.toList()
        var result: List<LightStep>? = null
        val separateQuestions = questionBoundary.containsMatchIn(text)

        fun stepBetween(start: Int, end: Int): LightStep? =
            single(text.substring(start, end).trim())?.takeUnless { step ->
                if (separateQuestions) {
                    step !is LightStep.Settings && (step !is LightStep.Phone || !PhoneTask.isSafeListAction(step.action))
                } else {
                    step is LightStep.Local || (step is LightStep.Chrome && step.request.value.isNotEmpty())
                }
            }

        // A conjunction or comma can be part of a complete command. Accept only a full,
        // unambiguous plan, keeping the existing three-step cap and action restrictions.
        fun search(start: Int, steps: List<LightStep>): Boolean {
            if (steps.isNotEmpty()) {
                stepBetween(start, text.length)?.let { last ->
                    val candidate = steps + last
                    if (result != null && result != candidate) return false
                    result = candidate
                }
            }
            if (steps.size == 2) return true
            for (range in breaks) {
                if (range.first <= start) continue
                val next = stepBetween(start, range.first) ?: continue
                if (!search(range.last + 1, steps + next)) return false
            }
            return true
        }
        return if (search(0, emptyList())) result else null
    }

    private val number = Regex("""^([1-9]\d?)[.)] +(.+)$""")
    private val bullet = Regex("""^(?:-|•) +(.+)$""")

    private fun containsPayloadMarker(text: String): Boolean = "://" in text || text.any { it in "\"“”«»" }

    private fun formattedSequence(text: String): List<LightStep>? {
        if (containsPayloadMarker(text)) return null
        val rows = text.split('\n', ';').map(String::trim)
        // Messages pasted as a single numbered line still use the regular list validation below.
        val parts = if (rows.size == 1 && startsNumbered(text))
            text.replace(words, " ").split(inlineNumberBoundary)
        else rows
        if (parts.size !in 2..3 || parts.any(String::isBlank)) return null
        val numbers = parts.map(number::matchEntire)
        val bullets = parts.map(bullet::matchEntire)
        val commands = when {
            numbers.all { it != null } -> numbers.mapIndexed { index, match ->
                if (match!!.groupValues[1].toInt() != index + 1) return null
                match.groupValues[2]
            }
            bullets.all { it != null } -> bullets.map { it!!.groupValues[1] }
            numbers.any { it != null } || bullets.any { it != null } -> return null
            else -> parts
        }
        // New list syntax is limited to local facts and safe navigation, never content or changes.
        return commands.map { command ->
            val step = single(command.replace(words, " ")) ?: return null
            when (step) {
                is LightStep.Settings -> step
                is LightStep.Phone -> step.takeIf { PhoneTask.isSafeListAction(it.action) } ?: return null
                else -> return null
            }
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
