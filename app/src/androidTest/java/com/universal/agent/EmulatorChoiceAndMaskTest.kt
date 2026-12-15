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
class EmulatorChoiceAndMaskTest {
    @Test fun previewsAndLocalCommands() {
        val i=InstrumentationRegistry.getInstrumentation()
        assumeTrue(android.os.Build.HARDWARE.contains("ranchu") &&
            InstrumentationRegistry.getArguments().getString("study")=="orbit-profile-qa")
        val ctx=i.targetContext
        val cfg=SecureSettings(ctx)
        cfg.setupDone=true
        val requests=cfg.requests
        Configurator.getInstance().waitForIdleTimeout=400
        val d=UiDevice.getInstance(i)
        val edit=By.pkg(ctx.packageName).clazz("android.widget.EditText").enabled(true)
        fun text(s:String)=By.pkg(ctx.packageName).text(s)
        fun node(sel:BySelector)=d.wait(Until.findObject(sel),6500)
        val cases=listOf(
            listOf("Şu isimlerden birini kurayla seç: Ece, Can", "Rastgele seçim sonucu","^Seçilen: ","Kapat"),
            listOf("Listeyi eşit takımlara böl: 2 | Ece, Can, Ada, Deniz", "Rastgele seçim sonucu","^Takım 1: ","Kapat"),
            listOf("Bana bu aralıktan rastgele bir sayı söyle: -3 ile -3", "Rastgele seçim sonucu","Seçilen sayı: -3","Kapat"),
            listOf("Bu yazıdaki telefon ve e-postaları gizler misin: qa@example.org / 05001234567", "Metin maskeleme","[E-POSTA] / [TELEFON]","Kapat"),
            listOf("Şu yazıyı paylaşmadan önce kişisel bilgileri gizle: Test: qa@example.org", "Metin maskeleme","Test: [E-POSTA]","Kapat"),
            listOf("Yazıdaki kişisel bilgileri kapat: Başlık: Çay. qa@example.org", "Metin maskeleme","Başlık: Çay. [E-POSTA]","Kapat")
        )
        ctx.startActivity(Intent(ctx,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        val failures=mutableListOf<String>()
        for ((j,row) in cases.withIndex()) {
            val (goal,title,body,close)=row
            try {
                checkNotNull(node(edit)){"input"}.text=checkNotNull(goal)
                checkNotNull(node(By.desc("Görevi başlat").enabled(true))){"start"}.click()
                checkNotNull(node(text(checkNotNull(title)))){"title "+title}
                checkNotNull(node(if(body.startsWith("^")) By.pkg(ctx.packageName).textStartsWith(body.drop(1)) else text(body))){"body "+body}
                checkNotNull(node(text(checkNotNull(close)))){"close"}.click()
                i.sendStatus(2,Bundle().apply{putString("profileCase","${j+1} PASS")})
            } catch(e:Exception) {
                failures.add("${j+1}: ${e.message}")
                i.sendStatus(2,Bundle().apply{putString("profileCase","${j+1} FAIL ${e.message}")})
                d.pressBack()
            }
        }
        assertEquals(requests,cfg.requests)
        assertTrue(failures.joinToString("\n"),failures.isEmpty())
    }
}