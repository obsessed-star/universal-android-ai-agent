package com.universal.agent.core

import android.os.Build
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.Locale

/** General build labels only. Never read unique identifiers or request device permissions. */
internal object DeviceAbout {
    private val patchFormat = DateTimeFormatter.ofPattern("d MMMM uuuu", Locale.forLanguageTag("tr-TR"))
    private val patchDate = Regex("""[0-9]{4}-[0-9]{2}-[0-9]{2}""")
    private val whitespace = Regex("""\s+""")

    private fun clean(value: String): String? {
        if (value.length > 128 || value.any { it.isISOControl() || Character.getType(it) == Character.FORMAT.toInt() }) return null
        val label = value.trim().replace(whitespace, " ")
        return label.takeIf { it.isNotBlank() && it.lowercase(Locale.ROOT) !in setOf("unknown", "null", "n/a") }
    }

    fun brandLabel(brand: String): String? = clean(brand)?.let { "Telefon markası: $it" }

    fun modelLabel(manufacturer: String, model: String): String? {
        val name = clean(model) ?: return null
        val maker = clean(manufacturer)
        val qualified = if (maker == null || name.equals(maker, ignoreCase = true) ||
            name.startsWith("$maker ", ignoreCase = true)) name else "$maker $name"
        return "Telefon modeli: $qualified"
    }

    fun androidLabel(release: String): String? = clean(release)?.let { "Android sürümü: $it" }

    fun patchLabel(raw: String): String {
        if (!patchDate.matches(raw)) return "Android güvenlik yaması tarihi bildirmiyor"
        val date = try { LocalDate.parse(raw) } catch (_: DateTimeParseException) { null }
        return if (date != null && date.year >= 2000) "Android güvenlik yaması: " + date.format(patchFormat)
        else "Android güvenlik yaması tarihi bildirmiyor"
    }

    fun read(action: PhoneTask.Action): String = when (action) {
        PhoneTask.Action.DEVICE_BRAND -> brandLabel(Build.BRAND)
        PhoneTask.Action.DEVICE_MODEL -> modelLabel(Build.MANUFACTURER, Build.MODEL)
        PhoneTask.Action.ANDROID_RELEASE -> androidLabel(Build.VERSION.RELEASE)
        PhoneTask.Action.ANDROID_PATCH_LEVEL -> patchLabel(Build.VERSION.SECURITY_PATCH)
        else -> error("Bu komut telefon veya Android bilgisi sorgulamıyor.")
    } ?: throw TaskFailure(TaskResult.HUMAN_INTERVENTION_REQUIRED, "Android bu telefon bilgisini bildirmiyor.")
}