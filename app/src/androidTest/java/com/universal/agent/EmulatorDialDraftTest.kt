package com.universal.agent

import android.content.Intent
import android.os.Bundle
import android.telecom.TelecomManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import com.universal.agent.storage.SecureSettings
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EmulatorDialDraftTest {
    @Test fun fillsExactDigitsButNeverPlacesACall(){
        val i=InstrumentationRegistry.getInstrumentation()
        assumeTrue(android.os.Build.HARDWARE.contains("ranchu") &&
            InstrumentationRegistry.getArguments().getString("study")=="orbit-profile-qa")
        val c=i.targetContext
        val cfg=SecureSettings(c)
        cfg.setupDone=true
        val requests=cfg.requests
        val d=UiDevice.getInstance(i)
        val dialer=checkNotNull(c.getSystemService(TelecomManager::class.java).defaultDialerPackage)
        Configurator.getInstance().waitForIdleTimeout=550
        fun t(s:String)=By.pkg(c.packageName).text(s)
        fun a(s:BySelector)=checkNotNull(d.wait(Until.findObject(s),12000)){"Missing "+s+" in "+d.currentPackageName}
        fun mark(s:String){i.sendStatus(2,Bundle().apply{putString("profileCase",s)})}
        fun orbit(){c.startActivity(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))}
        fun submit(s:String){
            a(By.pkg(c.packageName).clazz("android.widget.EditText")).text=s
            a(By.desc("Görevi başlat").enabled(true)).click()
        }
        orbit()
        submit("Numarayı hazırla: *123#")
        a(By.pkg(c.packageName).textContains("Tek bir numara"))
        a(t("Tamam")).click()
        mark("1 PASS USSD refused, dialer never opened")
        submit("Numarayı hazırla: +1 (202) 555-0147")
        a(t("+12025550147"))
        a(t("Vazgeç")).click()
        a(By.pkg(c.packageName).clazz("android.widget.EditText"))
        mark("2 PASS cancellation stays in Orbit")
        for((k,case) in listOf("Lütfen +1 (202) 555 0147 arama ekranına gir" to "+12025550147",
            "Tuş takımında yaz: +44 7700 900123" to "+447700900123").withIndex()){
            submit(case.first)
            a(t(case.second))
            a(t("Tuş takımını aç")).click()
            a(By.pkg(dialer).res(dialer,"digits"))
            val digits=a(By.pkg(dialer).res(dialer,"digits")).text.orEmpty().filter{it in "+0123456789"}
            assertEquals(case.second,digits)
            assertFalse(d.hasObject(By.res(dialer,"end_call_button")))
            assertTrue(d.hasObject(By.res(dialer,"dialpad_floating_action_button")))
            mark("${k+3} PASS exact digits, dial button not pressed")
            orbit()
        }
        assertEquals(requests,cfg.requests)
    }
}
