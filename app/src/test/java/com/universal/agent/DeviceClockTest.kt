package com.universal.agent

import com.universal.agent.core.DeviceClock
import com.universal.agent.core.LightPlan
import com.universal.agent.core.LightStep
import com.universal.agent.core.PhoneTask.Action
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.*
import org.junit.Test

class DeviceClockTest {
    @Test fun localDateAndTimeChangeTogetherAcrossMidnightAndTimeZones() {
        val instant = Instant.parse("2026-12-31T22:30:00Z")
        val istanbul = ZonedDateTime.ofInstant(instant, ZoneId.of("Europe/Istanbul"))
        val losAngeles = ZonedDateTime.ofInstant(instant, ZoneId.of("America/Los_Angeles"))
        assertEquals("Phone time: 01:30", DeviceClock.read(Action.CLOCK_TIME, istanbul))
        assertEquals("Today is Friday, 1 January 2027", DeviceClock.read(Action.CALENDAR_DATE, istanbul))
        assertEquals("Phone time: 14:30", DeviceClock.read(Action.CLOCK_TIME, losAngeles))
        assertEquals("Today is Thursday, 31 December 2026", DeviceClock.read(Action.CALENDAR_DATE, losAngeles))
        assertEquals("Phone time zone: UTC+03:00 (Europe/Istanbul)", DeviceClock.read(Action.CLOCK_ZONE, istanbul))
        assertEquals("Phone time zone: UTC-08:00 (America/Los_Angeles)", DeviceClock.read(Action.CLOCK_ZONE, losAngeles))
    }

    @Test fun clockAndAlarmHonor12HourFormatAcrossMidnightAndNoon() {
        val utc = ZoneId.of("UTC")
        val midnight = ZonedDateTime.of(2026, 12, 14, 0, 5, 0, 0, utc)
        val noon = midnight.plusHours(12)
        assertEquals("Phone time: 12:05 AM", DeviceClock.read(Action.CLOCK_TIME, midnight, clock24 = false))
        assertEquals("Phone time: 12:05 PM", DeviceClock.read(Action.CLOCK_TIME, noon, clock24 = false))
        assertEquals("Phone time: 00:05", DeviceClock.read(Action.CLOCK_TIME, midnight, clock24 = true))
        assertEquals("Next alarm: Monday, 14 December 2026 at 12:05 PM",
            DeviceClock.nextAlarm(noon.toInstant().toEpochMilli(), utc, clock24 = false))
        assertEquals("Time format: 12-hour (AM/PM)", DeviceClock.read(Action.CLOCK_FORMAT, noon, clock24 = false))
        assertEquals("Time format: 24-hour", DeviceClock.read(Action.CLOCK_FORMAT, noon, clock24 = true))
    }

    @Test fun directClockFormatQuestionsAnswerYesOrNo() {
        fun answer(question: String, clock24: Boolean): String {
            val step = LightPlan.parse(question)?.singleOrNull() as? LightStep.Phone
                ?: error("Saat biçimi sorusu tanınmadı: $question")
            return DeviceClock.read(step.action, clock24 = clock24)
        }
        assertEquals("No, your phone uses 12-hour time (AM/PM).", answer("Telefon 24 saat biçiminde mi?", false))
        assertEquals("Yes, your phone uses 24-hour time.", answer("Telefon 24 saat biçiminde mi?", true))
        assertEquals("Yes, your phone uses 12-hour time (AM/PM).", answer("Saat on iki saatlik düzende mi?", false))
        assertEquals("No, your phone uses 24-hour time.", answer("Telefonum 12 saatlik mi?", true))
        assertEquals("Yes, your phone uses 24-hour time.", answer("Yirmi dort saat bicimi acik mi?", true))
    }

    @Test fun automaticClockAndTimeZoneAreTwoSeparatePreferences() {
        fun action(text: String) = (LightPlan.parse(text)?.singleOrNull() as? LightStep.Phone)?.action?.name
        assertEquals("AUTO_CLOCK_STATUS", action("Otomatik tarih ve saat açık mı?"))
        assertEquals("AUTO_CLOCK_STATUS", action("Telefon saati kendi kendine ayarlaniyor mu?"))
        assertEquals("AUTO_ZONE_STATUS", action("Saat dilimi otomatik mi?"))
        assertEquals("AUTO_ZONE_STATUS", action("Otomatik saat dilimi acik mi?"))
        assertEquals("CLOCK_ZONE", action("Saat dilimi ne?"))
        assertEquals("CLOCK_TIME", action("Saat kaç?"))
        assertNull(LightPlan.parse("Saat dilimi otomatik mi? Otomatik saati kapat"))
        assertNull(LightPlan.parse("Telefonun saati doğru mu?"))
        assertEquals(listOf(LightStep.Phone(Action.AUTO_CLOCK_STATUS), LightStep.Phone(Action.AUTO_ZONE_STATUS)),
            LightPlan.parse("1. Otomatik tarih ve saat açık mı? 2. Saat dilimi otomatik mi?"))
        assertEquals("Automatic date and time: on", DeviceClock.automaticPreferenceLabel(1, zone = false))
        assertEquals("Automatic time zone: off", DeviceClock.automaticPreferenceLabel(0, zone = true))
        assertNull(DeviceClock.automaticPreferenceLabel(-1, zone = true))
        assertNull(DeviceClock.automaticPreferenceLabel(5, zone = false))
    }

    @Test fun localFactsAreDifferentFromChangingTheTimeOrAskingAboutOtherCities() {
        val time = LightStep.Phone(Action.CLOCK_TIME)
        val date = LightStep.Phone(Action.CALENDAR_DATE)
        val zone = LightStep.Phone(Action.CLOCK_ZONE)
        assertEquals(listOf(time), LightPlan.parse("Saat kaç?"))
        assertEquals(listOf(date), LightPlan.parse("Bugun ayin kaci?"))
        assertEquals(listOf(zone), LightPlan.parse("Telefon hangi saat diliminde?"))
        assertEquals(listOf(date, time), LightPlan.parse("1. Bugün günlerden ne?\n2. Saat kaç?"))
        assertNull(LightPlan.parse("Londra'da saat kaç?"))
        assertNull(LightPlan.parse("Saat dilimini değiştir"))
        assertNull(LightPlan.parse("Saat kaç?; Saati ileri al"))
        assertNull(LightPlan.parse("Yarın tarih ne?"))
        val format = LightStep.Phone(Action.CLOCK_FORMAT)
        assertEquals(listOf(LightStep.Phone(Action.CLOCK_FORMAT_24)), LightPlan.parse("Telefon 24 saat biçiminde mi?"))
        assertEquals(listOf(LightStep.Phone(Action.CLOCK_FORMAT_12), date), LightPlan.parse("Telefon 12 saatlik mi, sonra bugün hangi gün?"))
        assertNull(LightPlan.parse("Telefon 12 saatlik mi; 24 saat biçimini aç"))
        assertEquals(listOf(format), LightPlan.parse("Saat bicimi ne?"))
        assertEquals(listOf(time,format), LightPlan.parse("Saat kaç, sonra saat biçimi ne?"))
        assertNull(LightPlan.parse("Saat biçimi ne; saati ileri al"))
        assertNull(LightPlan.parse("24 saat biçimini aç"))
    }
}