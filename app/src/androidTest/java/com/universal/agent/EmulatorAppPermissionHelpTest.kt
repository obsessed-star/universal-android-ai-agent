package com.universal.agent

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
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
class EmulatorAppPermissionHelpTest {
    @Test fun distinguishesMissingAndDeniedAndOpensOnlyNamedApp(){
        val i=InstrumentationRegistry.getInstrumentation()
        assumeTrue(android.os.Build.HARDWARE.contains("ranchu") &&
            InstrumentationRegistry.getArguments().getString("study")=="orbit-profile-qa")
        val c=i.targetContext
        val cfg=SecureSettings(c)
        cfg.setupDone=true
        val count=cfg.requests
        val fixture=i.context.packageName
        val before=c.packageManager.checkPermission(Manifest.permission.CAMERA,fixture)
        assertEquals(PackageManager.PERMISSION_DENIED,before)
        val d=UiDevice.getInstance(i)
        Configurator.getInstance().waitForIdleTimeout=550
        fun t(s:String)=By.pkg(c.packageName).text(s)
        fun a(s:BySelector)=checkNotNull(d.wait(Until.findObject(s),12000)){"Missing "+s+" in "+d.currentPackageName}
        fun mark(s:String){i.sendStatus(2,Bundle().apply{putString("profileCase",s)})}
        fun submit(s:String){
            a(By.pkg(c.packageName).clazz("android.widget.EditText")).text=s
            a(By.desc("Start task").enabled(true)).click()
        }
        c.startActivity(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        submit("Olmayan Uygulama kamera açılmıyor")
        a(By.pkg(c.packageName).textContains("No matching app was found"))
        a(t("Close")).click()
        mark("1 PASS unknown app did not launch Settings")
        submit("Zerage kamera iznini kontrol et")
        a(t("Zerage: Kamera izni"))
        a(t("The app doesn't request this permission"))
        a(t("Cancel")).click()
        mark("2 PASS missing request and cancel")
        submit("Zerage Test Camera kamera açılmıyor")
        a(t("Zerage Test Camera: Kamera izni"))
        a(t("Not granted"))
        a(t("Open app info")).click()
        a(By.pkg("com.android.settings").textContains("Zerage Test Camera"))
        a(By.pkg("com.android.settings").text("Permissions"))
        assertEquals(before,c.packageManager.checkPermission(Manifest.permission.CAMERA,fixture))
        assertEquals(count,cfg.requests)
        mark("3 PASS exact app details and camera permission unchanged")
    }
}
