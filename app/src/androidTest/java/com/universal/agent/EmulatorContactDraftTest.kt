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
class EmulatorContactDraftTest {
    @Test fun prefillsSystemEditorAndDoesNotSave(){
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
        fun t(s:String)=By.pkg(c.packageName).text(s)
        fun a(s:BySelector)=checkNotNull(d.wait(Until.findObject(s),11500)){"Missing "+s+" in "+d.currentPackageName}
        fun tap(s:BySelector){
            repeat(3){try{a(s).click();return}catch(_:StaleObjectException){}}
            error("Unstable selector "+s)
        }
        fun launch(){c.startActivity(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))}
        fun submit(s:String){a(field).text=s;tap(By.desc("Start task").enabled(true))}
        fun mark(s:String){i.sendStatus(2,Bundle().apply{putString("profileCase",s)})}
        launch()
        if(!d.wait(Until.hasObject(field),7000)){
            d.findObject(By.pkg("android").text(Pattern.compile("(?i)^wait$")))?.click()
            d.wakeUp();d.pressHome();launch()
        }
        submit("Rehber taslağı: Örnek Çağrı | *123#")
        a(By.pkg(c.packageName).textContains("Tek isim ve tek numara"))
        tap(t("Close"))
        mark("1 PASS service code rejected")
        submit("Kişi taslağı hazırla: Örnek Çağrı | +1 (202) 555-0147")
        a(t("Örnek Çağrı"))
        a(t("+12025550147"))
        tap(t("Cancel"))
        a(field)
        mark("2 PASS cancel stays in Zerage")
        submit("Rehbere yeni kişi: Örnek Çağrı | +1 (202) 555-0147")
        tap(t("Open in Contacts"))
        val pkg="com.android.contacts"
        val chooseLocal=By.text(Pattern.compile("(?i)^(?:keep local|keep on device|keep on this device|use without an account)$"))
        if(d.wait(Until.hasObject(By.pkg(pkg).textContains("add an account that will back up your contacts")),4500)){
            tap(By.pkg(pkg).text(Pattern.compile("(?i)^cancel$")))
        }else d.wait(Until.findObject(chooseLocal),2000)?.let{tap(chooseLocal)}
        val name=Pattern.compile(".*(?:Örnek|Çağrı).*")
        if(!d.wait(Until.hasObject(By.pkg(pkg).clazz("android.widget.EditText").text(name)),10000)){
            val dump=java.io.ByteArrayOutputStream()
            d.dumpWindowHierarchy(dump)
            val labels=dump.toString("UTF-8").lineSequence().mapNotNull{
                Regex("""text="([^"]+)"""").find(it)?.groupValues?.get(1)
            }.distinct().joinToString()
            error("System editor name not visible: "+d.currentPackageName+"; "+labels)
        }
        val entries=d.findObjects(By.pkg(pkg).clazz("android.widget.EditText")).mapNotNull{it.text}
        assertTrue("Phone not prefilled: "+entries,entries.any{v->v.filter{it in "+0123456789"}=="+12025550147"})
        a(By.pkg(pkg).text(Pattern.compile("(?i)^save$")))
        assertEquals(calls,cfg.requests)
        mark("3 PASS contact editor prefilled with Save still available")
        // Do not click Save, even on the synthetic emulator.
    }
}
