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
class EmulatorAppNotificationHelpTest {
    @Test fun opensTargetOnlyAndRetainsOrbitForUnknownOrCancelled(){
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
        fun await(selector:BySelector)=checkNotNull(d.wait(Until.findObject(selector),11000)){"Missing selector: "+selector}
        fun submit(s:String){
            await(By.pkg(c.packageName).clazz("android.widget.EditText").enabled(true)).text=s
            await(By.desc("Start task").enabled(true)).click()
        }
        fun mark(n:String){i.sendStatus(2,Bundle().apply{putString("profileCase",n)})}
        c.startActivity(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        submit("Zerage'ten bildirim gelmiyor")
        await(t("Notifications for Zerage"))
        await(By.pkg(c.packageName).textContains("bildirim kategorisine"))
        await(t("Cancel")).click()
        assertTrue(d.wait(Until.hasObject(By.pkg(c.packageName).clazz("android.widget.EditText")),5000))
        mark("1 PASS cancelled without Settings")
        submit("Olmayan Uygulama bildirim gelmiyo")
        await(By.pkg(c.packageName).textContains("No matching app was found"))
        await(t("OK")).click()
        mark("2 PASS unknown app stays in Zerage")
        for((k,pair) in listOf("Zerage bildirim ayarını aç" to "Zerage","Clock uygulamasından bildirmler gelmiyor" to "Clock").withIndex()){
            val (prompt,label)=pair
            submit(prompt)
            await(t("Notifications for "+label))
            await(t("Open settings")).click()
            try{
                await(By.pkg("com.android.settings").textContains(label))
            }catch(e:IllegalStateException){
                val dump=java.io.ByteArrayOutputStream()
                d.dumpWindowHierarchy(dump)
                throw IllegalStateException("Foreground: "+d.currentPackageName+" "+dump.toString("UTF-8").lineSequence().filter { it.contains("package=\"com.android.settings\"") }.mapNotNull { Regex("""text="([^"]+)"""").find(it)?.groupValues?.get(1) }.joinToString(),e)
            }
            await(By.pkg("com.android.settings").text(java.util.regex.Pattern.compile(".*notifications.*",java.util.regex.Pattern.CASE_INSENSITIVE)))
            mark("${k+3} PASS Android notification settings for "+label)
            d.pressBack()
            await(By.pkg(c.packageName).clazz("android.widget.EditText"))
        }
        assertEquals(calls,cfg.requests)
    }
}
