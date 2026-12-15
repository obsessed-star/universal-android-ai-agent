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
class SpokenResultRedMagicTest {
    @Test fun verifiesSpeechEndCallbackOrExplicitUnavailableState(){
        val i=InstrumentationRegistry.getInstrumentation()
        val ctx=i.targetContext
        assumeTrue(android.os.Build.MODEL=="NX799J" && InstrumentationRegistry.getArguments().getString("study")=="owned-spoken-result-study")
        check(!ctx.getSystemService(android.app.KeyguardManager::class.java).isDeviceLocked)
        Configurator.getInstance().uiAutomationFlags=UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES
        Configurator.getInstance().waitForIdleTimeout=450L
        val device=UiDevice.getInstance(i)
        val cfg=SecureSettings(ctx)
        val runs=TaskRunStore(ctx)
        val audio=ctx.getSystemService(AudioManager::class.java)
        val volume=audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        val cases=listOf(
            "2,5 litre kaç mililitre, cevabı sesli söyle." to "2500 mL",
            "Sonucu sesli oku: 1 inç kaç santimetre?" to "2,54 cm",
            "1 Ocak 2027 hangi gün? Sonra sonucu sesli oku." to "1 Ocak 2027 Cuma",
            "Hesapla ve sesli oku: 15/12/2026 ile 01/01/2027 arasında kaç gün var?" to "17 gün",
            "750 gram 120 TL ise kilosu kaç lira ve sonucu sesli oku" to "160,00 TL / kg",
            "100 TL 3 kişiye eşit böl; ardından sonucunu sesli söyle" to "1 kişi 33,34 TL, 2 kişi 33,33 TL"
        )
        val prompts=cases.map { it.first }
        val invalid="Wi-Fi aç ve sonucu sesli oku"
        val field=By.pkg(ctx.packageName).clazz("android.widget.EditText").enabled(true)
        fun label(value:String)=By.pkg(ctx.packageName).text(value)
        fun press(value:String)=checkNotNull(device.wait(Until.findObject(label(value)),4500)).click()
        fun enter(goal:String){
            val f=checkNotNull(device.wait(Until.findObject(field),5500))
            check(f.text.isNullOrEmpty() || f.text in prompts || f.text==invalid){"Unrelated draft preserved"}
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
        for((goal,result) in cases){
            enter(goal)
            assertTrue(device.wait(Until.hasObject(label(result)),4500))
            press("Sesli oku")
            var end:LocalSpeechPlayer.State?=null
            val finished=device.wait({ d ->
                end=ends.singleOrNull{d.hasObject(label(it.label))}
                end!=null
            },15000)
            assertEquals(true,finished)
            i.sendStatus(2,Bundle().apply{putString("speechCase",JSONObject().put("goal",goal)
                .put("state",end?.name).put("sameVolume",audio.getStreamVolume(AudioManager.STREAM_MUSIC)==volume).toString())})
            assertEquals(LocalSpeechPlayer.State.DONE,end)
            press("Kapat")
        }
        enter(invalid)
        assertTrue(device.wait(Until.hasObject(label("Sesli okunacak sonuç hesaplanamadı")),4500))
        press("Komutu düzenle")
        device.findObject(field)?.takeIf{it.text==invalid}?.text=""
        assertEquals(beforeCalls,cfg.requests)
        assertEquals(beforeRun,runs.recent().firstOrNull()?.optString("runId"))
        assertEquals(volume,audio.getStreamVolume(AudioManager.STREAM_MUSIC))
    }
}
