package com.universal.agent

import android.os.BatteryManager
import com.universal.agent.core.BatteryStatus
import com.universal.agent.core.LightPlan
import com.universal.agent.core.LightStep
import com.universal.agent.core.PhoneTask
import org.junit.Assert.*
import org.junit.Test

class BatteryStatusTest {
    @Test fun customScaleIsRoundedButImpossibleDataIsNeverDisplayed() {
        assertEquals(37, BatteryStatus.percent(37,100))
        assertEquals(67, BatteryStatus.percent(2,3))
        assertEquals(100, BatteryStatus.percent(Int.MAX_VALUE, Int.MAX_VALUE))
        assertNull(BatteryStatus.percent(101,100))
        assertNull(BatteryStatus.percent(-1,100))
        assertNull(BatteryStatus.percent(0,0))
    }

    @Test fun aCableDoesNotProveChargingAndUnknownIsNotOff() {
        assertEquals("Connected to power but not charging",
            BatteryStatus.chargingText(BatteryManager.BATTERY_STATUS_NOT_CHARGING, 1))
        assertEquals("Your phone isn't charging",
            BatteryStatus.chargingText(BatteryManager.BATTERY_STATUS_DISCHARGING, 0))
        assertEquals("Battery full", BatteryStatus.chargingText(BatteryManager.BATTERY_STATUS_FULL, 1))
        assertEquals("Android couldn't confirm the charging status",
            BatteryStatus.chargingText(BatteryManager.BATTERY_STATUS_CHARGING, 0))
        assertEquals("Android couldn't confirm the charging status",
            BatteryStatus.chargingText(BatteryManager.BATTERY_STATUS_UNKNOWN, 0))
    }

    @Test fun pluggedInQuestionsAreNotChargingQuestions() {
        fun action(goal: String) = (LightPlan.parse(goal)?.singleOrNull() as? LightStep.Phone)?.action?.name
        assertEquals("POWER_SOURCE_STATUS", action("Telefon şarja takılı mı?"))
        assertEquals("POWER_SOURCE_STATUS", action("Telefon gucunu nereden aliyor?"))
        assertEquals("CHARGE_STATUS", action("Telefon şarj oluyor mu?"))
        assertNull(LightPlan.parse("Şarja takılı mı; pili yüzde seksende durdur"))
        assertEquals("Running on battery.", BatteryStatus.powerSourceText(0))
        assertEquals("Connected to USB power.", BatteryStatus.powerSourceText(BatteryManager.BATTERY_PLUGGED_USB))
        assertEquals("Connected to a wireless charger.", BatteryStatus.powerSourceText(BatteryManager.BATTERY_PLUGGED_WIRELESS))
        assertEquals("Connected to power. Source unknown.", BatteryStatus.powerSourceText(64))
        assertNull(BatteryStatus.powerSourceText(-1))
    }

    @Test fun temperatureUsesCelsiusTenthsAndNeverInventsMissingData() {
        assertEquals("Battery temperature: 31.5 °C", BatteryStatus.temperatureText(315))
        assertEquals("Battery temperature: -0.5 °C", BatteryStatus.temperatureText(-5))
        assertEquals("Battery temperature: 32 °C", BatteryStatus.temperatureText(320))
        assertEquals("Battery temperature: 0 °C", BatteryStatus.temperatureText(0))
        assertNull(BatteryStatus.temperatureText(null))
        assertNull(BatteryStatus.temperatureText(Int.MIN_VALUE))
        assertNull(BatteryStatus.temperatureText(9999))
    }

    @Test fun batteryTemperatureIsDifferentFromChargeOrProcessorTemperature() {
        fun action(goal: String) = (LightPlan.parse(goal)?.singleOrNull() as? LightStep.Phone)?.action?.name
        assertEquals("BATTERY_TEMPERATURE", action("Pil kaç derece?"))
        assertEquals("BATTERY_TEMPERATURE", action("Telefonumun batarya sicakligi kac derece?"))
        assertEquals("BATTERY_TEMPERATURE", action("Pil sıcaklığını söyler misin?"))
        assertEquals("BATTERY_LEVEL", action("Pil yüzde kaç?"))
        listOf("İşlemci kaç derece?", "Telefon çok mu ısınmış?", "Pili soğut",
            "Pil kaç derece? Telefonu kapat", "Pil sıcaklığını paylaş").forEach { assertNull(it, LightPlan.parse(it)) }
    }

    @Test fun explicitReadOnlyQuestionsNeverBecomeSettingsChanges() {
        val level = LightStep.Phone(PhoneTask.Action.BATTERY_LEVEL)
        val charging = LightStep.Phone(PhoneTask.Action.CHARGE_STATUS)
        assertEquals(listOf(level), LightPlan.parse("Şarjım yüzde kaç?"))
        assertEquals(listOf(level), LightPlan.parse("Bana pil yüzdesini göster lütfen."))
        assertEquals(listOf(charging), LightPlan.parse("Telefon şarj oluyor mu?"))
        assertEquals(listOf(level, charging), LightPlan.parse("Pil seviyesi kaç, sonra telefon şarjda mı?"))
        assertNull(LightPlan.parse("Pili yüzde 80'de durdur"))
        assertNull(LightPlan.parse("Pil yüzdesini gösterme"))
    }
}