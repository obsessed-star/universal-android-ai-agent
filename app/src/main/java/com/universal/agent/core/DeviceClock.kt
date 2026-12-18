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
    private val english = Locale.ENGLISH
    private val time24 = DateTimeFormatter.ofPattern("HH:mm", english)
    private val time12 = DateTimeFormatter.ofPattern("hh:mm", english)

    private fun timeLabel(time: ZonedDateTime, clock24: Boolean): String =
        if (clock24) time.format(time24) else time.format(time12) + if (time.hour < 12) " AM" else " PM"
    private val date = DateTimeFormatter.ofPattern("EEEE, d MMMM uuuu", english)
    private val offset = DateTimeFormatter.ofPattern("xxx", Locale.ROOT)

    fun automaticPreferenceLabel(state: Int, zone: Boolean): String? {
        val label = if (zone) "Automatic time zone" else "Automatic date and time"
        return when (state) {
            0 -> "$label: off"
            1 -> "$label: on"
            else -> null
        }
    }

    fun readAutomaticPreference(resolver: ContentResolver, zone: Boolean): String {
        // The stored preference does not verify effective detection, synchronization, or clock accuracy.
        val key = if (zone) Settings.Global.AUTO_TIME_ZONE else Settings.Global.AUTO_TIME
        val state = try { Settings.Global.getInt(resolver, key, -1) } catch (_: SecurityException) { -1 }
        return automaticPreferenceLabel(state, zone)
            ?: throw TaskFailure(TaskResult.HUMAN_INTERVENTION_REQUIRED,
                if (zone) "Android could not verify automatic time zone settings."
                else "Android could not verify automatic date and time settings.")
    }

    fun nextAlarm(triggerMillis: Long?, zone: ZoneId = ZoneId.systemDefault(), clock24: Boolean = true): String {
        if (triggerMillis == null) return "Android reports no scheduled alarms."
        val alarm = Instant.ofEpochMilli(triggerMillis).atZone(zone)
        return "Next alarm: " + alarm.format(date) + " at " + timeLabel(alarm, clock24)
    }

    fun read(action: PhoneTask.Action, now: ZonedDateTime = ZonedDateTime.now(), clock24: Boolean = true): String = when (action) {
        PhoneTask.Action.CLOCK_TIME -> "Phone time: " + timeLabel(now, clock24)
        PhoneTask.Action.CLOCK_FORMAT -> if (clock24) "Time format: 24-hour" else "Time format: 12-hour (AM/PM)"
        PhoneTask.Action.CLOCK_FORMAT_12, PhoneTask.Action.CLOCK_FORMAT_24 -> {
            val prefix = if (clock24 == (action == PhoneTask.Action.CLOCK_FORMAT_24)) "Yes" else "No"
            val format = if (clock24) "24-hour time" else "12-hour time (AM/PM)"
            "$prefix, your phone uses $format."
        }
        PhoneTask.Action.CALENDAR_DATE -> "Today is " + now.format(date)
        PhoneTask.Action.CLOCK_ZONE -> "Phone time zone: UTC" + now.format(offset) + " (" + now.zone.id + ")"
        else -> error("Expected a time or date command.")
    }
}