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
class EmulatorRingerHelpTest {
    @Test fun showsActualRingSettingsAndChangesNothing(){
        val i=InstrumentationRegistry.getInstrumentation()
        val args=InstrumentationRegistry.getArguments()
        assumeTrue(android.os.Build.HARDWARE.contains("ranchu") && args.getString("study")=="orbit-profile-qa")
        val priority=args.getString("priority")=="yes"
        val c=i.targetContext
        val a=c.getSystemService(AudioManager::class.java)
        val n=c.getSystemService(NotificationManager::class.java)
        fun state()=listOf(a.ringerMode,a.getStreamVolume(AudioManager.STREAM_RING),
            a.getStreamMaxVolume(AudioManager.STREAM_RING),n.currentInterruptionFilter)
        val before=state()
        assertEquals(if(priority)NotificationManager.INTERRUPTION_FILTER_PRIORITY else NotificationManager.INTERRUPTION_FILTER_ALL,before[3])
        val mode=when(before[0]){
            AudioManager.RINGER_MODE_SILENT -> "Silent"
            AudioManager.RINGER_MODE_VIBRATE -> "Vibrate"
            else -> "Sound"
        }
        val texts=listOf("Why isn’t my phone ringing?","Ringer mode: "+mode,"Ring volume: ${before[1]} / ${before[2]}",
            "Do Not Disturb: "+if(priority)"On, priority only" else "Off")
        val cfg=SecureSettings(c)
        cfg.setupDone=true
        val calls=cfg.requests
        val d=UiDevice.getInstance(i)
        Configurator.getInstance().waitForIdleTimeout=500
        val edit=By.pkg(c.packageName).clazz("android.widget.EditText").enabled(true)
        fun t(s:String)=By.pkg(c.packageName).text(s)
        val cases=listOf("Telefon çalmıyor, neden?","Biri arayınca ses gelmiyor","Zil sesi neden duyulmuyor?","Biri arayinca telefon calmiyo")
        c.startActivity(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        for((k,goal) in cases.withIndex()){
            checkNotNull(d.wait(Until.findObject(edit),11500)).text=goal
            checkNotNull(d.wait(Until.findObject(By.desc("Start task").enabled(true)),5500)).click()
            for(line in texts)assertTrue(line,d.wait(Until.hasObject(t(line)),5500))
            checkNotNull(d.wait(Until.findObject(t("Close")),5000)).click()
            i.sendStatus(2,Bundle().apply{putString("profileCase","${k+1} PASS "+texts[3])})
        }
        assertEquals(before,state())
        assertEquals(calls,cfg.requests)
    }
}