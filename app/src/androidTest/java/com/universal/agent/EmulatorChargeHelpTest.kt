package com.universal.agent
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Bundle
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import com.universal.agent.storage.SecureSettings
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EmulatorChargeHelpTest {
    @Test fun showsObservedChargingState(){
        val i=InstrumentationRegistry.getInstrumentation()
        val args=InstrumentationRegistry.getArguments()
        assumeTrue(android.os.Build.HARDWARE.contains("ranchu") && args.getString("study")=="orbit-profile-qa")
        val charging=args.getString("charging")=="yes"
        val ctx=i.targetContext
        val battery=checkNotNull(ctx.registerReceiver(null,IntentFilter(Intent.ACTION_BATTERY_CHANGED)))
        assertTrue(battery.getIntExtra(BatteryManager.EXTRA_PLUGGED,0)>0)
        assertEquals(37,battery.getIntExtra(BatteryManager.EXTRA_LEVEL,-1))
        assertEquals(if(charging) BatteryManager.BATTERY_STATUS_CHARGING else BatteryManager.BATTERY_STATUS_NOT_CHARGING,
            battery.getIntExtra(BatteryManager.EXTRA_STATUS,-1))
        val cfg=SecureSettings(ctx)
        cfg.setupDone=true
        val requests=cfg.requests
        val expected=if(charging)"Android reports that your phone is charging." else "Power is connected, but your phone isn't charging."
        val d=UiDevice.getInstance(i)
        Configurator.getInstance().waitForIdleTimeout=500
        val edit=By.pkg(ctx.packageName).clazz("android.widget.EditText").enabled(true)
        fun t(s:String)=By.pkg(ctx.packageName).text(s)
        val cases=listOf("Şarja taktım ama yüzde artmıyor","Kablo takılı, telefon şarj alıyor mu?",
             "Telefon şarz almıyo","Şarj neden dolmuyor?")
        ctx.startActivity(Intent(ctx,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        for((k,goal) in cases.withIndex()){
            checkNotNull(d.wait(Until.findObject(edit),9500)).text=goal
            checkNotNull(d.wait(Until.findObject(By.desc("Start task").enabled(true)),5000)).click()
            assertTrue(goal,d.wait(Until.hasObject(t("Charging status")),6500))
            assertTrue(goal,d.wait(Until.hasObject(t("Pil: %37")),5500))
            assertTrue(expected,d.wait(Until.hasObject(t(expected)),5500))
            checkNotNull(d.wait(Until.findObject(t("Close")),5000)).click()
            i.sendStatus(2,Bundle().apply{putString("profileCase","${k+1} PASS "+expected)})
        }
        assertEquals(requests,cfg.requests)
    }
}