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
class EmulatorLockNoticePrivacyTest {
    @Test fun opensNotificationPrivacyAndLeavesBothSettingsUnchanged(){
        val i=InstrumentationRegistry.getInstrumentation()
        assumeTrue(android.os.Build.HARDWARE.contains("ranchu") &&
            InstrumentationRegistry.getArguments().getString("study")=="orbit-profile-qa")
        val c=i.targetContext
        val cfg=SecureSettings(c)
        cfg.setupDone=true
        val calls=cfg.requests
        fun shell(s:String)=ParcelFileDescriptor.AutoCloseInputStream(i.uiAutomation.executeShellCommand(s)).bufferedReader().use{it.readText().trim()}
        fun state()=listOf(shell("settings get secure lock_screen_show_notifications"),
            shell("settings get secure lock_screen_allow_private_notifications"))
        val before=state()
        val d=UiDevice.getInstance(i)
        Configurator.getInstance().waitForIdleTimeout=550
        fun t(s:String)=By.pkg(c.packageName).text(s)
        fun a(s:BySelector)=checkNotNull(d.wait(Until.findObject(s),11000)){"Missing "+s+" in "+d.currentPackageName}
        val field=By.pkg(c.packageName).clazz("android.widget.EditText")
        fun submit(text:String){
            a(field).text=text
            a(By.desc("Start task").enabled(true)).click()
            a(t("Lock screen notifications"))
        }
        fun mark(s:String){i.sendStatus(2,Bundle().apply{putString("profileCase",s)})}
        c.startActivity(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        submit("Telefon kilitliyken mesaj içeriği görünmesin")
        a(By.pkg(c.packageName).textContains("To show notifications without details"))
        a(t("Cancel")).click()
        a(field)
        mark("1 PASS content hint and cancellation")
        for((idx,pair) in listOf("Telefon kilitliyken mesaj içeriği görünmesin" to "To show notifications without details",
            "Kilit ekranında hiç bildirim görünmesin" to "option to hide notifications").withIndex()){
            submit(pair.first)
            a(By.pkg(c.packageName).textContains(pair.second))
            a(t("Open settings")).click()
            a(By.pkg("com.android.settings").text(java.util.regex.Pattern.compile("(?i).*(?:lock screen|sensitive|notifications).*")))
            val top=shell("dumpsys activity activities").lineSequence().firstOrNull{it.contains("topResumedActivity")}?: ""
            assertTrue("Unexpected Settings destination: "+top,top.contains("LockScreenNotificationsSettingsActivity") ||
                top.contains("ConfigureNotificationSettingsActivity"))
            assertEquals(before,state())
            d.pressBack()
            a(field)
            mark("${idx+2} PASS correct Android notification settings, unchanged")
        }
        assertEquals(calls,cfg.requests)
    }
}
