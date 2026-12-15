package com.universal.agent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import android.app.UiAutomation
import android.content.Intent
import android.os.Bundle
import com.universal.agent.core.*
import com.universal.agent.ui.TaskRouting
import com.universal.agent.storage.SecureSettings
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LargePrintRedMagicTest {
    private val cases=listOf(
            "Büyük yazıyla göster: Saat 10.30’da buluşalım." to "Saat 10.30’da buluşalım.",
            "Bu metni büyük göster: İĞDE ve ılık çay" to "İĞDE ve ılık çay",
            "Büyük puntoda göster: 12/A\nİkinci kat" to "12/A\nİkinci kat",
            "Okuma görünümü: Market: süt, ekmek" to "Market: süt, ekmek",
            "Lütfen sunu buyuk goster: Bir, iki, üç." to "Bir, iki, üç.",
            "Bunu büyük göster: Wi-Fi kapat ve sonucu sesli oku." to "Wi-Fi kapat ve sonucu sesli oku."
    )

    @Test fun checksLocalReadViewModelOnAndroid(){
        val i=InstrumentationRegistry.getInstrumentation()
        assumeTrue(android.os.Build.MODEL=="NX799J" && InstrumentationRegistry.getArguments().getString("study")=="owned-large-print")
        cases.forEachIndexed{idx,(goal,expected)->
            val pass=LargePrintCommand.parse(goal)==expected && !RemotePlan.eligible(goal) &&
                TaskRouting.choose(goal,true,true,true,true)==TaskRouting.Route.LARGE_PRINT
            i.sendStatus(2,Bundle().apply{putString("readCase",(idx+1).toString()+" pass="+pass)})
            assertTrue(goal,pass)
        }
        assertEquals(listOf(28,36,48,60),ReadingScale.entries.map{it.sp})
    }

    @Test fun verifiesVisibleTextAndSizingWhenUnlocked(){
        val i=InstrumentationRegistry.getInstrumentation()
        val ctx=i.targetContext
        assumeTrue(android.os.Build.MODEL=="NX799J" && InstrumentationRegistry.getArguments().getString("study")=="owned-large-print")
        assumeTrue(!ctx.getSystemService(android.app.KeyguardManager::class.java).isDeviceLocked)
        Configurator.getInstance().uiAutomationFlags=UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES
        Configurator.getInstance().waitForIdleTimeout=450L
        val device=UiDevice.getInstance(i)
        val initialFont=ctx.resources.configuration.fontScale
        val cfg=SecureSettings(ctx)
        val calls=cfg.requests
        val input=By.pkg(ctx.packageName).clazz("android.widget.EditText").enabled(true)
        fun text(s:String)=By.pkg(ctx.packageName).text(s)
        ctx.startActivity(Intent(ctx,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        val (goal,expected)=cases.first()
        val edit=checkNotNull(device.wait(Until.findObject(input),6000))
        check(edit.text.isNullOrEmpty() || edit.text==goal){"Unrelated draft preserved"}
        edit.text=goal
        checkNotNull(device.wait(Until.findObject(By.desc("Görevi başlat").enabled(true)),4500)).click()
        assertTrue(device.wait(Until.hasObject(text(expected)),4500))
        checkNotNull(device.findObject(text("Büyüt"))).click()
        assertTrue(device.wait(Until.hasObject(text("Bu görünüm: 48 sp")),4500))
        checkNotNull(device.findObject(text("Küçült"))).click()
        assertTrue(device.wait(Until.hasObject(text("Bu görünüm: 36 sp")),4500))
        checkNotNull(device.findObject(text("Kapat"))).click()
        device.findObject(input)?.takeIf{it.text==goal}?.text=""
        assertEquals(initialFont,ctx.resources.configuration.fontScale)
        assertEquals(calls,cfg.requests)
    }
}
