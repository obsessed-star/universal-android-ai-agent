package com.universal.agent

import android.content.Intent
import android.os.Bundle
import android.os.ParcelFileDescriptor
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import com.universal.agent.storage.SecureSettings
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PhysicalBackupCheckTest {
    @Test fun routesBackupQuestionsWithoutStartingBackup(){
        val i=InstrumentationRegistry.getInstrumentation()
        assumeTrue(android.os.Build.MODEL == "NX799J" &&
            InstrumentationRegistry.getArguments().getString("study")=="orbit-own-redmagic")
        val c=i.targetContext
        val cfg=SecureSettings(c)
        check(cfg.setupDone) { "Complete Zerage setup first" }; Configurator.getInstance().uiAutomationFlags=android.app.UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES
        val calls=cfg.requests
        fun shell(s:String)=ParcelFileDescriptor.AutoCloseInputStream(i.uiAutomation.executeShellCommand(s)).bufferedReader().use{it.readText().trim()}
        val before=shell("settings get secure backup_enabled")
        val d=UiDevice.getInstance(i)
        Configurator.getInstance().waitForIdleTimeout=550
        fun t(s:String)=By.pkg(c.packageName).text(s)
        fun a(s:BySelector)=checkNotNull(d.wait(Until.findObject(s),12000)){"Missing "+s+" in "+d.currentPackageName}
        fun mark(s:String){i.sendStatus(2,Bundle().apply{putString("profileCase",s)})}
        val field=By.pkg(c.packageName).clazz("android.widget.EditText")
        fun submit(s:String){
            a(field).text=s
            a(By.desc("Görevi başlat").enabled(true)).click()
        }
        c.startActivity(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
        submit("Fotoğraflarım yedekleniyor mu?")
        a(t("Fotoğraf yedeği"))
        a(By.pkg(c.packageName).textContains("tek başına göstermez"))
        assertFalse(d.hasObject(t("Yedekleme ayarlarını aç")))
        a(t("Kapat")).click()
        mark("1 PASS photo backup is separate")
        submit("WhatsApp yedeğim var mı?")
        a(t("WhatsApp yedeği"))
        a(By.pkg(c.packageName).textContains("Sohbet yedeği"))
        assertFalse(d.hasObject(t("Yedekleme ayarlarını aç")))
        a(t("Kapat")).click()
        mark("2 PASS chat backup is separate")
        submit("Son yedek ne zaman alınmış?")
        a(t("Telefon yedeği"))
        a(By.pkg(c.packageName).textContains("doğrulayamaz"))
        a(t("Vazgeç")).click()
        a(field)
        mark("3 PASS last backup not invented, cancellation")
        submit("Telefonumun yedeği açık mı?")
        a(t("Yedekleme ayarlarını aç")).click()
        assertTrue(d.wait(Until.hasObject(By.pkg("com.android.settings")),10000))
        val history=shell("dumpsys activity activities")
        val resumed=history.lineSequence().firstOrNull{it.contains("topResumedActivity")}?: ""
        val inSystemBackup=resumed.contains("com.android.settings") &&
            (resumed.contains("UserBackupSettingsActivity") ||
                (resumed.contains("PrivacySettingsActivity") && history.contains("UserBackupSettingsActivity")))
        assertTrue("Expected system backup host: "+resumed,inSystemBackup)
        assertEquals(before,shell("settings get secure backup_enabled"))
        assertEquals(calls,cfg.requests)
        mark("4 PASS backup settings visible, state unchanged")
    }
}
