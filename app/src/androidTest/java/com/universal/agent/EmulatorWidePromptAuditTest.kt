package com.universal.agent

import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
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
class EmulatorWidePromptAuditTest {
    private data class Probe(val id:String,val prompt:String,val visible:String,val close:String)
    @Test fun differentPhrasesReachExpectedScreensWithoutAcceptingChanges(){
        val i=InstrumentationRegistry.getInstrumentation()
        assumeTrue(android.os.Build.HARDWARE.contains("ranchu") &&
            InstrumentationRegistry.getArguments().getString("study")=="orbit-profile-qa")
        val c=i.targetContext
        val cfg=SecureSettings(c);cfg.setupDone=true
        val calls=cfg.requests
        val device=UiDevice.getInstance(i)
        Configurator.getInstance().waitForIdleTimeout=450
        val field=By.pkg(c.packageName).clazz("android.widget.EditText")
        fun find(sel:BySelector)=checkNotNull(device.wait(Until.findObject(sel),8500)) {
            "Missing "+sel+"; visible="+device.findObjects(By.text(Pattern.compile(".+"))).mapNotNull{it.text}.joinToString(" / ")
        }
        fun tap(sel:BySelector){
            repeat(4){try{find(sel).click();return}catch(_:StaleObjectException){SystemClock.sleep(200)}}
            error("UI node changed "+sel)
        }
        fun enter(){c.startActivity(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))}
        enter()
        if(!device.wait(Until.hasObject(field),6500)){
            device.findObject(By.pkg("android").text(Pattern.compile("(?i)^wait$")))?.click()
            device.wakeUp();device.pressHome();enter()
        }
        val probes=listOf(
            Probe("LOWER","Küçük harfle yaz: İSTANBUL IŞIK","istanbul ışık","Close"),
            Probe("WORDS","Bu metinde kaç kelime var: bugün iki kitap aldım","Word count: 4","Close"),
            Probe("SHIFT","Mesai hesabı: 18.00 ile ertesi gün 02.00, 30 dk mola","Net time: 7 hr 30 min","Close"),
            Probe("PDF","PDF'nin 3 ve 1. sayfasını ayır","Extract PDF pages","Cancel"),
            Probe("TIMER","Çay için yedi dakika tut","Start timer","Cancel"),
            Probe("QR","Bu yazıyı karekoda çevirir misin: Bugün saat 4.30","Bugün saat 4.30","Close"),
            Probe("CARGO","PTT kargom nerede: RR 000012345 TR","Tracking code: RR000012345TR","Cancel"),
            Probe("PHOTO","Bu iki resmi kırpmadan yan yana getirir misin?","Side by side","Cancel")
        )
        val fail=mutableListOf<String>()
        for(probe in probes){
            try{
                find(field).text=probe.prompt
                tap(By.desc("Start task").enabled(true))
                find(By.pkg(c.packageName).textContains(probe.visible))
                assertEquals(c.packageName,device.currentPackageName)
                tap(By.pkg(c.packageName).text(probe.close))
                i.sendStatus(2,Bundle().apply{putString("profileCase",probe.id+" PASS")})
            }catch(err:Exception){
                fail+=probe.id+": "+err.message
                if(device.currentPackageName==c.packageName&&!device.hasObject(field))device.pressBack()
                if(!device.wait(Until.hasObject(field),1500))enter()
            }
        }
        assertEquals(calls,cfg.requests)
        assertTrue(fail.joinToString("\n"),fail.isEmpty())
    }
}