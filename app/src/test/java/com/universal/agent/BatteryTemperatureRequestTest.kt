package com.universal.agent

import com.universal.agent.core.BatteryStatus
import com.universal.agent.core.BatteryTemperatureRequest
import com.universal.agent.ui.TaskRouting
import org.junit.Assert.*
import org.junit.Test

class BatteryTemperatureRequestTest {
    @Test fun recognizesDirectIndirectAndMistypedBatteryRequests() {
        for(s in listOf("Telefon çok ısındı, pil kaç derece?","Bataryanın sıcaklığını göster",
            "Pil sıcaklğı kaç?","Pil kaç derece?","Telefonumun batarya sıcaklığı nedir?",
            "Bataryam ne kadar sıcak?","Pilin kaç derece olduğunu söyle","Pil sıcaklığını bana oku")){
            assertTrue(s,BatteryTemperatureRequest.matches(s))
            assertEquals(s,TaskRouting.Route.BATTERY_TEMPERATURE_REPORT,TaskRouting.choose(s,true,true,true,true))
        }
    }
    @Test fun doesNotClaimProcessorHeatOrPerformMixedActions() {
        for(s in listOf("Telefon niye ısınıyor?","İşlemci kaç derece?","Pil yüzde kaç?",
            "Pil sıcaklığını göster ve telefonu soğut","Şarj oluyor mu?"))assertFalse(s,BatteryTemperatureRequest.matches(s))
    }
    @Test fun usesTenthsOfADegreeAndDoesNotInventMissingReadings() {
        assertEquals("Battery temperature: 37.4 °C",BatteryStatus.temperatureSnapshot(true,374))
        assertEquals("Battery temperature: 26 °C",BatteryStatus.temperatureSnapshot(true,260))
        assertEquals("Battery temperature: -1.2 °C",BatteryStatus.temperatureSnapshot(true,-12))
        assertNull(BatteryStatus.temperatureSnapshot(true,null))
        assertNull(BatteryStatus.temperatureSnapshot(true,Int.MIN_VALUE))
        assertNull(BatteryStatus.temperatureSnapshot(false,374))
    }
}