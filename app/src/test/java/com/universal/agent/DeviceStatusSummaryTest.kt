package com.universal.agent
import android.os.BatteryManager
import com.universal.agent.core.*
import com.universal.agent.ui.TaskRouting
import org.junit.Assert.*
import org.junit.Test

class DeviceStatusSummaryTest {
    @Test fun routesSummaryWithoutCloudOrAccessibility(){
        for(input in listOf(
            "Telefonumun durum özetini göster",
            "Lütfen telefonun genel durumunu özetle.",
            "Pil, depolama ve bağlantı durumunu göster",
            "Sarj, bos alan ve internet durumunu ozetle",
            "Telefon ne durumda?",
            "Cihazın sistem özetini ver"
        )){
            assertTrue(input,DeviceStatusSummary.matches(input))
            assertEquals(input,TaskRouting.Route.DEVICE_STATUS,TaskRouting.choose(input,false,false,false,false))
            assertEquals(input,TaskRouting.Route.DEVICE_STATUS,TaskRouting.choose(input,true,true,true,true))
            assertFalse(input,RemotePlan.eligible(input))
        }
        assertFalse(DeviceStatusSummary.matches("Telefonun durumunu özetle ve uçak modunu aç"))
        assertFalse(DeviceStatusSummary.matches("Telefonu şarj et"))
    }
    @Test fun displaysUnknownValuesAndUnvalidatedNetworkHonestly(){
        assertEquals("Battery level unknown",DeviceStatusSummary.battery(-1,100,0,0))
        assertEquals("60% • Plugged in, not charging",DeviceStatusSummary.battery(3,5,2,BatteryManager.BATTERY_STATUS_NOT_CHARGING))
        assertEquals("1.0 GB free / 2.0 GB",DeviceStatusSummary.storage(1000000000,2000000000))
        assertEquals("Free space unknown",DeviceStatusSummary.storage(3,2))
        assertEquals("No active network",DeviceStatusSummary.connection(true,false,null,false))
        assertEquals("Wi‑Fi • Internet access unverified",DeviceStatusSummary.connection(true,true,"Wi‑Fi",false))
        assertEquals("Mobile network • Internet access verified",DeviceStatusSummary.connection(true,true,"Mobile network",true))
    }
}
