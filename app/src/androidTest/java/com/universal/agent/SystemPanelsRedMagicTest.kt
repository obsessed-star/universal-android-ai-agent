package com.universal.agent
import android.app.UiAutomation
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import com.universal.agent.control.AgentAccessibilityService
import com.universal.agent.core.*
import com.universal.agent.storage.SecureSettings
import com.universal.agent.storage.TaskRunStore
import com.universal.agent.ui.TaskRouting
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.json.JSONObject

@RunWith(AndroidJUnit4::class)
class SystemPanelsRedMagicTest {
    @Test fun opensSystemPanelsWithoutChangingSettings() {
        val i=InstrumentationRegistry.getInstrumentation()
        val ctx=i.targetContext
        val args=InstrumentationRegistry.getArguments()
        assumeTrue(android.os.Build.MODEL=="NX799J" && args.getString("study")=="owned-panels-study")
        check(!ctx.getSystemService(android.app.KeyguardManager::class.java).isDeviceLocked)
        val cfg=SecureSettings(ctx)
        val priorText=cfg.groqTextFirst
        val priorCloud=cfg.cloudConsent
        Configurator.getInstance().uiAutomationFlags=UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES
        val device=UiDevice.getInstance(i)
        Configurator.getInstance().waitForIdleTimeout=450L
        fun awaitState(label:String,test:()->Boolean) {
            val end=SystemClock.elapsedRealtime()+8500L
            while(!test()){check(SystemClock.elapsedRealtime()<end){label};SystemClock.sleep(115)}
        }
        if (AgentAccessibilityService.instance == null) {
            ctx.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
            val row = By.pkg("com.android.settings").text("Orbit • Telefon kontrolü")
            repeat(4) {
                if (!device.hasObject(row)) {
                    device.swipe(device.displayWidth/2, device.displayHeight*85/100, device.displayWidth/2, device.displayHeight/4, 35)
                    SystemClock.sleep(300)
                }
            }
            val use = By.pkg("com.android.settings").textContains("özelliğini kullan")
            repeat(4) {
                if (!device.hasObject(use)) {
                    SystemClock.sleep(650)
                    device.wait(Until.findObject(row),1800)?.click()
                    device.wait(Until.hasObject(use),1800)
                }
            }
            checkNotNull(device.wait(Until.findObject(use),4000)) { "Orbit accessibility details unavailable" }
            val enabled = device.findObject(By.pkg("com.android.settings").clazz("android.widget.Switch").checked(true))
            if (enabled != null) {
                enabled.click()
                checkNotNull(device.wait(Until.findObject(By.text("KAPAT")),5000)).click()
            }
            checkNotNull(device.wait(Until.findObject(use),5000)).click()
            checkNotNull(device.wait(Until.findObject(By.textContains("Orbit • Telefon kontrolü hizmetinin")),5000))
            checkNotNull(device.wait(Until.findObject(By.text("İzin ver")),5000)).click()
        }
        awaitState("Binding") { AgentAccessibilityService.instance != null }
        val pkg="com.android.systemui"
        val cases=listOf(
            SystemPanels.Target.QUICK to "Hızlı ayarları aç.",
            SystemPanels.Target.QUICK to "Ekranın üstündeki kısayol panelini göster.",
            SystemPanels.Target.QUICK to "Hizli ayar panelini ac.",
            SystemPanels.Target.NOTIFICATIONS to "Bildirim panelini aç.",
            SystemPanels.Target.NOTIFICATIONS to "Bildirimlerin geldiği üst ekranı göster.",
            SystemPanels.Target.NOTIFICATIONS to "Bildirim perdesini indir.",
            SystemPanels.Target.EDITOR to "Hızlı ayarlar düzenleme ekranını aç.",
            SystemPanels.Target.EDITOR to "Hızlı ayar kutucuklarını düzenlediğim ekranı göster.",
            SystemPanels.Target.EDITOR to "Hızlı ayar kısayollarının düzenleme menüsünü aç."
        )
        val allowed=cases.map{it.second}+"Takvimde bugunu goster"
        val store=TaskRunStore(ctx)
        val failures=mutableListOf<String>()
        fun systemState()=listOf(
            Settings.Global.getInt(ctx.contentResolver,Settings.Global.AIRPLANE_MODE_ON,-1),
            Settings.System.getInt(ctx.contentResolver,Settings.System.SCREEN_BRIGHTNESS,-1),
            Settings.System.getInt(ctx.contentResolver,Settings.System.SCREEN_BRIGHTNESS_MODE,-1),
            ctx.getSystemService(android.net.wifi.WifiManager::class.java).isWifiEnabled,
            ctx.getSystemService(android.app.NotificationManager::class.java).currentInterruptionFilter
        )
        cfg.groqTextFirst=false; cfg.cloudConsent=false
        try{
            for((target,goal) in cases){
                ctx.startActivity(Intent(ctx,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                val input=By.pkg(ctx.packageName).clazz("android.widget.EditText").enabled(true)
                awaitState("Typed panel request"){
                    try{
                        val f=device.findObject(input) ?: return@awaitState false
                        if(!f.text.isNullOrEmpty() && f.text !in allowed) error("Unrelated user draft preserved")
                        if(f.text!=goal){f.text=goal;false}else true
                    }catch(_:StaleObjectException){false}
                }
                val previous=store.recent().firstOrNull()?.optString("runId")
                val calls=cfg.requests
                val settings=systemState()
                checkNotNull(device.wait(Until.findObject(By.desc("Görevi başlat").enabled(true)),4500)).click()
                var approved=false
                val preview=SystemPanels.preview(target)
                val end=SystemClock.elapsedRealtime()+23000L
                while(SystemClock.elapsedRealtime()<end){
                    val body=runCatching{device.findObject(By.pkg(ctx.packageName).textContains("İşlem onayı"))?.text}.getOrNull()
                    if(!approved && body?.contains(preview)==true){
                        val b=device.findObject(By.pkg(ctx.packageName).text("Bu işlemi onayla"))
                        if(b!=null && runCatching{b.click()}.isSuccess)approved=true
                    }
                    if(!AgentState.running.value && store.recent().firstOrNull()?.optString("runId")!=previous)break
                    SystemClock.sleep(120)
                }
                val result=store.recent().firstOrNull()?.takeIf{it.optString("runId")!=previous}
                fun has(id:String)=device.hasObject(By.res(pkg,id))
                val proof=when(target){
                    SystemPanels.Target.QUICK -> has("qs_pager") && has("qs_footer_actions_edit_container")
                    SystemPanels.Target.NOTIFICATIONS -> has("notification_stack_scroller")
                    SystemPanels.Target.EDITOR -> has("qs_edit_button_back") && device.hasObject(By.res(pkg,"qs_edit_button_back_text").text("Düzenle"))
                }
                val same=systemState()==settings
                val pass=approved && proof && same && cfg.requests==calls && result?.optString("result")=="SUCCESS"
                i.sendStatus(2,Bundle().apply{putString("systemPanelCase",JSONObject().put("target",target.name).put("prompt",goal)
                    .put("pass",pass).put("verifiedPanel",proof).put("settingsUnchanged",same).put("api",cfg.requests-calls)
                    .put("result",result?.optString("result")).put("status",AgentState.status.value.take(165)).toString())})
                if(!pass)failures+=goal
                if(AgentState.running.value)i.runOnMainSync{AgentController.stop()}
                repeat(3){
                    if(has("notification_panel") || has("qs_edit_button_back")){
                        device.pressBack()
                        SystemClock.sleep(250)
                    }
                }
            }
        }finally{
            if(AgentState.running.value)i.runOnMainSync{AgentController.stop()}
            cfg.cloudConsent=priorCloud;cfg.groqTextFirst=priorText
        }
        assertTrue("Failed: $failures",failures.isEmpty())
    }
}