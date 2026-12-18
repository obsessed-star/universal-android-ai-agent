package com.universal.agent

import android.content.Intent
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.os.PowerManager
import android.provider.Settings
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
class EmulatorScreenDimmingTest {
    @Test fun distinguishesManualFromAutomaticWithoutChangingSettings() {
        val i=InstrumentationRegistry.getInstrumentation()
        assumeTrue(android.os.Build.HARDWARE.contains("ranchu") &&
            InstrumentationRegistry.getArguments().getString("study")=="orbit-profile-qa")
        val c=i.targetContext
        val cfg=SecureSettings(c)
        cfg.setupDone=true
        val api=cfg.requests
        val mode=Settings.System.SCREEN_BRIGHTNESS_MODE
        val level=Settings.System.SCREEN_BRIGHTNESS
        val r=c.contentResolver
        fun read(k:String)=Settings.System.getString(r,k)
        fun set(k:String,v:String?) {
            require(k==mode || k==level)
            require(v==null || v.matches(Regex("[0-9]{1,3}")))
            val command=if(v==null)"settings delete system "+k else "settings put system "+k+" "+v
            ParcelFileDescriptor.AutoCloseInputStream(i.uiAutomation.executeShellCommand(command)).use{it.readBytes()}
        }
        val originalMode=read(mode)
        val originalLevel=read(level)
        val d=UiDevice.getInstance(i)
        Configurator.getInstance().waitForIdleTimeout=550
        val field=By.pkg(c.packageName).clazz("android.widget.EditText")
        fun node(s:BySelector)=checkNotNull(d.wait(Until.findObject(s),14000)){"Missing "+s+" in "+d.currentPackageName}
        fun t(s:String)=By.pkg(c.packageName).text(s)
        fun mark(s:String){i.sendStatus(2,Bundle().apply{putString("profileCase",s)})}
        fun launch(){c.startActivity(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))}
        fun ask(s:String){ node(field).text=s;node(By.desc("Start task").enabled(true)).click();node(t("Why might the screen be dim?")) }
        fun power()=if(c.getSystemService(PowerManager::class.java).isPowerSaveMode)"Battery saver is on" else "Battery saver is off"
        try {
            set(mode,"0");set(level,"43")
            assertEquals("0",read(mode))
            assertEquals("43",read(level))
            launch()
            if(!d.wait(Until.hasObject(field),6500)){
                d.findObject(By.pkg("android").text(Pattern.compile("(?i)^wait$")))?.click()
                d.wakeUp();d.pressHome();launch()
            }
            ask("Ekran niye bir anda karardı?")
            node(t("Brightness setting: 43/255"))
            node(t(power()))
            node(t("Close")).click()
            assertEquals("43",read(level))
            assertEquals("0",read(mode))
            mark("1 PASS reads low manual brightness with no settings write")
            set(mode,"1")
            assertEquals("1",read(mode))
            ask("Ekran karradı bir bak")
            node(t("Adaptive brightness is on. This setting doesn't show the current brightness."))
            assertFalse(d.hasObject(t("Brightness setting: 43/255")))
            mark("2 PASS automatic brightness does not reuse manual value")
            node(By.pkg(c.packageName).textContains("cause is still unknown"))
            assertEquals(c.packageName,d.currentPackageName)
            assertEquals("1",read(mode))
            assertEquals(api,cfg.requests)
            mark("3 PASS no false cause, setting or network action")
        }finally{
            set(mode,originalMode)
            set(level,originalLevel)
        }
    }
}