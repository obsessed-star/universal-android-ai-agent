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
class PhysicalAppNotificationHelpTest {
    @Test fun opensTargetOnlyAndRetainsOrbitForUnknownOrCancelled(){
        val i=InstrumentationRegistry.getInstrumentation()
        assumeTrue(android.os.Build.MODEL == "NX799J" &&
            InstrumentationRegistry.getArguments().getString("study")=="orbit-own-redmagic")
        val c=i.targetContext
        val cfg=SecureSettings(c)
        check(cfg.setupDone) { "Complete Zerage setup first" }; Configurator.getInstance().uiAutomationFlags=android.app.UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES
        val calls=cfg.requests
        val d=UiDevice.getInstance(i)
        Configurator.getInstance().waitForIdleTimeout=550
        fun t(s:String)=By.pkg(c.packageName).text(s)
        fun await(selector:BySelector)=checkNotNull(d.wait(Until.findObject(selector),11000)){"Missing selector: "+selector}
        fun submit(s:String){
            await(By.pkg(c.packageName).clazz("android.widget.EditText").enabled(true)).text=s
            await(By.desc("Görevi başlat").enabled(true)).click()
        }
        fun mark(n:String){i.sendStatus(2,Bundle().apply{putString("profileCase",n)})}
        c.startActivity(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
        submit("Zerage'ten bildirim gelmiyor")
        await(t("Zerage bildirim ayarları"))
        await(By.pkg(c.packageName).textContains("bildirim kategorisine"))
        await(t("Vazgeç")).click()
        assertTrue(d.wait(Until.hasObject(By.pkg(c.packageName).clazz("android.widget.EditText")),5000))
        mark("1 PASS cancelled without Settings")
        submit("Olmayan Uygulama bildirim gelmiyo")
        await(By.pkg(c.packageName).textContains("uygulama bulunamadı"))
        await(t("Tamam")).click()
        mark("2 PASS unknown app stays in Zerage")
        for((k,pair) in listOf("Zerage bildirim ayarını aç" to "Zerage").withIndex()){
            val (prompt,label)=pair
            submit(prompt)
            await(t(label+" bildirim ayarları"))
            await(t("Ayarları aç")).click()
            try{
                await(By.pkg("com.android.settings").textContains(label))
            }catch(e:IllegalStateException){ throw IllegalStateException("Expected app label in system notification settings",e) }
            await(By.pkg("com.android.settings").text(java.util.regex.Pattern.compile(".*(?:notifications|bildirim).*",java.util.regex.Pattern.CASE_INSENSITIVE)))
            mark("${k+3} PASS Android notification settings for "+label)
            d.pressBack()
            await(By.pkg(c.packageName).clazz("android.widget.EditText"))
        }
        assertEquals(calls,cfg.requests)
    }
}
