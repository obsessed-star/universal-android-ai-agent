package com.universal.agent.core

import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Read the device clock, including the current system zone. No location, network or clock writes. */
internal object DeviceClock {
    private val tr = Locale.forLanguageTag("tr-TR")
    private val time = DateTimeFormatter.ofPattern("HH:mm", tr)
    private val date = DateTimeFormatter.ofPattern("d MMMM uuuu EEEE", tr)
    private val offset = DateTimeFormatter.ofPattern("xxx", Locale.ROOT)

    fun nextAlarm(triggerMillis: Long?, zone: ZoneId = ZoneId.systemDefault()): String {
        if (triggerMillis == null) return "Android planlanmış bir alarm bildirmiyor"
        val alarm = Instant.ofEpochMilli(triggerMillis).atZone(zone)
        return "Sıradaki alarm: " + alarm.format(date) + " saat " + alarm.format(time)
    }

    fun read(action: PhoneTask.Action, now: ZonedDateTime = ZonedDateTime.now()): String = when (action) {
        PhoneTask.Action.CLOCK_TIME -> "Telefon saati: " + now.format(time)
        PhoneTask.Action.CALENDAR_DATE -> "Bugün " + now.format(date)
        PhoneTask.Action.CLOCK_ZONE -> "Telefonun saat dilimi: UTC" + now.format(offset) + " (" + now.zone.id + ")"
        else -> error("Saat veya tarih komutu bekleniyordu.")
    }
}