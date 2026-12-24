package com.universal.agent.core

/** A plan contains only the capabilities Zerage knows how to authorize and verify. */
internal sealed interface LightStep {
    data class Settings(val section: String) : LightStep
    data class Phone(val action: PhoneTask.Action) : LightStep
    data class Chrome(val request: ChromeTask.Request) : LightStep
    data class Local(val action: LocalAction) : LightStep
    data class Utility(val task: EverydayTask) : LightStep
    data class Ai(val goal: String, val app: String? = null, val skipWorkflowReplay: Boolean = false, val inputFile: String? = null,
                  val eventDraft: CalendarDraftCommand.Draft? = null, val checks: Set<Probe> = emptySet(),
                  val verifyPackage: String? = null) : LightStep
    data class Workflow(val workflowId: String, val fallbackGoal: String? = null, val app: String? = null) : LightStep
    data class Shell(val command: String) : LightStep
    data class Document(val filename: String, val goal: String) : LightStep
    data class Widget(val design: PanelDesign) : LightStep
    data class Web(val query: String, val live: Boolean = false) : LightStep
}

internal object LightPlan {
    private const val continuation = "(?:ve sonra|sonra|ardından|daha sonra|and then|then|after that)"
    private val questionBoundary = Regex("""\?\s+(?:$continuation\s+)?""", RegexOption.IGNORE_CASE)
    private val separator = Regex("""(?:${questionBoundary.pattern}|(?:,\s*|\s+)$continuation\s+|,\s*|\s+ve\s+)""", RegexOption.IGNORE_CASE)
    private val words = Regex("""\s+""")
    private val courtesyStart = Regex("""^(?:kusura bakma|bir ricam var|lütfen|lutfen),\s+""", RegexOption.IGNORE_CASE)
    private val sequenceLead = Regex("""^(?:önce|once|ilk olarak|first)\s*,?\s+""", RegexOption.IGNORE_CASE)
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
        is LightStep.Settings -> "Open ${LocalTaskPlanner.label(step.section)} settings"
        is LightStep.Phone -> when (step.action) {
            PhoneTask.Action.APP_INVENTORY -> "Count launchable apps and visible packages with coverage limits"
            PhoneTask.Action.HOME -> "Go to the home screen"
            PhoneTask.Action.WIFI_STATUS -> "Check whether Wi-Fi is on"
            PhoneTask.Action.WIFI_LINK -> "Check whether you are connected to Wi-Fi"
            PhoneTask.Action.ACTIVE_CONNECTION -> "Show the network type Zerage is using"
            PhoneTask.Action.DND_STATUS -> "Check Do Not Disturb"
            PhoneTask.Action.STORAGE_FREE_PERCENT -> "Show the percentage of internal storage available"
            PhoneTask.Action.BATTERY_LEVEL -> "Show the battery percentage"
            PhoneTask.Action.BATTERY_TEMPERATURE -> "Show the battery temperature reported by Android"
            PhoneTask.Action.CLOCK_TIME -> "Show the device time"
            PhoneTask.Action.CALENDAR_DATE -> "Show the device date"
            PhoneTask.Action.CLOCK_FORMAT_12 -> "Check whether the phone uses 12-hour time"
            PhoneTask.Action.CLOCK_FORMAT_24 -> "Check whether the phone uses 24-hour time"
            PhoneTask.Action.SCREEN_IS_LANDSCAPE -> "Check whether the screen is in landscape"
            PhoneTask.Action.SCREEN_IS_PORTRAIT -> "Check whether the screen is in portrait"
            PhoneTask.Action.STORAGE_SUMMARY -> "Show total and available internal storage"
            PhoneTask.Action.AUTO_ROTATE_STATUS -> "Check auto-rotate"
            PhoneTask.Action.AUTO_BRIGHTNESS_STATUS -> "Check adaptive brightness"
            PhoneTask.Action.CHARGE_STATUS -> "Check whether the battery is charging"
            PhoneTask.Action.RINGER_MODE_STATUS -> "Check whether the phone is set to ring, vibrate or stay silent"
            PhoneTask.Action.SCREEN_TIMEOUT_STATUS -> "Show the screen timeout"
            PhoneTask.Action.DEVICE_BRAND -> "Show the phone brand"
            PhoneTask.Action.DEVICE_MODEL -> "Show the phone model"
            PhoneTask.Action.ANDROID_RELEASE -> "Show the installed Android version"
            PhoneTask.Action.ANDROID_PATCH_LEVEL -> "Show the Android security patch date"
            PhoneTask.Action.AUTO_CLOCK_STATUS -> "Check automatic date and time"
            PhoneTask.Action.MEDIA_VOLUME_STATUS -> "Show the current media volume"
            PhoneTask.Action.FONT_SCALE_STATUS -> "Show the current system text size"
            PhoneTask.Action.CLOCK_FORMAT -> "Show whether the phone uses 12-hour or 24-hour time"
            PhoneTask.Action.NIGHT_THEME_STATUS -> "Check whether dark theme is on"
            PhoneTask.Action.STORAGE_TOTAL -> "Show the total internal storage capacity"
            PhoneTask.Action.METERED_NETWORK -> "Check whether Android considers this connection metered"
            PhoneTask.Action.POWER_SOURCE_STATUS -> "Show what is supplying power to the phone"
            PhoneTask.Action.RING_VOLUME_STATUS -> "Show the current incoming-call ring volume"
            PhoneTask.Action.AUTO_ZONE_STATUS -> "Check automatic time zone"
            PhoneTask.Action.DISPLAY_SCALE_STATUS -> "Show the current system display scale"
            PhoneTask.Action.NEXT_ALARM_STATUS -> "Check when the next Android alarm is scheduled"
            PhoneTask.Action.MEDIA_MUTE_STATUS -> "Check if media audio is muted or set to zero"
            PhoneTask.Action.BRIGHTNESS_LEVEL_STATUS -> "Check the current brightness setting"
            PhoneTask.Action.SCREEN_ORIENTATION -> "Show the current portrait or landscape orientation"
            PhoneTask.Action.LOCATION_STATUS -> "Check the location-services switch without reading your position"
            PhoneTask.Action.STORAGE_FREE -> "Show available storage"
            PhoneTask.Action.ALARMS -> "Open your alarms"
            PhoneTask.Action.CAMERA -> "Open the camera without taking a photo"
            PhoneTask.Action.PHOTOS -> "Open the gallery without sharing photos"
            PhoneTask.Action.CONTACTS -> "Open the Contacts app"
            PhoneTask.Action.CLOCK_ZONE -> "Show the time zone"
            PhoneTask.Action.INTERNET_STATUS -> "Check internet access"
            PhoneTask.Action.BLUETOOTH_STATUS -> "Check Bluetooth"
            PhoneTask.Action.AIRPLANE_STATUS -> "Check airplane mode"
            PhoneTask.Action.MOBILE_DATA_STATUS -> "Check the mobile data setting"
            PhoneTask.Action.POWER_SAVER_STATUS -> "Check Battery Saver"
            else -> error("This phone action cannot be suggested.")
        }
        is LightStep.Chrome -> when(step.request.action) {
            ChromeTask.Action.OPEN -> "Open Chrome"
            ChromeTask.Action.NEW_TAB -> "Open a new tab in Chrome"
            ChromeTask.Action.BACK -> "Go back in Chrome"
            ChromeTask.Action.SCROLL_DOWN -> "Scroll down in Chrome"
            ChromeTask.Action.SEARCH -> "Search in Chrome for ${step.request.value}"
            ChromeTask.Action.FIND -> "Find ${step.request.value} on this page in Chrome"
            else -> error("This browser action cannot be suggested.")
        }
        is LightStep.Utility -> EverydayTaskRunner.preview(step.task)
        is LightStep.Ai -> (step.app?.takeIf { it.isNotBlank() }?.let { "AI ($it): ${step.goal}" } ?: "AI: ${step.goal}") +
            (step.inputFile?.let { " (open verified preview: $it)" } ?: "") +
            (step.eventDraft?.let { " (eventDraft: ${it.title}, ${it.preview()})" } ?: "")
        is LightStep.Workflow -> "Workflow: ${step.fallbackGoal ?: step.workflowId}"
        is LightStep.Shell -> "Shell: ${step.command}"
        is LightStep.Document -> "Create and check Downloads/${step.filename}: ${step.goal}"
        is LightStep.Widget -> "Create and pin Android widget through launcher: ${step.design.encode()}"
        is LightStep.Web -> "Web lookup: ${step.query}"
        is LightStep.Local -> when (step.action) {
            LocalAction.BRIGHTNESS_UP -> "Increase screen brightness slightly"
            LocalAction.BRIGHTNESS_MAX -> "Set screen brightness to maximum"
            LocalAction.BRIGHTNESS_MIN -> "Set screen brightness to minimum"
            LocalAction.FONT_UP -> "Increase the font size by one step"
            LocalAction.MEDIA_UP -> "Raise media volume by one step"
            LocalAction.MEDIA_DOWN -> "Lower media volume by one step"
            LocalAction.MEDIA_MAX -> "Set media volume to maximum"
            LocalAction.RING_UP -> "Raise ringtone volume by one step"
            LocalAction.RING_MAX -> "Set ringtone volume to maximum"
            LocalAction.FONT_OPEN -> "Open font size settings without changing the size"
            LocalAction.SCREENSHOT -> "Take a screenshot (Android may ask for permission)"
            LocalAction.PAGE_ZOOM -> "Enlarge the text on this Chrome page only"
            LocalAction.KEYBOARD_UP -> "Increase the keyboard size"
            LocalAction.RECENT_PHOTO -> "Open the latest photo without sharing it"
            else -> error("This action must be started on the device.")
        }
    }

    private val numberPrefix = Regex("""^[0-9]{1,2}[.)](?:\s|$)""")
    private val inlineNumberBoundary = Regex(""" +(?=[0-9]{1,2}[.)](?: |$))""")

    private fun startsNumbered(command: String): Boolean = numberPrefix.containsMatchIn(command.trimStart())

    fun isFormatted(command: String): Boolean =
        startsNumbered(command) || command.any { it == '\n' || it == '\r' || it == ';' }

    const val rejectedListTitle = "Could not run these steps"
    const val listInstructions =
        "Put each step on a separate line. You can combine up to three supported status checks or settings pages. If you need a specific settings page, put it last."
    const val rejectedListMessage = "$rejectedListTitle. $listInstructions"

    /** Called only after full local parsing failed. Recognized fragments are evidence of a list, never steps to run. */
    fun expectsCompleteLocalPlan(command: String): Boolean {
        if (isFormatted(command)) return true
        if (command.length > 480) return false
        val text = command.trim().replace(words, " ").replace(sequenceLead, "")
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

    private fun ordinarySequence(input: String): List<LightStep>? {
        // An ordering cue belongs to the complete sequence, not to a single executable step.
        val text = input.replace(sequenceLead, "")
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
