package com.universal.agent
import android.app.UiAutomation
import android.content.Intent
import android.media.AudioManager
import android.os.Bundle
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import com.universal.agent.core.LocalSpeechPlayer
import com.universal.agent.storage.SecureSettings
import com.universal.agent.storage.TaskRunStore
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LocalSpeechRedMagicTest {
    @Test fun verifiesSpeechEndCallbackOrExplicitUnavailableState(){
        val i=InstrumentationRegistry.getInstrumentation()
        val ctx=i.targetContext
        assumeTrue(android.os.Build.MODEL=="NX799J" && InstrumentationRegistry.getArguments().getString("study")=="owned-speech-study")
        check(!ctx.getSystemService(android.app.KeyguardManager::class.java).isDeviceLocked)
        Configurator.getInstance().uiAutomationFlags=UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES
        Configurator.getInstance().waitForIdleTimeout=450L
        val device=UiDevice.getInstance(i)
        val cfg=SecureSettings(ctx)
        val runs=TaskRunStore(ctx)
        val audio=ctx.getSystemService(AudioManager::class.java)
        val volume=audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        val prompts=listOf("Sesli oku: Merhaba Dünya.", "Bu metni sesli okur musun: Bugün hava güzel.", "Yazdigimi sesli oku: Yarın görüşürüz.", "Lütfen şunu sesli oku: Bir, iki, üç.", "Sesli okur musun: İyi geceler.")
        val field=By.pkg(ctx.packageName).clazz("android.widget.EditText").enabled(true)
        fun label(value:String)=By.pkg(ctx.packageName).text(value)
        fun press(value:String)=checkNotNull(device.wait(Until.findObject(label(value)),4500)).click()
        fun enter(goal:String){
            val f=checkNotNull(device.wait(Until.findObject(field),5500))
            check(f.text.isNullOrEmpty() || f.text in prompts || f.text=="Sesli oku:"){"Unrelated draft preserved"}
            f.text=goal
            checkNotNull(device.wait(Until.findObject(By.desc("Görevi başlat").enabled(true)),4500)).click()
        }
        ctx.startActivity(Intent(ctx,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        val beforeCalls=cfg.requests
        val beforeRun=runs.recent().firstOrNull()?.optString("runId")
        enter(prompts.first())
        press("Vazgeç")
        assertFalse(device.hasObject(label("Sesli okuma")))
        val ends=LocalSpeechPlayer.State.entries.filter{it in setOf(LocalSpeechPlayer.State.DONE,
            LocalSpeechPlayer.State.NO_VOICE, LocalSpeechPlayer.State.ERROR)}
        for(goal in prompts){
            enter(goal)
            press("Sesli oku")
            var end:LocalSpeechPlayer.State?=null
            val finished=device.wait({ d ->
                end=ends.singleOrNull{d.hasObject(label(it.label))}
                end!=null
            },15000)
            assertEquals(true,finished)
            i.sendStatus(2,Bundle().apply{putString("speechCase",JSONObject().put("goal",goal)
                .put("state",end?.name).put("sameVolume",audio.getStreamVolume(AudioManager.STREAM_MUSIC)==volume).toString())})
            assertNotEquals(LocalSpeechPlayer.State.ERROR,end)
            press("Kapat")
        }
        enter("Sesli oku:")
        assertTrue(device.wait(Until.hasObject(label("Okunacak metin eksik")),4500))
        press("Komutu düzenle")
        device.findObject(field)?.takeIf{it.text=="Sesli oku:"}?.text=""
        assertEquals(beforeCalls,cfg.requests)
        assertEquals(beforeRun,runs.recent().firstOrNull()?.optString("runId"))
        assertEquals(volume,audio.getStreamVolume(AudioManager.STREAM_MUSIC))
    }
}
