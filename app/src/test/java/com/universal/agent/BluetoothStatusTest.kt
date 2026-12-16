package com.universal.agent

import android.bluetooth.BluetoothAdapter
import com.universal.agent.core.LightPlan
import com.universal.agent.core.LightStep
import com.universal.agent.core.PhoneTask
import org.junit.Assert.*
import org.junit.Test

class BluetoothStatusTest {
    @Test fun radioStateIsSeparateFromSettingsNavigationAndChanges() {
        val status = listOf(LightStep.Phone(PhoneTask.Action.BLUETOOTH_STATUS))
        assertEquals(status, LightPlan.parse("Bluetooth açık mı?"))
        assertEquals(status, LightPlan.parse("Mavi dişin durumunu söyle"))
        assertEquals(status, LightPlan.parse("Telefonumun Bluetooth’u açık olup olmadığını söyler misin?"))
        assertEquals(listOf(LightStep.Settings("bluetooth")), LightPlan.parse("Mavi diş ayarlarını aç"))
        assertNull(LightPlan.parse("Bluetooth'u kapat"))
        assertNull(LightPlan.parse("Bluetooth cihazlarını tara"))
        assertNull(LightPlan.parse("Bluetooth açık mı, sonra hoparlörü eşleştir"))
    }

    @Test fun transitionAndUnknownAreNotStableRadioStates() {
        assertEquals("Bluetooth is on", PhoneTask.bluetoothStatus(BluetoothAdapter.STATE_ON))
        assertEquals("Bluetooth is off", PhoneTask.bluetoothStatus(BluetoothAdapter.STATE_OFF))
        assertEquals("Bluetooth is turning on", PhoneTask.bluetoothStatus(BluetoothAdapter.STATE_TURNING_ON))
        assertEquals("Bluetooth is turning off", PhoneTask.bluetoothStatus(BluetoothAdapter.STATE_TURNING_OFF))
        assertNull(PhoneTask.bluetoothStatus(BluetoothAdapter.ERROR))
    }
}