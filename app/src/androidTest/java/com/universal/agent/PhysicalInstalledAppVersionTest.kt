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
class PhysicalInstalledAppVersionTest {
    @Test fun comparesReportsWithAndroidPackageMetadata(){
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
        fun a(s:BySelector)=checkNotNull(d.wait(Until.findObject(s),11500)){"Missing "+s+" in "+d.currentPackageName}
        fun t(s:String)=By.pkg(c.packageName).text(s)
        fun submit(s:String){a(field).text=s;a(By.desc("Görevi başlat").enabled(true)).click()}
        fun launch(){c.startActivity(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))}
        fun mark(s:String){i.sendStatus(2,Bundle().apply{putString("profileCase",s)})}
        launch()
        if(!d.wait(Until.hasObject(field),6500)){
            d.findObject(By.pkg("android").text(Pattern.compile("(?i)^wait$")))?.click()
            d.wakeUp();d.pressHome();launch()
        }
        submit("Bu Uygulama Cihazda Yok hangi sürümde?")
        a(By.pkg(c.packageName).textContains("uygulama bulunamadı"))
        a(t("Kapat")).click()
        mark("1 PASS missing app is not guessed")
        for((k,row) in listOf(Triple("Zerage hangi sürümde?","Zerage",c.packageName),
            Triple("Settings sürümü kaç?","Settings","com.android.settings")).withIndex()){
            @Suppress("DEPRECATION")
            val expected=c.packageManager.getPackageInfo(row.third,0).versionName
            submit(row.first)
            a(t(row.second+" sürümü"))
            a(t("Yüklü sürüm: "+expected))
            a(By.pkg(c.packageName).textContains("güncelleme durumu"))
            assertEquals(c.packageName,d.currentPackageName)
            a(t("Kapat")).click()
            mark("${k+2} PASS exact Android version for "+row.second)
        }
        assertEquals(calls,cfg.requests)
    }
}
