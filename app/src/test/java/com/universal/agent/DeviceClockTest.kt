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
        assertEquals("Telefon saati: 01:30", DeviceClock.read(Action.CLOCK_TIME, istanbul))
        assertEquals("Bugün 1 Ocak 2027 Cuma", DeviceClock.read(Action.CALENDAR_DATE, istanbul))
        assertEquals("Telefon saati: 14:30", DeviceClock.read(Action.CLOCK_TIME, losAngeles))
        assertEquals("Bugün 31 Aralık 2026 Perşembe", DeviceClock.read(Action.CALENDAR_DATE, losAngeles))
        assertEquals("Telefonun saat dilimi: UTC+03:00 (Europe/Istanbul)", DeviceClock.read(Action.CLOCK_ZONE, istanbul))
        assertEquals("Telefonun saat dilimi: UTC-08:00 (America/Los_Angeles)", DeviceClock.read(Action.CLOCK_ZONE, losAngeles))
    }

    @Test fun clockAndAlarmHonor12HourFormatAcrossMidnightAndNoon() {
        val utc = ZoneId.of("UTC")
        val midnight = ZonedDateTime.of(2026, 12, 14, 0, 5, 0, 0, utc)
        val noon = midnight.plusHours(12)
        assertEquals("Telefon saati: 12:05 ÖÖ", DeviceClock.read(Action.CLOCK_TIME, midnight, clock24 = false))
        assertEquals("Telefon saati: 12:05 ÖS", DeviceClock.read(Action.CLOCK_TIME, noon, clock24 = false))
        assertEquals("Telefon saati: 00:05", DeviceClock.read(Action.CLOCK_TIME, midnight, clock24 = true))
        assertEquals("Sıradaki alarm: 14 Aralık 2026 Pazartesi saat 12:05 ÖS",
            DeviceClock.nextAlarm(noon.toInstant().toEpochMilli(), utc, clock24 = false))
        assertEquals("Saat biçimi: 12 saat (ÖÖ/ÖS)", DeviceClock.read(Action.CLOCK_FORMAT, noon, clock24 = false))
        assertEquals("Saat biçimi: 24 saat", DeviceClock.read(Action.CLOCK_FORMAT, noon, clock24 = true))
    }

    @Test fun directClockFormatQuestionsAnswerYesOrNo() {
        fun answer(question: String, clock24: Boolean): String {
            val step = LightPlan.parse(question)?.singleOrNull() as? LightStep.Phone
                ?: error("Saat biçimi sorusu tanınmadı: $question")
            return DeviceClock.read(step.action, clock24 = clock24)
        }
        assertEquals("Hayır, telefon 12 saat biçiminde (ÖÖ/ÖS).", answer("Telefon 24 saat biçiminde mi?", false))
        assertEquals("Evet, telefon 24 saat biçiminde.", answer("Telefon 24 saat biçiminde mi?", true))
        assertEquals("Evet, telefon 12 saat biçiminde (ÖÖ/ÖS).", answer("Saat on iki saatlik düzende mi?", false))
        assertEquals("Hayır, telefon 24 saat biçiminde.", answer("Telefonum 12 saatlik mi?", true))
        assertEquals("Evet, telefon 24 saat biçiminde.", answer("Yirmi dort saat bicimi acik mi?", true))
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
        assertEquals("Otomatik tarih ve saat ayarı: açık", DeviceClock.automaticPreferenceLabel(1, zone = false))
        assertEquals("Otomatik saat dilimi ayarı: kapalı", DeviceClock.automaticPreferenceLabel(0, zone = true))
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