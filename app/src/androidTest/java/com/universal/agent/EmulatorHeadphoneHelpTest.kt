package com.universal.agent

import android.content.Intent
import android.media.AudioManager
import android.os.Bundle
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import com.universal.agent.core.HeadphoneHelp
import com.universal.agent.storage.SecureSettings
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EmulatorHeadphoneHelpTest{
    @Test fun displaysExpectedRouteAndVolumeWithoutChangingAudio(){
        val i=InstrumentationRegistry.getInstrumentation()
        assumeTrue(android.os.Build.HARDWARE.contains("ranchu") &&
            InstrumentationRegistry.getArguments().getString("study")=="orbit-profile-qa")
        val c=i.targetContext
        val cfg=SecureSettings(c)
        cfg.setupDone=true
        val calls=cfg.requests
        val am=c.getSystemService(AudioManager::class.java)
        val stream=AudioManager.STREAM_MUSIC
        val original=am.getStreamVolume(stream)
        fun volume(wanted:Int){
            am.setStreamVolume(stream,wanted,0)
            val end=SystemClock.elapsedRealtime()+4500
            while(am.getStreamVolume(stream)!=wanted && SystemClock.elapsedRealtime()<end)SystemClock.sleep(150)
            assertEquals(wanted,am.getStreamVolume(stream))
        }
        val d=UiDevice.getInstance(i)
        Configurator.getInstance().waitForIdleTimeout=550
        fun t(s:String)=By.pkg(c.packageName).text(s)
        fun a(s:BySelector)=checkNotNull(d.wait(Until.findObject(s),11500)){"Missing "+s+" in "+d.currentPackageName}
        val field=By.pkg(c.packageName).clazz("android.widget.EditText")
        try{
            c.startActivity(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            val positive=am.getStreamMaxVolume(stream).coerceAtMost(5)
            val cases=listOf(0 to "Kulaklığı taktım ama ses gelmiyor",positive to "Medya sesi nereye gidiyor?",
                positive to "Bluetooth kulaklık bağlı ama ses telefondan geliyor")
            for((k,pair) in cases.withIndex()){
                volume(pair.first)
                val expected=HeadphoneHelp.read(c)
                assertTrue(expected.route.contains("Telefon") || expected.route=="Unavailable")
                a(field).text=pair.second
                a(By.desc("Start task").enabled(true)).click()
                a(t("Headphones and media volume"))
                a(t("Outputs reported by Android: "+expected.outputs))
                a(t("Expected output for new media: "+expected.route))
                a(t("Medya sesi: "+expected.volume))
                a(t(expected.advice))
                a(t("Close")).click()
                assertEquals(pair.first,am.getStreamVolume(stream))
                i.sendStatus(2,Bundle().apply{putString("profileCase","${k+1} PASS volume and route displayed with no changes")})
            }
            assertEquals(calls,cfg.requests)
        }finally{volume(original)}
    }
}
