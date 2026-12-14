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
        assertEquals("Güç kaynağı bağlı ama telefon şarj olmuyor",
            BatteryStatus.chargingText(BatteryManager.BATTERY_STATUS_NOT_CHARGING, 1))
        assertEquals("Telefon şarjda değil",
            BatteryStatus.chargingText(BatteryManager.BATTERY_STATUS_DISCHARGING, 0))
        assertEquals("Pil dolu", BatteryStatus.chargingText(BatteryManager.BATTERY_STATUS_FULL, 1))
        assertEquals("Android şarj durumunu doğrulayamadı",
            BatteryStatus.chargingText(BatteryManager.BATTERY_STATUS_CHARGING, 0))
        assertEquals("Android şarj durumunu doğrulayamadı",
            BatteryStatus.chargingText(BatteryManager.BATTERY_STATUS_UNKNOWN, 0))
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