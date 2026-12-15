package com.universal.agent
import android.content.Intent
import android.os.Bundle
import android.os.ParcelFileDescriptor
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
class EmulatorMapLookupTest {
    @Test fun previewsExactQueryAndHandsOffOnlyAfterConsent(){
        val i=InstrumentationRegistry.getInstrumentation()
        assumeTrue(android.os.Build.HARDWARE.contains("ranchu") &&
            InstrumentationRegistry.getArguments().getString("study")=="orbit-profile-qa")
        val c=i.targetContext
        val pkg=i.context.packageName
        val cfg=SecureSettings(c)
        cfg.setupDone=true
        val api=cfg.requests
        val d=UiDevice.getInstance(i)
        Configurator.getInstance().waitForIdleTimeout=550
        val field=By.pkg(c.packageName).clazz("android.widget.EditText")
        fun x(s:BySelector)=checkNotNull(d.wait(Until.findObject(s),14000)){"Missing "+s+" in "+d.currentPackageName}
        fun t(s:String)=By.pkg(c.packageName).text(s)
        fun mark(s:String){i.sendStatus(2,Bundle().apply{putString("profileCase",s)})}
        fun launch(){c.startActivity(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))}
        fun enter(s:String){x(field).text=s;x(By.desc("Görevi başlat").enabled(true)).click()}
        fun shell(s:String):String=ParcelFileDescriptor.AutoCloseInputStream(i.uiAutomation.executeShellCommand(s)).bufferedReader().use{it.readText()}
        launch()
        if(!d.wait(Until.hasObject(field),6500)){
            d.findObject(By.pkg("android").text(Pattern.compile("(?i)^wait$")))?.click()
            d.wakeUp();d.pressHome();launch()
        }
        enter("Haritada Atakum Kütüphanesi ara")
        x(t("Atakum Kütüphanesi"))
        assertEquals(c.packageName,d.currentPackageName)
        x(t("Vazgeç")).click()
        x(field)
        mark("1 PASS preview and cancel without external activity")
        enter("Haritada: Samsun Kültür & Sanat Merkezi")
        x(t("Samsun Kültür & Sanat Merkezi"))
        x(t("Haritada aç")).click()
        x(By.pkg(pkg).text("QA map received: Samsun Kültür & Sanat Merkezi"))
        mark("2 PASS external map fixture received exact decoded UTF-8 query")
        d.pressBack()
        launch()
        x(field)
        run{
            enter("Haritada ara: Samsun Garı")
            x(t("Haritada aç")).click()
            x(t("Harita uygulaması açılamadı"))
            x(t("Google Haritalar’ı aç"))
            assertEquals(c.packageName,d.currentPackageName)
            x(t("Vazgeç")).click()
            x(field)
            assertEquals(api,cfg.requests)
            mark("3 PASS web fallback requires separate consent and can be cancelled")
        }
    }
}