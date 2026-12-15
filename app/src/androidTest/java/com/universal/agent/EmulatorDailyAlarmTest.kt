package com.universal.agent
import android.content.Intent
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
class EmulatorDailyAlarmTest{
    @Test fun confirmsOneAlarmInClockAndCancelsOther(){
        val i=InstrumentationRegistry.getInstrumentation()
        assumeTrue(android.os.Build.HARDWARE.contains("ranchu") && InstrumentationRegistry.getArguments().getString("study")=="orbit-profile-qa")
        val c=i.targetContext
        val cfg=SecureSettings(c)
        cfg.setupDone=true
        val calls=cfg.requests
        val d=UiDevice.getInstance(i)
        Configurator.getInstance().waitForIdleTimeout=550
        fun await(s:BySelector)=checkNotNull(d.wait(Until.findObject(s),14000)){"Missing "+s+" in "+d.currentPackageName}
        fun t(s:String)=By.pkg(c.packageName).text(s)
        fun submit(s:String){
            await(By.pkg(c.packageName).clazz("android.widget.EditText")).text=s
            await(By.desc("Görevi başlat").enabled(true)).click()
        }
        fun mark(s:String){i.sendStatus(2,Bundle().apply{putString("profileCase",s)})}
        c.startActivity(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        submit("Sabah yedide beni uyandır")
        await(By.pkg(c.packageName).textContains("07:00"))
        await(t("Vazgeç")).click()
        await(By.pkg(c.packageName).clazz("android.widget.EditText"))
        mark("1 PASS morning preview cancelled")
        submit("7 alarm kur")
        await(By.pkg(c.packageName).textContains("Saati net"))
        await(t("Tamam")).click()
        mark("2 PASS ambiguous hour rejected")
        submit("Saat 16:25’e alarm kurar mısın?")
        await(By.pkg(c.packageName).textContains("16:25"))
        await(t("Alarmı kur")).click()
        val pkg="com.android.deskclock"
        val time=java.util.regex.Pattern.compile(".*(?:16:25|4:25).*")
        await(By.pkg(pkg).text(time))
        await(By.pkg(pkg).textContains("Orbit"))
        val sw=checkNotNull(d.wait(Until.findObject(By.pkg(pkg).checkable(true).checked(true)),8000))
        assertTrue(sw.isChecked)
        mark("3 PASS named alarm present with active switch")
        assertEquals(calls,cfg.requests)
    }
}
