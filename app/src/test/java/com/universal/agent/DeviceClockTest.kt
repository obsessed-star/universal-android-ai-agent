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
    }
}