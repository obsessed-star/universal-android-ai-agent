package com.universal.agent

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import com.universal.agent.storage.SecureSettings
import java.util.regex.Pattern
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PhysicalCurrentKeyboardTest {
    @Test fun matchesCurrentSystemKeyboardAndDoesNotChangeIt(){
        val i=InstrumentationRegistry.getInstrumentation()
        assumeTrue(android.os.Build.MODEL == "NX799J" &&
            InstrumentationRegistry.getArguments().getString("study")=="orbit-own-redmagic")
        val c=i.targetContext
        val cfg=SecureSettings(c)
        check(cfg.setupDone) { "Complete Zerage setup first" }; Configurator.getInstance().uiAutomationFlags=android.app.UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES
        val calls=cfg.requests
        val imm=checkNotNull(c.getSystemService(InputMethodManager::class.java))
        val id=checkNotNull(Settings.Secure.getString(c.contentResolver,Settings.Secure.DEFAULT_INPUT_METHOD))
        val selected=checkNotNull(imm.currentInputMethodInfo)
        val label=selected.loadLabel(c.packageManager).toString()
        assertEquals(id,selected.id)
        assertTrue(label.isNotBlank())
        val d=UiDevice.getInstance(i)
        Configurator.getInstance().waitForIdleTimeout=550
        val field=By.pkg(c.packageName).clazz("android.widget.EditText")
        fun node(s:BySelector)=checkNotNull(d.wait(Until.findObject(s),14000)){"Missing "+s+" in "+d.currentPackageName}
        fun t(s:String)=By.pkg(c.packageName).text(s)
        fun mark(s:String){i.sendStatus(2,Bundle().apply{putString("profileCase",s)})}
        fun launch(){c.startActivity(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))}
        launch()
        if(!d.wait(Until.hasObject(field),6500)){
            d.findObject(By.pkg("android").text(Pattern.compile("(?i)^wait$")))?.click()
            d.wakeUp();d.pressHome();launch()
        }
        for((k,phrase) in listOf("Şu an hangi klavye seçili?","Hangi klvaye açık?").withIndex()){
            node(field).text=phrase
            node(By.desc("Görevi başlat").enabled(true)).click()
            node(t("Seçili ekran klavyesi"))
            node(t("Şu an seçili: "+label))
            node(t("Klavye değiştirilmedi. Yazdıkların okunmadı."))
            node(t("Kapat")).click()
            mark((k+1).toString()+" PASS actual selected keyboard for input variant")
        }
        assertEquals(c.packageName,d.currentPackageName)
        assertEquals(id,Settings.Secure.getString(c.contentResolver,Settings.Secure.DEFAULT_INPUT_METHOD))
        assertEquals(calls,cfg.requests)
        mark("3 PASS selection unchanged and no remote request")
    }
}