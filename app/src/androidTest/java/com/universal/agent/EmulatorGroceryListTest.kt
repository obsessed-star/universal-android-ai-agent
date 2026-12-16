package com.universal.agent

import android.content.Intent
import android.os.Bundle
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
class EmulatorGroceryListTest {
    @Test fun addAndCheckOrVerifyDiskAfterForceStop() {
        val i=InstrumentationRegistry.getInstrumentation()
        val args=InstrumentationRegistry.getArguments()
        assumeTrue(android.os.Build.HARDWARE.contains("ranchu") && args.getString("study")=="orbit-profile-qa")
        val c=i.targetContext
        val cfg=SecureSettings(c)
        cfg.setupDone=true
        val calls=cfg.requests
        val d=UiDevice.getInstance(i)
        Configurator.getInstance().waitForIdleTimeout=550
        val field=By.pkg(c.packageName).clazz("android.widget.EditText")
        fun x(s:BySelector)=checkNotNull(d.wait(Until.findObject(s),14000)){"Missing "+s+" in "+d.currentPackageName}
        fun t(s:String)=By.pkg(c.packageName).text(s)
        fun mark(s:String){i.sendStatus(2,Bundle().apply{putString("profileCase",s)})}
        fun launch(){c.startActivity(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))}
        fun run(s:String){x(field).text=s;x(By.desc("Start task").enabled(true)).click();x(t("My shopping list"))}
        launch()
        if(!d.wait(Until.hasObject(field),6500)){
            d.findObject(By.pkg("android").text(Pattern.compile("(?i)^wait$")))?.click()
            d.wakeUp();d.pressHome();launch()
        }
        if(args.getString("groceryPhase")=="reopen"){
            run("Marketten ne alacağım?")
            x(t("süt"));x(t("ekmek"));x(t("Items left: 1"))
            assertEquals(1,d.findObjects(By.pkg(c.packageName).checkable(true).checked(true)).size)
            assertEquals(calls,cfg.requests)
            mark("3 PASS checked state survived force-stop and new process")
        }else{
            run("Alışveriş listeme süt ve ekmek ekle")
            x(t("süt"));x(t("ekmek"));x(t("Items left: 2"))
            mark("1 PASS both products added")
            x(By.pkg(c.packageName).checkable(true).checked(false)).click()
            x(t("Items left: 1"))
            x(t("Close")).click()
            run("Market listeme: sut")
            x(t("Items left: 1"))
            assertEquals(2,d.findObjects(By.pkg(c.packageName).checkable(true)).size)
            assertEquals(1,d.findObjects(By.pkg(c.packageName).checkable(true).checked(true)).size)
            assertEquals(calls,cfg.requests)
            mark("2 PASS checked item retained without a duplicate")
        }
    }
}