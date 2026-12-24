package com.universal.agent
import android.app.NotificationManager
import android.content.Intent
import android.media.AudioManager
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
class PhysicalRingerHelpTest {
    @Test fun showsActualRingSettingsAndChangesNothing(){
        val i=InstrumentationRegistry.getInstrumentation()
        val args=InstrumentationRegistry.getArguments()
        assumeTrue(android.os.Build.MODEL == "NX799J" && args.getString("study")=="orbit-own-redmagic")
        val priority=args.getString("priority")=="yes"
        val c=i.targetContext
        val a=c.getSystemService(AudioManager::class.java)
        val n=c.getSystemService(NotificationManager::class.java)
        fun state()=listOf(a.ringerMode,a.getStreamVolume(AudioManager.STREAM_RING),
            a.getStreamMaxVolume(AudioManager.STREAM_RING),n.currentInterruptionFilter)
        val before=state()
        assertEquals(if(priority)NotificationManager.INTERRUPTION_FILTER_PRIORITY else NotificationManager.INTERRUPTION_FILTER_ALL,before[3])
        val mode=when(before[0]){
            AudioManager.RINGER_MODE_SILENT -> "Sessiz"
            AudioManager.RINGER_MODE_VIBRATE -> "Titreşim"
            else -> "Sesli"
        }
        val texts=listOf("Telefon neden çalmıyor?","Zil modu: "+mode,"Zil sesi: ${before[1]} / ${before[2]}",
            "Rahatsız Etmeyin: "+if(priority)"Açık, yalnızca öncelikliler" else "Kapalı")
        val cfg=SecureSettings(c)
        check(cfg.setupDone) { "Complete Zerage setup first" }; Configurator.getInstance().uiAutomationFlags=android.app.UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES
        val calls=cfg.requests
        val d=UiDevice.getInstance(i)
        Configurator.getInstance().waitForIdleTimeout=500
        val edit=By.pkg(c.packageName).clazz("android.widget.EditText").enabled(true)
        fun t(s:String)=By.pkg(c.packageName).text(s)
        val cases=listOf("Telefon çalmıyor, neden?","Biri arayınca ses gelmiyor","Zil sesi neden duyulmuyor?","Biri arayinca telefon calmiyo")
        c.startActivity(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
        for((k,goal) in cases.withIndex()){
            checkNotNull(d.wait(Until.findObject(edit),11500)).text=goal
            checkNotNull(d.wait(Until.findObject(By.clazz("android.widget.EditText").text(goal)),3200))
            checkNotNull(d.wait(Until.findObject(By.desc("Görevi başlat").enabled(true)),5500)).click()
            for(line in texts)assertTrue(line,d.wait(Until.hasObject(t(line)),5500))
            checkNotNull(d.wait(Until.findObject(t("Kapat")),5000)).click()
            i.sendStatus(2,Bundle().apply{putString("profileCase","${k+1} PASS "+texts[3])})
        }
        assertEquals(before,state())
        assertEquals(calls,cfg.requests)
    }
}