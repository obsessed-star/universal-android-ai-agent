package com.universal.agent

import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Bundle
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import com.universal.agent.storage.SecureSettings
import java.math.BigDecimal
import java.util.regex.Pattern
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EmulatorBatteryTemperatureTest {
    @Test fun displaysReportedBatteryTemperatureAndNotAPhoneDiagnosis(){
        val i=InstrumentationRegistry.getInstrumentation()
        assumeTrue(android.os.Build.HARDWARE.contains("ranchu") &&
            InstrumentationRegistry.getArguments().getString("study")=="orbit-profile-qa")
        val c=i.targetContext
        val cfg=SecureSettings(c)
        cfg.setupDone=true
        val api=cfg.requests
        val measurement=checkNotNull(c.registerReceiver(null,IntentFilter(Intent.ACTION_BATTERY_CHANGED)))
        assertTrue(measurement.getBooleanExtra(BatteryManager.EXTRA_PRESENT,false))
        val raw=measurement.getIntExtra(BatteryManager.EXTRA_TEMPERATURE,Int.MIN_VALUE)
        assertTrue(raw in -1000..1500)
        val expected="Battery temperature: "+BigDecimal.valueOf(raw.toLong(),1).stripTrailingZeros().toPlainString().replace('.',',')+" °C"
        val d=UiDevice.getInstance(i)
        Configurator.getInstance().waitForIdleTimeout=550
        val field=By.pkg(c.packageName).clazz("android.widget.EditText")
        fun node(s:BySelector)=checkNotNull(d.wait(Until.findObject(s),14000)){"Missing "+s+" in "+d.currentPackageName}
        fun t(s:String)=By.pkg(c.packageName).text(s)
        fun mark(s:String){i.sendStatus(2,Bundle().apply{putString("profileCase",s)})}
        fun launch(){c.startActivity(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))}
        launch()
        if(!d.wait(Until.hasObject(field),6500)){
            d.findObject(By.pkg("android").text(Pattern.compile("(?i)^wait$")))?.click()
            d.wakeUp();d.pressHome();launch()
        }
        for((k,s) in listOf("Telefon çok ısındı, pil kaç derece?","Pil sıcaklğı kaç?").withIndex()){
            node(field).text=s
            node(By.desc("Start task").enabled(true)).click()
            node(t("Battery temperature"))
            node(t(expected))
            node(By.pkg(c.packageName).textContains("CPU temperature"))
            node(t("Close")).click()
            mark((k+1).toString()+" PASS correctly reports Android battery temperature: raw="+raw)
        }
        assertEquals(c.packageName,d.currentPackageName)
        assertEquals(api,cfg.requests)
        mark("3 PASS local read-only result")
    }
}