package com.universal.agent

import android.content.Intent
import android.provider.Settings
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import com.universal.agent.storage.SecureSettings
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EmulatorReadingMaskAndPrivacyTest {
    private val i get()=InstrumentationRegistry.getInstrumentation()
    private val c get()=i.targetContext
    private val d get()=UiDevice.getInstance(i)
    private val cfg get()=SecureSettings(c)
    private fun text(s:String)=By.pkg(c.packageName).text(s)
    private fun waitFor(s:BySelector)=checkNotNull(d.wait(Until.findObject(s),11000)){"Missing "+s+" in "+d.currentPackageName}
    private fun submit(s:String) {
        cfg.setupDone=true
        Configurator.getInstance().waitForIdleTimeout=500
        c.startActivity(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
        waitFor(By.pkg(c.packageName).clazz("android.widget.EditText").enabled(true)).text=s
        waitFor(By.desc("Start task").enabled(true)).click()
    }
    @Test fun largePrintChangesOnlyOrbitReadingView() {
        val font=c.resources.configuration.fontScale
        val calls=cfg.requests
        submit("Show this in large print: Entrance B: Second floor")
        waitFor(text("Entrance B: Second floor"))
        waitFor(text("Larger")).click()
        waitFor(text("Text size: 48 sp"))
        waitFor(text("Close")).click()
        assertEquals(font,c.resources.configuration.fontScale)
        assertEquals(calls,cfg.requests)
    }
    @Test fun displaysMaskedResultWithoutCopyingOrSending() {
        val calls=cfg.requests
        submit("Mask my contact details: Ada; test@example.com; +1 (202) 555-0147")
        waitFor(text("Mask personal information"))
        waitFor(text("Ada; [EMAIL]; [PHONE]"))
        waitFor(text("Close")).click()
        assertEquals(calls,cfg.requests)
    }
    @Test fun showsPreviewSpecificGuidanceWithoutChangingPrivacy() {
        fun state()=listOf("lock_screen_show_notifications","lock_screen_allow_private_notifications").map {
            Settings.Secure.getString(c.contentResolver,it)
        }
        val before=state()
        val calls=cfg.requests
        submit("Hide message previews on my lock screen")
        waitFor(By.pkg(c.packageName).textContains("check the Sensitive notifications setting"))
        assertEquals(before,state())
        assertEquals(calls,cfg.requests)
        d.pressBack()
    }
}
