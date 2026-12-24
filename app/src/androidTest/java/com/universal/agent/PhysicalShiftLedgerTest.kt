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
class PhysicalShiftLedgerTest{
    @Test fun addsOnceRejectsOverlapAndConfirmsRemoval(){
        val i=InstrumentationRegistry.getInstrumentation()
        assumeTrue(android.os.Build.MODEL == "NX799J" &&
            InstrumentationRegistry.getArguments().getString("study")=="orbit-own-redmagic")
        val c=i.targetContext
        val cfg=SecureSettings(c)
        check(cfg.setupDone) { "Complete Zerage setup first" }; Configurator.getInstance().uiAutomationFlags=android.app.UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES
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
            x(By.desc("Görevi başlat").enabled(true)).click()
        }
        launch()
        if(!d.wait(Until.hasObject(field),6500)){
            d.findObject(By.pkg("android").text(Pattern.compile("(?i)^wait$")))?.click()
            d.wakeUp();d.pressHome();launch()
        }
        val add="Vardiya kaydı: 2041-01-31 18:00-02:00, 30 dakika mola"
        submit(add)
        x(contains("Net: 7 saat 30 dakika"))
        x(t("Vazgeç")).click()
        submit("Vardiya kayıtlarım: 2041-01")
        x(t("Bu ay kayıt yok."))
        x(t("Kapat")).click()
        submit("Vardiyamı kaydet: 2041-01-31 18.00 ile ertesi gün 02.00, 30 dk mola")
        x(t("Vardiyayı kaydet")).click()
        x(t("Vardiya kaydedildi."))
        x(t("Kapat")).click()
        mark("1 PASS")
        submit(add)
        x(t("Vardiyayı kaydet")).click()
        x(t("Bu vardiya zaten kayıtlı."))
        x(t("Kapat")).click()
        submit("Vardiya kaydet: 2041-02-01 01:00-04:00")
        x(t("Vardiyayı kaydet")).click()
        x(t("Bu vardiya başka bir kayıtla çakışıyor."))
        x(t("Kapat")).click()
        submit("Vardiya kayıt defteri: 2041-01")
        x(t("Toplam net: 7 saat 30 dakika"))
        mark("2 PASS")
        x(t("Kaydı kaldır")).click()
        x(t("Vazgeç")).click()
        x(t("Toplam net: 7 saat 30 dakika"))
        x(t("Kaydı kaldır")).click()
        x(t("Kaydı sil")).click()
        x(t("Bu ay kayıt yok."))
        x(t("Kapat")).click()
        submit("Vardiya kayıtlarım: 2041-01")
        x(t("Toplam net: 0 dakika"))
        assertEquals(calls,cfg.requests)
        mark("3 PASS")
    }
}