package com.universal.agent
import android.app.Activity
import android.app.Instrumentation
import android.content.ClipboardManager
import android.content.Intent
import android.os.Bundle
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import com.universal.agent.storage.SecureSettings
import java.util.concurrent.atomic.AtomicReference
import java.util.regex.Pattern
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
@RunWith(AndroidJUnit4::class)
class EmulatorParcelTrackingTest {
    @Test fun previewsCopiesAndOnlyOpensFixedOfficialPageAfterConsent(){
        val i=InstrumentationRegistry.getInstrumentation()
        assumeTrue(android.os.Build.HARDWARE.contains("ranchu") &&
            InstrumentationRegistry.getArguments().getString("study")=="orbit-profile-qa")
        val c=i.targetContext
        val cfg=SecureSettings(c)
        cfg.setupDone=true
        val calls=cfg.requests
        val d=UiDevice.getInstance(i)
        Configurator.getInstance().waitForIdleTimeout=550
        val field=By.pkg(c.packageName).clazz("android.widget.EditText")
        val captured=AtomicReference<String?>()
        val intercept=object:Instrumentation.ActivityMonitor(){
            override fun onStartActivity(intent:Intent):Instrumentation.ActivityResult? {
                if(intent.action!=Intent.ACTION_VIEW||intent.data?.scheme!="https")return null
                captured.set(intent.dataString)
                return Instrumentation.ActivityResult(Activity.RESULT_CANCELED,null)
            }
        }
        fun x(s:BySelector)=checkNotNull(d.wait(Until.findObject(s),14000)){"Missing "+s+" in "+d.currentPackageName}
        fun t(s:String)=By.pkg(c.packageName).text(s)
        fun mark(s:String){i.sendStatus(2,Bundle().apply{putString("profileCase",s)})}
        fun launch(){c.startActivity(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))}
        fun submit(s:String){x(field).text=s;x(By.desc("Start task").enabled(true)).click();x(t("Track a package"))}
        i.addMonitor(intercept)
        try{
            launch()
            if(!d.wait(Until.hasObject(field),6500)){
                d.findObject(By.pkg("android").text(Pattern.compile("(?i)^wait$")))?.click()
                d.wakeUp();d.pressHome();launch()
            }
            submit("PTT kargo takip: https://example.org/12345678")
            x(By.pkg(c.packageName).textContains("Check the carrier and tracking code."))
            x(t("Close")).click()
            assertNull(captured.get())
            mark("1 PASS pasted URL not accepted as a tracking identifier")
            submit("Aras Kargo takip: 00123-456789")
            x(t("Aras Kargo"))
            x(t("Tracking code: 00123456789"))
            x(t("www.araskargo.com.tr"))
            x(t("Cancel")).click()
            assertNull(captured.get())
            mark("2 PASS exact preview and cancel before any external request")
            submit("Yurtiçi Kargo takip numarası: 001234567890")
            x(t("Copy code")).click()
            x(t("Code copied"))
            val clipboard=c.getSystemService(ClipboardManager::class.java)
            val copied=AtomicReference<String?>()
            i.runOnMainSync{copied.set(clipboard.primaryClip?.getItemAt(0)?.text?.toString())}
            assertEquals("001234567890",copied.get())
            assertNull(captured.get())
            x(t("Open official website")).click()
            i.waitForIdleSync()
            assertEquals("https://www.yurticikargo.com/tr/online-servisler/gonderi-sorgula",captured.get())
            assertFalse(captured.get()!!.contains("001234567890"))
            assertEquals(calls,cfg.requests)
            i.runOnMainSync{if(clipboard.primaryClip?.getItemAt(0)?.text?.toString()=="001234567890")clipboard.clearPrimaryClip()}
            mark("3 PASS code copied locally; official URL opened without the identifier")
        }finally{i.removeMonitor(intercept)}
    }
}