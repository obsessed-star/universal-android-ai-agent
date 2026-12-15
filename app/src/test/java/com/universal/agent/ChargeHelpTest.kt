package com.universal.agent
import com.universal.agent.ui.TaskRouting
import com.universal.agent.core.*
import android.os.BatteryManager
import org.junit.Assert.*
import org.junit.Test
class ChargeHelpTest {
    @Test fun routesEverydayComplaintsLocally() {
        val prompts=listOf("Şarja taktım ama yüzde artmıyor","Şarj aleti takılı ama şarj olmuyor","Kablo takılı, telefon şarj alıyor mu?","Telefon şarj olmuyor, bir kontrol eder misin?","Şarj neden dolmuyor?","Pili şarja bağladım, doluyor mu?","Telefon şarz almıyo","Şarj bağlantısını kontrol eder misin?")
        val wrong=prompts.filter {
            TaskRouting.choose(it,true,true,true,true).name!="CHARGE_HELP" ||
                TaskRouting.choose(it,false,false,false,false).name!="CHARGE_HELP"
        }
        assertTrue(wrong.joinToString(" | "),wrong.isEmpty())
    }

    @Test fun differentiatesChargingFullAndUnpluggedWithoutInventingCause() {
        val examples=listOf(
            ChargeHelp.State.CHARGING to ChargeHelp.diagnose(37,100,1,BatteryManager.BATTERY_STATUS_CHARGING),
            ChargeHelp.State.FULL to ChargeHelp.diagnose(100,100,1,BatteryManager.BATTERY_STATUS_FULL),
            ChargeHelp.State.CONNECTED_NOT_CHARGING to ChargeHelp.diagnose(37,100,1,BatteryManager.BATTERY_STATUS_NOT_CHARGING),
            ChargeHelp.State.CONNECTED_NOT_CHARGING to ChargeHelp.diagnose(37,100,2,BatteryManager.BATTERY_STATUS_DISCHARGING),
            ChargeHelp.State.NO_POWER to ChargeHelp.diagnose(37,100,0,BatteryManager.BATTERY_STATUS_DISCHARGING),
            ChargeHelp.State.UNKNOWN to ChargeHelp.diagnose(37,0,-1,BatteryManager.BATTERY_STATUS_UNKNOWN),
            ChargeHelp.State.UNKNOWN to ChargeHelp.diagnose(37,100,1,BatteryManager.BATTERY_STATUS_UNKNOWN)
        )
        for((state,data) in examples){assertEquals(state,data.state); assertTrue(data.next.isNotBlank())}
        assertEquals(37,examples.first().second.percent)
        assertNull(examples[5].second.percent)
        assertFalse(RemotePlan.eligible("Telefon şarz almıyo"))
        assertFalse(ChargeHelp.matches("Şarja taktım ama yüzde artmıyor, ayarları sıfırla"))
    }
}
