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
class EmulatorProfileTest {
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
            listOf("Bunu not olarak saklar mısın: Market | Yoğurt ve çay", "Draft note","Yoğurt ve çay","Cancel"),
            listOf("Defterimdeki notu açarmısın: Testte bulunmayan başlık", "Zerage note","No Zerage note has this title.","Close"),
            listOf("Bana bir takvim kaydı taslağı yap: yarın 14:30 45 dakika | Dişçi", "Calendar draft","Dişçi","Cancel"),
            listOf("Göndermeden kısa mesaj taslağı oluştur: 2025550148 | Evdeyim.", "SMS draft","Evdeyim.","Cancel"),
            listOf("Küçük yazıyı okuyamıyorum, şunu büyük göster: 14.30 yazıyor.", "14.30 yazıyor.","Text size: 36 sp","Close"),
            listOf("Pilim kaç, boş yerim ne kadar, internet var mı?", "Phone status",null,"Close")
        )
        ctx.startActivity(Intent(ctx,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        val failures=mutableListOf<String>()
        for ((j,row) in cases.withIndex()) {
            val (goal,title,body,close)=row
            try {
                checkNotNull(node(edit)){"input"}.text=checkNotNull(goal)
                checkNotNull(node(By.desc("Start task").enabled(true))){"start"}.click()
                checkNotNull(node(text(checkNotNull(title)))){"title "+title}
                if(body!=null) checkNotNull(node(text(body))){"body "+body}
                else checkNotNull(node(By.pkg(ctx.packageName).textStartsWith("Battery:"))){"battery"}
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