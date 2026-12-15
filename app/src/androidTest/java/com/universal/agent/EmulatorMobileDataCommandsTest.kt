package com.universal.agent

import android.content.Intent
import android.net.ConnectivityManager
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import com.universal.agent.storage.SecureSettings
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EmulatorMobileDataCommandsTest {
    @Test fun opensUsageAndSaverInSystemSettingsWithoutChangingData(){
        val i=InstrumentationRegistry.getInstrumentation()
        assumeTrue(android.os.Build.HARDWARE.contains("ranchu") &&
            InstrumentationRegistry.getArguments().getString("study")=="orbit-profile-qa")
        val c=i.targetContext
        val cfg=SecureSettings(c)
        cfg.setupDone=true
        val calls=cfg.requests
        val cm=c.getSystemService(ConnectivityManager::class.java)
        val before=cm.restrictBackgroundStatus
        fun shell(s:String)=ParcelFileDescriptor.AutoCloseInputStream(i.uiAutomation.executeShellCommand(s))
            .bufferedReader().use{it.readText()}
        val simBefore=shell("settings get global mobile_data").trim()
        val d=UiDevice.getInstance(i)
        Configurator.getInstance().waitForIdleTimeout=550
        fun a(s:BySelector)=checkNotNull(d.wait(Until.findObject(s),10500)){"Missing "+s+" in "+d.currentPackageName}
        fun t(s:String)=By.pkg(c.packageName).text(s)
        val field=By.pkg(c.packageName).clazz("android.widget.EditText")
        fun submit(s:String,title:String){
            a(field).text=s
            a(By.desc("Görevi başlat").enabled(true)).click()
            a(t(title))
        }
        fun mark(s:String){i.sendStatus(2,Bundle().apply{putString("profileCase",s)})}
        c.startActivity(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        submit("İnternet paketimi hangi uygulama bitiriyor?","Mobil veri kullanımı")
        a(t("Vazgeç")).click()
        a(field)
        assertEquals(c.packageName,d.currentPackageName)
        mark("1 PASS cancellation")
        val cases=listOf(
            Triple("İnternet paketimi hangi uygulama bitiriyor?","Mobil veri kullanımı","DataUsageSummaryActivity"),
            Triple("Bu ay hangi uygulama en çok internet harcamış?","Mobil veri kullanımı","DataUsageSummaryActivity"),
            Triple("Veri tasarrufu ayarını aç","Veri tasarrufu ayarları","DataSaverSummaryActivity"))
        for((k,row) in cases.withIndex()){
            val (prompt,title,activity)=row
            submit(prompt,title)
            a(t("Ayarları aç")).click()
            val end=SystemClock.elapsedRealtime()+9500
            var foreground=""
            var matched=false
            while(SystemClock.elapsedRealtime()<end && !matched){
                foreground=shell("dumpsys activity activities | grep topResumedActivity")
                matched=foreground.contains("com.android.settings") && foreground.contains(activity)
                if(!matched)SystemClock.sleep(180)
            }
            assertTrue("Expected $activity, got $foreground",matched)
            val header=if(k<2)"(?i).*(?:data usage|mobile data|data warning).*" else "(?i).*data saver.*"
            a(By.pkg("com.android.settings").text(java.util.regex.Pattern.compile(header)))
            d.pressBack()
            a(field)
            mark("${k+2} PASS verified Settings "+activity)
        }
        assertEquals(simBefore,shell("settings get global mobile_data").trim())
        assertEquals(before,cm.restrictBackgroundStatus)
        assertEquals(calls,cfg.requests)
    }
}
