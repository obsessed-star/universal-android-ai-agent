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
class PhysicalChargeHelpTest {
    @Test fun showsObservedChargingState(){
        val i=InstrumentationRegistry.getInstrumentation()
        val args=InstrumentationRegistry.getArguments()
        assumeTrue(android.os.Build.MODEL == "NX799J" && args.getString("study")=="orbit-own-redmagic")
        val ctx=i.targetContext
        val battery=checkNotNull(ctx.registerReceiver(null,IntentFilter(Intent.ACTION_BATTERY_CHANGED)))
        val level=battery.getIntExtra(BatteryManager.EXTRA_LEVEL,-1)
        val scale=battery.getIntExtra(BatteryManager.EXTRA_SCALE,-1)
        val plugged=battery.getIntExtra(BatteryManager.EXTRA_PLUGGED,-1)
        val status=battery.getIntExtra(BatteryManager.EXTRA_STATUS,-1)
        val cfg=SecureSettings(ctx)
        check(cfg.setupDone) { "Complete Zerage setup first" }; Configurator.getInstance().uiAutomationFlags=android.app.UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES
        val requests=cfg.requests
        val expected=when {
            status==BatteryManager.BATTERY_STATUS_FULL -> "Android pili dolu olarak bildiriyor."
            status==BatteryManager.BATTERY_STATUS_CHARGING -> "Android telefonun şarj olduğunu bildiriyor."
            plugged>0 && status in setOf(BatteryManager.BATTERY_STATUS_DISCHARGING,BatteryManager.BATTERY_STATUS_NOT_CHARGING) -> "Güç algılanıyor ama telefon şu anda şarj olmuyor."
            plugged==0 -> "Telefon şu anda bir güç kaynağı algılamıyor."
            else -> "Şarj durumu doğrulanamadı."
        }
        val d=UiDevice.getInstance(i)
        Configurator.getInstance().waitForIdleTimeout=500
        val edit=By.pkg(ctx.packageName).clazz("android.widget.EditText").enabled(true)
        fun t(s:String)=By.pkg(ctx.packageName).text(s)
        val cases=listOf("Şarja taktım ama yüzde artmıyor","Kablo takılı, telefon şarj alıyor mu?",
             "Telefon şarz almıyo","Şarj neden dolmuyor?")
        ctx.startActivity(Intent(ctx,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
        for((k,goal) in cases.withIndex()){
            checkNotNull(d.wait(Until.findObject(edit),9500)).text=goal
            checkNotNull(d.wait(Until.findObject(By.clazz("android.widget.EditText").text(goal)),3200))
            checkNotNull(d.wait(Until.findObject(By.desc("Görevi başlat").enabled(true)),5000)).click()
            assertTrue(goal,d.wait(Until.hasObject(t("Şarj kontrolü")),6500))
            val label=checkNotNull(d.wait(Until.findObject(By.pkg(ctx.packageName).textStartsWith("Pil: %")),5500)).text; assertTrue(scale>0 && level in 0..scale && kotlin.math.abs(label.substringAfter("%").toInt()-level*100/scale)<=1)
            assertTrue(expected,d.wait(Until.hasObject(t(expected)),5500))
            checkNotNull(d.wait(Until.findObject(t("Kapat")),5000)).click()
            i.sendStatus(2,Bundle().apply{putString("profileCase","${k+1} PASS "+expected)})
        }
        assertEquals(requests,cfg.requests)
    }
}