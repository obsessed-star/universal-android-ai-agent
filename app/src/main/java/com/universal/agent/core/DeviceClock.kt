package com.universal.agent.core

import android.content.ContentResolver
import android.provider.Settings
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Read the device clock, including the current system zone. No location, network or clock writes. */
internal object DeviceClock {
    private val tr = Locale.forLanguageTag("tr-TR")
    private val time24 = DateTimeFormatter.ofPattern("HH:mm", tr)
    private val time12 = DateTimeFormatter.ofPattern("hh:mm", tr)

    private fun timeLabel(time: ZonedDateTime, clock24: Boolean): String =
        if (clock24) time.format(time24) else time.format(time12) + if (time.hour < 12) " ÖÖ" else " ÖS"
    private val date = DateTimeFormatter.ofPattern("d MMMM uuuu EEEE", tr)
    private val offset = DateTimeFormatter.ofPattern("xxx", Locale.ROOT)

    fun automaticPreferenceLabel(state: Int, zone: Boolean): String? {
        val label = if (zone) "Otomatik saat dilimi ayarı" else "Otomatik tarih ve saat ayarı"
        return when (state) {
            0 -> "$label: kapalı"
            1 -> "$label: açık"
            else -> null
        }
    }

    fun readAutomaticPreference(resolver: ContentResolver, zone: Boolean): String {
        // The stored preference does not verify effective detection, synchronization, or clock accuracy.
        val key = if (zone) Settings.Global.AUTO_TIME_ZONE else Settings.Global.AUTO_TIME
        val state = try { Settings.Global.getInt(resolver, key, -1) } catch (_: SecurityException) { -1 }
        return automaticPreferenceLabel(state, zone)
            ?: throw TaskFailure(TaskResult.HUMAN_INTERVENTION_REQUIRED,
                if (zone) "Android otomatik saat dilimi ayarını doğrulayamadı."
                else "Android otomatik tarih ve saat ayarını doğrulayamadı.")
    }

    fun nextAlarm(triggerMillis: Long?, zone: ZoneId = ZoneId.systemDefault(), clock24: Boolean = true): String {
        if (triggerMillis == null) return "Android planlanmış bir alarm bildirmiyor"
        val alarm = Instant.ofEpochMilli(triggerMillis).atZone(zone)
        return "Sıradaki alarm: " + alarm.format(date) + " saat " + timeLabel(alarm, clock24)
    }

    fun read(action: PhoneTask.Action, now: ZonedDateTime = ZonedDateTime.now(), clock24: Boolean = true): String = when (action) {
        PhoneTask.Action.CLOCK_TIME -> "Telefon saati: " + timeLabel(now, clock24)
        PhoneTask.Action.CLOCK_FORMAT -> if (clock24) "Saat biçimi: 24 saat" else "Saat biçimi: 12 saat (ÖÖ/ÖS)"
        PhoneTask.Action.CLOCK_FORMAT_12, PhoneTask.Action.CLOCK_FORMAT_24 -> {
            val prefix = if (clock24 == (action == PhoneTask.Action.CLOCK_FORMAT_24)) "Evet" else "Hayır"
            val format = if (clock24) "24 saat biçiminde" else "12 saat biçiminde (ÖÖ/ÖS)"
            "$prefix, telefon $format."
        }
        PhoneTask.Action.CALENDAR_DATE -> "Bugün " + now.format(date)
        PhoneTask.Action.CLOCK_ZONE -> "Telefonun saat dilimi: UTC" + now.format(offset) + " (" + now.zone.id + ")"
        else -> error("Saat veya tarih komutu bekleniyordu.")
    }
}