package com.universal.agent
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.os.PowerManager
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import com.universal.agent.core.DirectSettingsPages
import com.universal.agent.storage.SecureSettings
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EmulatorHardToFindSettingsTest {
    @Test fun opensCorrectSystemPageWithoutChangingSettings() {
        val i=InstrumentationRegistry.getInstrumentation()
        assumeTrue(android.os.Build.HARDWARE.contains("ranchu") &&
            InstrumentationRegistry.getArguments().getString("study")=="orbit-profile-qa")
        val ctx=i.targetContext
        val cfg=SecureSettings(ctx)
        cfg.setupDone=true
        val apiCalls=cfg.requests
        val power=ctx.getSystemService(PowerManager::class.java)
        val before=power.isPowerSaveMode
        Configurator.getInstance().waitForIdleTimeout=500L
        val d=UiDevice.getInstance(i)
        fun shell(s:String)=ParcelFileDescriptor.AutoCloseInputStream(i.uiAutomation.executeShellCommand(s)).bufferedReader().use{it.readText()}
        val beforeHistory=shell("settings get secure notification_history_enabled").trim()
        val field=By.pkg(ctx.packageName).clazz("android.widget.EditText").enabled(true)
        fun localText(s:String)=By.pkg(ctx.packageName).text(s)
        fun <T> requireNode(node:T?, label:String):T=checkNotNull(node){label}
        val cases=listOf(
            "Göremeden sildiğim bildirimlere nereden bakarım?" to DirectSettingsPages.Page.NOTIFICATION_HISTORY,
            "Az önce kaydırdığım bildirimin geçmişini göster" to DirectSettingsPages.Page.NOTIFICATION_HISTORY,
            "Kaçırdığım bildirimlere baktığım ekranı açar mısın?" to DirectSettingsPages.Page.NOTIFICATION_HISTORY,
            "Telefonda en çok neyin yer kapladığına baktığım ekranı aç" to DirectSettingsPages.Page.STORAGE_BREAKDOWN,
            "Hafızayı neyin doldurduğunu gördüğüm yeri göster" to DirectSettingsPages.Page.STORAGE_BREAKDOWN,
            "Uygulama ve fotoğrafların ne kadar yer kapladığını gördüğüm sayfayı aç" to DirectSettingsPages.Page.STORAGE_BREAKDOWN,
            "Pil daha uzun gitsin diye kullanılan ayar nerede?" to DirectSettingsPages.Page.BATTERY_SAVER,
            "Şarjım çabuk bitiyor, pil tasarrufu ayarını göster" to DirectSettingsPages.Page.BATTERY_SAVER,
            "Telefonun az pil harcadığı modu ayarladığım yere götür" to DirectSettingsPages.Page.BATTERY_SAVER
        )
        val errors=mutableListOf<String>()
        ctx.startActivity(Intent(ctx,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        for((index,pair) in cases.withIndex()){
            val (input,page)=pair
            var navigationVerified=false
            try {
                val activity=requireNode(ctx.packageManager.resolveActivity(Intent(page.action),
                    PackageManager.MATCH_SYSTEM_ONLY or PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo,"system activity not resolved")
                require(activity.packageName in page.packages)
                val expected=ComponentName(activity.packageName,activity.name).flattenToShortString()
                requireNode(d.wait(Until.findObject(field),9000),"input").text=input
                requireNode(d.wait(Until.findObject(By.desc("Start task").enabled(true)),6000),"start").click()
                requireNode(d.wait(Until.findObject(localText(page.title)),5500),"confirmation")
                if(index==0){
                    requireNode(d.wait(Until.findObject(localText("Cancel")),5000),"cancel").click()
                    check(d.currentPackageName==ctx.packageName){"cancel navigated"}
                    requireNode(d.wait(Until.findObject(By.desc("Start task").enabled(true)),6000),"start again").click()
                }
                requireNode(d.wait(Until.findObject(localText("Open settings")),5500),"open").click()
                val deadline=SystemClock.elapsedRealtime()+6500
                var launched=false
                while(SystemClock.elapsedRealtime()<deadline && !launched){
                    launched=shell("dumpsys activity activities | grep topResumedActivity").lineSequence()
                        .any{it.contains(expected+" ") || it.endsWith(expected+"}")}
                    if(!launched) SystemClock.sleep(180L)
                }
                check(launched){"expected component not foreground: "+expected}
                navigationVerified=true
                check(d.wait(Until.hasObject(By.pkg("com.android.settings").depth(0)),7000)){"Settings window not ready"}
                d.pressBack()
                requireNode(d.wait(Until.findObject(field),12000),"return to Zerage")
                i.sendStatus(2,Bundle().apply{putString("profileCase","${index+1} PASS ${page.name}")})
            }catch(e:Exception){
                errors.add("${index+1} ${page.name}: ${e.message}")
                i.sendStatus(2,Bundle().apply{putString("profileCase","${index+1} FAIL ${page.name}: ${e.message}")})
            }finally{
                if(!navigationVerified && (d.currentPackageName=="com.android.settings" ||
                    d.hasObject(localText("Could not open this settings page"))))d.pressBack()
            }
        }
        assertEquals(before,power.isPowerSaveMode)
        assertEquals(beforeHistory,shell("settings get secure notification_history_enabled").trim())
        assertEquals(apiCalls,cfg.requests)
        assertTrue(errors.joinToString("\n"),errors.isEmpty())
    }
}