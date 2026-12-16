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
            listOf("Şu isimlerden birini kurayla seç: Ece, Can", "Random selection","^Selected: ","Close"),
            listOf("Listeyi eşit takımlara böl: 2 | Ece, Can, Ada, Deniz", "Random selection","^Team 1: ","Close"),
            listOf("Bana bu aralıktan rastgele bir sayı söyle: -3 ile -3", "Random selection","Selected number: -3","Close"),
            listOf("Bu yazıdaki telefon ve e-postaları gizler misin: qa@example.org / 05001234567", "Mask personal information","[E-POSTA] / [TELEFON]","Close"),
            listOf("Şu yazıyı paylaşmadan önce kişisel bilgileri gizle: Test: qa@example.org", "Mask personal information","Test: [E-POSTA]","Close"),
            listOf("Yazıdaki kişisel bilgileri kapat: Başlık: Çay. qa@example.org", "Mask personal information","Başlık: Çay. [EMAIL]","Close")
        )
        ctx.startActivity(Intent(ctx,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        val failures=mutableListOf<String>()
        for ((j,row) in cases.withIndex()) {
            val (goal,title,body,close)=row
            try {
                checkNotNull(node(edit)){"input"}.text=checkNotNull(goal)
                checkNotNull(node(By.desc("Start task").enabled(true))){"start"}.click()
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