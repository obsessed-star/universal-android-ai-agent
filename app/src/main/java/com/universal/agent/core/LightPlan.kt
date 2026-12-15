package com.universal.agent.core

/** A plan contains only the capabilities Orbit knows how to authorize and verify. */
internal sealed interface LightStep {
    data class Settings(val section: String) : LightStep
    data class Phone(val action: PhoneTask.Action) : LightStep
    data class Chrome(val request: ChromeTask.Request) : LightStep
    data class Local(val action: LocalAction) : LightStep
    data class Utility(val task: EverydayTask) : LightStep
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
            PhoneTask.Action.WIFI_LINK -> "Bir Wi-Fi ağına bağlı olup olmadığını göster"
            PhoneTask.Action.ACTIVE_CONNECTION -> "Orbit’in şu anda kullandığı ağ türünü göster"
            PhoneTask.Action.DND_STATUS -> "Rahatsız Etmeyin durumunu göster"
            PhoneTask.Action.STORAGE_FREE_PERCENT -> "Dahili depolamanın boş yüzdesini göster"
            PhoneTask.Action.BATTERY_LEVEL -> "Pil yüzdesini göster"
            PhoneTask.Action.AUTO_ROTATE_STATUS -> "Ekranın otomatik dönme durumunu göster"
            PhoneTask.Action.AUTO_BRIGHTNESS_STATUS -> "Otomatik parlaklık ayarının durumunu göster"
            PhoneTask.Action.CHARGE_STATUS -> "Pilin şu anda şarj olup olmadığını göster"
            PhoneTask.Action.RINGER_MODE_STATUS -> "Telefonun zil, sessiz veya titreşim durumunu göster"
            PhoneTask.Action.SCREEN_TIMEOUT_STATUS -> "Ekranın boşta kapanma süresi ayarını göster"
            PhoneTask.Action.DEVICE_BRAND -> "Telefonun markasını söyle"
            PhoneTask.Action.DEVICE_MODEL -> "Telefonun modelini söyle"
            PhoneTask.Action.ANDROID_RELEASE -> "Yüklü Android sürümünü söyle"
            PhoneTask.Action.ANDROID_PATCH_LEVEL -> "Yüklü Android güvenlik yamasının tarihini söyle"
            PhoneTask.Action.AUTO_CLOCK_STATUS -> "Otomatik saat ayarının durumunu göster"
            PhoneTask.Action.STORAGE_FREE -> "Boş alanı göster"
            PhoneTask.Action.ALARMS -> "Kurulu alarmların listesini aç"
            PhoneTask.Action.CAMERA -> "Kamerayı aç (fotoğraf çekilmez)"
            PhoneTask.Action.PHOTOS -> "Galeriyi aç (fotoğraf paylaşılmaz)"
            PhoneTask.Action.CONTACTS -> "Kişiler uygulamasını aç"
            PhoneTask.Action.CLOCK_ZONE -> "Saat dilimini göster"
            PhoneTask.Action.INTERNET_STATUS -> "İnternet erişimini kontrol et"
            PhoneTask.Action.BLUETOOTH_STATUS -> "Bluetooth durumunu göster"
            PhoneTask.Action.AIRPLANE_STATUS -> "Uçak modunun durumunu göster"
            PhoneTask.Action.MOBILE_DATA_STATUS -> "Mobil veri tercihini göster"
            PhoneTask.Action.POWER_SAVER_STATUS -> "Pil tasarrufu durumunu göster"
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
        is LightStep.Utility -> EverydayTaskRunner.preview(step.task)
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
        "Her adımı ayrı satıra yaz. En fazla üç tanınan durum sorgusu veya ayar ekranı açma komutu birlikte çalışır. Doğrudan açılan özel ayar ekranını son adım olarak yaz."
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

    // Read-only diagnosis can end at a verified Settings page, but cannot
    // resume actions from that page or carry other utilities in the same plan.
    private fun isReadOnlyQuestion(step: LightStep): Boolean =
        step is LightStep.Phone && PhoneTask.isSafeListAction(step.action) && step.action !in setOf(PhoneTask.Action.ALARMS, PhoneTask.Action.HOME)

    private fun isDirectPage(step: LightStep): Boolean =
        step is LightStep.Utility && (step.task as? EverydayTask.Page)?.settingsAction != null

    internal fun readThenVerifiedPage(plan: List<LightStep>): Boolean =
        plan.size in 2..3 && isDirectPage(plan.last()) && plan.dropLast(1).all(::isReadOnlyQuestion)

    private fun ordinarySequence(text: String): List<LightStep>? {
        if (containsPayloadMarker(text)) return null
        val breaks = separator.findAll(text).map { it.range }.toList()
        var result: List<LightStep>? = null
        val separateQuestions = questionBoundary.containsMatchIn(text)

        fun stepBetween(start: Int, end: Int): LightStep? =
            single(text.substring(start, end).trim())?.takeUnless { step ->
                if (isDirectPage(step)) {
                    start == 0 || end != text.length
                } else if (separateQuestions) {
                    step !is LightStep.Settings && (step !is LightStep.Phone || !PhoneTask.isSafeListAction(step.action))
                } else {
                    step is LightStep.Local || step is LightStep.Utility || (step is LightStep.Chrome && step.request.value.isNotEmpty())
                }
            }

        // A conjunction or comma can be part of a complete command. Accept only a full,
        // unambiguous plan, keeping the existing three-step cap and action restrictions.
        fun search(start: Int, steps: List<LightStep>): Boolean {
            if (steps.isNotEmpty()) {
                stepBetween(start, text.length)?.let { last ->
                    val candidate = steps + last
                    if (!candidate.any(::isDirectPage) || readThenVerifiedPage(candidate)) {
                        if (result != null && result != candidate) return false
                        result = candidate
                    }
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
        val plan = commands.map { command ->
            val step = single(command.replace(words, " ")) ?: return null
            when (step) {
                is LightStep.Settings -> step
                is LightStep.Phone -> step.takeIf { PhoneTask.isSafeListAction(it.action) } ?: return null
                is LightStep.Utility -> step.takeIf(::isDirectPage) ?: return null
                else -> return null
            }
        }
        return plan.takeIf { it.none(::isDirectPage) || readThenVerifiedPage(it) }
    }

    private fun single(text: String): LightStep? {
        LocalTaskPlanner.section(text)?.let { return LightStep.Settings(it) }
        EverydayTask.parse(text)?.let { task ->
            if ((task == EverydayTask.Page.ACCESSIBILITY || task == EverydayTask.Page.DISPLAY) && LocalSpelling.eligible(text))
                LocalTaskPlanner.spellingFallback(text)?.let { return LightStep.Settings(it) }
            return LightStep.Utility(task)
        }
        PhoneTask.parse(text)?.let { return LightStep.Phone(it) }
        ChromeTask.request(text)?.let { return LightStep.Chrome(it) }
        LocalAction.parse(text)?.let { return LightStep.Local(it) }
        if (!LocalSpelling.eligible(text)) return null
        LocalTaskPlanner.spellingFallback(text)?.let { return LightStep.Settings(it) }
        return PhoneTask.spellingFallback(text)?.let { LightStep.Phone(it) }
    }
}
