package com.universal.agent

import android.content.Intent
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.os.PowerManager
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
class EmulatorBatteryUsageCommandsTest {
    @Test fun opensRealBatteryUsageAndNeverChangesBatterySaver(){
        val i=InstrumentationRegistry.getInstrumentation()
        assumeTrue(android.os.Build.HARDWARE.contains("ranchu") &&
            InstrumentationRegistry.getArguments().getString("study")=="orbit-profile-qa")
        val c=i.targetContext
        val cfg=SecureSettings(c)
        cfg.setupDone=true
        val calls=cfg.requests
        val power=c.getSystemService(PowerManager::class.java)
        val before=power.isPowerSaveMode
        val d=UiDevice.getInstance(i)
        Configurator.getInstance().waitForIdleTimeout=550
        fun shell(cmd:String)=ParcelFileDescriptor.AutoCloseInputStream(i.uiAutomation.executeShellCommand(cmd))
            .bufferedReader().use{it.readText()}
        fun a(s:BySelector)=checkNotNull(d.wait(Until.findObject(s),11000)){"Missing "+s+" in "+d.currentPackageName}
        fun t(s:String)=By.pkg(c.packageName).text(s)
        val field=By.pkg(c.packageName).clazz("android.widget.EditText")
        fun submit(s:String){
            a(field).text=s
            a(By.desc("Start task").enabled(true)).click()
            a(t("Battery usage"))
        }
        fun mark(s:String){i.sendStatus(2,Bundle().apply{putString("profileCase",s)})}
        c.startActivity(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        submit("Hangi uygulama pili en çok tüketiyor?")
        a(t("Cancel")).click()
        a(field)
        assertEquals(c.packageName,d.currentPackageName)
        mark("1 PASS cancel stays in Zerage")
        val cases=listOf("Hangi uygulama pili en çok tüketiyor?","Şarjım niye bu kadar çabuk bitiyor?","Hangi uygulama sarji cok harciyor")
        for((index,s) in cases.withIndex()){
            submit(s)
            a(t("Open settings")).click()
            val deadline=SystemClock.elapsedRealtime()+9000
            var verified=false
            while(SystemClock.elapsedRealtime()<deadline && !verified){
                verified=shell("dumpsys activity activities | grep topResumedActivity").lineSequence()
                    .any{it.contains("com.android.settings") && it.contains("PowerUsageAdvancedActivity")}
                if(!verified)SystemClock.sleep(200)
            }
            assertTrue("Expected Android Battery usage activity",verified)
            a(By.pkg("com.android.settings").text(java.util.regex.Pattern.compile("(?i).*battery usage.*")))
            d.pressBack()
            a(field)
            mark("${index+2} PASS actual Battery usage screen")
        }
        assertEquals(before,power.isPowerSaveMode)
        assertEquals(calls,cfg.requests)
    }
}
