package com.universal.agent
import android.app.UiAutomation
import android.content.Intent
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import com.universal.agent.core.DirectSettingsPages
import com.universal.agent.storage.SecureSettings
import com.universal.agent.storage.TaskRunStore
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DirectSettingsRedMagicTest {
    @Test fun opensExpectedAndroidPagesFromTypedCommands() {
        val i=InstrumentationRegistry.getInstrumentation()
        val ctx=i.targetContext
        assumeTrue(android.os.Build.MODEL=="NX799J" && InstrumentationRegistry.getArguments().getString("study")=="owned-direct-settings")
        check(!ctx.getSystemService(android.app.KeyguardManager::class.java).isDeviceLocked)
        Configurator.getInstance().uiAutomationFlags=UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES
        Configurator.getInstance().waitForIdleTimeout=400L
        val device=UiDevice.getInstance(i)
        val cfg=SecureSettings(ctx)
        val runs=TaskRunStore(ctx)
        val cases=listOf(
            "Altyazı tercihlerini aç" to DirectSettingsPages.Page.CAPTIONS,
            "Videolardaki altyazı yazısını ayarladığım sayfayı göster" to DirectSettingsPages.Page.CAPTIONS,
            "Lütfen altyazi boyutunu sectigim sayfayi acar misin?" to DirectSettingsPages.Page.CAPTIONS,
            "Varsayılan uygulamaları aç" to DirectSettingsPages.Page.DEFAULTS,
            "Varsayılan uygulama menüsünü göster" to DirectSettingsPages.Page.DEFAULTS,
            "Telefonun varsayılan uygulamalarını seçtiğim yeri göster" to DirectSettingsPages.Page.DEFAULTS,
            "Ekran klavyelerini aç" to DirectSettingsPages.Page.KEYBOARDS,
            "Sanal klavye listesini göster" to DirectSettingsPages.Page.KEYBOARDS,
            "Telefondaki klavyelerin listesine götür" to DirectSettingsPages.Page.KEYBOARDS
        )
        val allowed=cases.map{it.first}.toSet()
        val targets=mapOf(
            DirectSettingsPages.Page.CAPTIONS to "com.android.settings/.Settings\$CaptioningSettingsActivity",
            DirectSettingsPages.Page.DEFAULTS to "com.google.android.permissioncontroller/com.android.permissioncontroller.role.ui.DefaultAppListActivity",
            DirectSettingsPages.Page.KEYBOARDS to "com.android.settings/.Settings\$AvailableVirtualKeyboardActivity"
        )
        fun readFixed(command:String):String = ParcelFileDescriptor.AutoCloseInputStream(i.uiAutomation.executeShellCommand(command))
            .bufferedReader().use { it.readText() }
        fun snapshots()=listOf("accessibility_captioning_enabled","accessibility_captioning_font_scale","default_input_method","enabled_input_methods")
            .map{readFixed("settings get secure "+it).trim()}
        val before=snapshots()
        val field=By.pkg(ctx.packageName).clazz("android.widget.EditText").enabled(true)
        fun prompt(goal:String) {
            val f=checkNotNull(device.wait(Until.findObject(field),5500))
            check(f.text.isNullOrEmpty() || f.text in allowed){"Unrelated user draft preserved"}
            f.text=goal
            checkNotNull(device.wait(Until.findObject(By.desc("Görevi başlat").enabled(true)),5500)).click()
        }
        fun componentTop(expected:String):Boolean {
            val top=readFixed("dumpsys activity activities | grep topResumedActivity")
            return top.lineSequence().any { it.contains(expected+" ") || it.endsWith(expected+"}") }
        }
        ctx.startActivity(Intent(ctx,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        prompt(cases.first().first)
        checkNotNull(device.wait(Until.findObject(By.pkg(ctx.packageName).text("Vazgeç")),3500)).click()
        assertEquals(ctx.packageName,device.currentPackageName)
        val failures=mutableListOf<String>()
        for((goal,target) in cases){
            val count=cfg.requests
            val run=runs.recent().firstOrNull()?.optString("runId")
            prompt(goal)
            val consent=device.wait(Until.hasObject(By.pkg(ctx.packageName).text(target.title)),3500)
            if(consent)checkNotNull(device.wait(Until.findObject(By.pkg(ctx.packageName).text("Ayarları aç")),3500)).click()
            val end=SystemClock.elapsedRealtime()+4400
            var verified=false
            while(SystemClock.elapsedRealtime()<end && !verified) {
                verified=componentTop(targets.getValue(target))
                if(!verified)SystemClock.sleep(200)
            }
            val pass=consent && verified && cfg.requests==count && run==runs.recent().firstOrNull()?.optString("runId")
            i.sendStatus(2,Bundle().apply{putString("routeCase",JSONObject().put("prompt",goal).put("target",target.name)
                .put("verifiedComponent",verified).put("pass",pass).toString())})
            if(!pass)failures+=goal
            if(device.currentPackageName!=ctx.packageName || consent && !verified)device.pressBack()
        }
        assertEquals(before,snapshots())
        device.findObject(field)?.takeIf{it.text in allowed}?.text=""
        assertTrue("Failed: $failures",failures.isEmpty())
    }
}
