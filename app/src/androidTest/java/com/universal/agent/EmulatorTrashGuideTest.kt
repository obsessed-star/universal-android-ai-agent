package com.universal.agent
import android.content.Intent
import android.os.Bundle
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import com.universal.agent.core.TrashGuide
import com.universal.agent.storage.SecureSettings
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EmulatorTrashGuideTest {
    @Test fun offersCorrectPathAndDoesNotSwitchAppsIfUnavailable(){
        val i=InstrumentationRegistry.getInstrumentation()
        assumeTrue(android.os.Build.HARDWARE.contains("ranchu") &&
            InstrumentationRegistry.getArguments().getString("study")=="orbit-profile-qa")
        val c=i.targetContext
        val cfg=SecureSettings(c)
        cfg.setupDone=true
        val calls=cfg.requests
        val d=UiDevice.getInstance(i)
        Configurator.getInstance().waitForIdleTimeout=550
        fun t(s:String)=By.pkg(c.packageName).text(s)
        fun a(s:BySelector)=checkNotNull(d.wait(Until.findObject(s),11000)){"Missing "+s+" in "+d.currentPackageName}
        val field=By.pkg(c.packageName).clazz("android.widget.EditText")
        fun submit(s:String){
            a(field).text=s
            a(By.desc("Görevi başlat").enabled(true)).click()
            a(t("Silinen fotoğrafı bul"))
        }
        val cases=listOf(
            "Sildiğim fotoğrafı nereden bulurum?" to null,
            "Google Fotoğraflar’da çöp kutusu nerede?" to TrashGuide.Source.PHOTOS,
            "Samsung Galeri’de son silinenleri göster" to TrashGuide.Source.SAMSUNG,
            "Files by Google’da çöp kutusunu aç" to TrashGuide.Source.FILES
        )
        c.startActivity(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        for((index,pair) in cases.withIndex()){
            submit(pair.first)
            val expected=pair.second?.let{listOf(it)} ?: TrashGuide.Source.entries
            for(s in expected)a(t("${s.app}: ${s.path}"))
            for(s in TrashGuide.Source.entries.filterNot{it in expected})assertFalse(d.hasObject(t("${s.app}: ${s.path}")))
            if(pair.second!=null && TrashGuide.launchIntent(c.packageManager,pair.second!!)==null){
                assertFalse(d.hasObject(t("${pair.second!!.app} uygulamasını aç")))
                a(By.pkg(c.packageName).textContains("Bu uygulama cihazda açılamıyor"))
            }
            assertEquals(c.packageName,d.currentPackageName)
            a(t("Kapat")).click()
            i.sendStatus(2,Bundle().apply{putString("profileCase","${index+1} PASS correct guide, nothing opened or restored")})
        }
        assertEquals(calls,cfg.requests)
    }
}
