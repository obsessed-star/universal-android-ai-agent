package com.universal.agent
import android.content.Intent
import android.os.Bundle
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import com.universal.agent.storage.SecureSettings
import java.util.regex.Pattern
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EmulatorShiftLedgerTest{
    @Test fun addsOnceRejectsOverlapAndConfirmsRemoval(){
        val i=InstrumentationRegistry.getInstrumentation()
        assumeTrue(android.os.Build.HARDWARE.contains("ranchu") &&
            InstrumentationRegistry.getArguments().getString("study")=="orbit-profile-qa")
        val c=i.targetContext
        val cfg=SecureSettings(c)
        cfg.setupDone=true
        val calls=cfg.requests
        val d=UiDevice.getInstance(i)
        Configurator.getInstance().waitForIdleTimeout=550
        val field=By.pkg(c.packageName).clazz("android.widget.EditText")
        fun x(s:BySelector)=checkNotNull(d.wait(Until.findObject(s),14000)){"Missing "+s+" in "+d.currentPackageName}
        fun t(s:String)=By.pkg(c.packageName).text(s)
        fun contains(s:String)=By.pkg(c.packageName).textContains(s)
        fun mark(s:String){i.sendStatus(2,Bundle().apply{putString("profileCase",s)})}
        fun launch(){c.startActivity(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))}
        fun submit(s:String){
            x(field).text=s
            x(By.desc("Start task").enabled(true)).click()
        }
        launch()
        if(!d.wait(Until.hasObject(field),6500)){
            d.findObject(By.pkg("android").text(Pattern.compile("(?i)^wait$")))?.click()
            d.wakeUp();d.pressHome();launch()
        }
        val add="Vardiya kaydı: 2031-01-31 18:00-02:00, 30 dakika mola"
        submit(add)
        x(contains("Net: 7 saat 30 dakika"))
        x(t("Cancel")).click()
        submit("Vardiya kayıtlarım: 2031-01")
        x(t("No shifts recorded this month."))
        x(t("Close")).click()
        submit("Vardiyamı kaydet: 2031-01-31 18.00 ile ertesi gün 02.00, 30 dk mola")
        x(t("Save shift")).click()
        x(t("Shift saved."))
        x(t("Close")).click()
        mark("1 PASS")
        submit(add)
        x(t("Save shift")).click()
        x(t("This shift is already in your log."))
        x(t("Close")).click()
        submit("Vardiya kaydet: 2031-02-01 01:00-04:00")
        x(t("Save shift")).click()
        x(t("This shift overlaps with another entry."))
        x(t("Close")).click()
        submit("Vardiya kayıt defteri: 2031-01")
        x(t("Toplam net: 7 saat 30 dakika"))
        mark("2 PASS")
        x(t("Remove shift")).click()
        x(t("Cancel")).click()
        x(t("Toplam net: 7 saat 30 dakika"))
        x(t("Remove shift")).click()
        x(t("Delete shift")).click()
        x(t("No shifts recorded this month."))
        x(t("Close")).click()
        submit("Vardiya kayıtlarım: 2031-01")
        x(t("Net hours: 0 min"))
        assertEquals(calls,cfg.requests)
        mark("3 PASS")
    }
}