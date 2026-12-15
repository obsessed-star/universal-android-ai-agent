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
class DeviceDestinationsRedMagicTest {
    @Test fun menusOpenWithoutChangingSettings() {
        val i=InstrumentationRegistry.getInstrumentation()
        val ctx=i.targetContext
        val args=InstrumentationRegistry.getArguments()
        assumeTrue(android.os.Build.MODEL=="NX799J" && args.getString("study")=="owned-device-destinations")
        check(!ctx.getSystemService(android.app.KeyguardManager::class.java).isDeviceLocked)
        val cfg=SecureSettings(ctx)
        val cloud = args.getString("groq") == "yes"
        val priorText=cfg.groqTextFirst
        val priorCloud=cfg.cloudConsent
        if (cloud) { check(cfg.groqTextReady && !cfg.cloudConsent) }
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
        val cases=listOf(
            EverydayTask.Page.ACCESSIBILITY to "Beni erişebilirlik menüsüne götür.",
            EverydayTask.Page.ACCESSIBILITY to "Erişebilirlik menüsünü aç.",
            EverydayTask.Page.ACCESSIBILITY to "Telefonu kullanmayı kolaylaştıran erişilebilirlik bölümüne götür.",
            EverydayTask.Page.ACCESSIBILITY to "Erişilebilrilik ayarlarını göster.",
            EverydayTask.Page.DISPLAY to "Ekran menüsünü açar mısın?",
            EverydayTask.Page.DISPLAY to "Telefon ekranını ayarladığım sayfayı göster.",
            EverydayTask.Page.DISPLAY to "Ekran ayarlarnı göster.",
            EverydayTask.Page.ABOUT_DEVICE to "Telefon hakkında menüsünü aç.",
            EverydayTask.Page.ABOUT_DEVICE to "Telefonumun modelini gördüğüm ayar sayfasını göster.",
            EverydayTask.Page.ABOUT_DEVICE to "Telefon hakında sayfasını göster."
        )
        val labels=mapOf(
            EverydayTask.Page.ACCESSIBILITY to Pair("com.android.settings","Erişilebilirlik"),
            EverydayTask.Page.DISPLAY to Pair("com.android.settings","Ekran"),
            EverydayTask.Page.ABOUT_DEVICE to Pair("com.android.settings","Telefon hakkında")
        )
        fun systemState()=listOf(
            Settings.System.getInt(ctx.contentResolver,Settings.System.SCREEN_BRIGHTNESS,-1),
            Settings.System.getInt(ctx.contentResolver,Settings.System.SCREEN_BRIGHTNESS_MODE,-1),
            Settings.System.getInt(ctx.contentResolver,Settings.System.SCREEN_OFF_TIMEOUT,-1),
            Settings.Secure.getString(ctx.contentResolver,Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES),
            android.content.res.Resources.getSystem().configuration.fontScale
        )

        val store=TaskRunStore(ctx)
        val allowed=cases.map { it.second }+"Tarih ve saat ayarlarını aç."
        val selected=if(cloud) cases.filter { it.first==EverydayTask.Page.ACCESSIBILITY }.take(1) else cases
        val failed=mutableListOf<String>()
        if (!cloud) { cfg.groqTextFirst=false; cfg.cloudConsent=false }
        try {
            for((page,goal) in selected) {
                ctx.startActivity(Intent(ctx,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                val input=By.pkg(ctx.packageName).clazz("android.widget.EditText").enabled(true)
                awaitState("Typed phrase") {
                    try {
                        val f=device.findObject(input) ?: return@awaitState false
                        val current=f.text
                        if(!current.isNullOrEmpty() && current !in allowed) error("Existing user draft preserved")
                        if(current!=goal){f.text=goal;false}else true
                    } catch (_: StaleObjectException) {false}
                }
                val route=TaskRouting.choose(goal,cfg.plannerReady,cfg.agentReady,cfg.directGroqPlanner,cfg.groqTextReady)
                assertEquals(if(cloud) TaskRouting.Route.GROQ_FIRST else TaskRouting.Route.DEVICE,route)
                val previous=store.recent().firstOrNull()?.optString("runId")
                val original=systemState()
                val requests=cfg.requests
                checkNotNull(device.wait(Until.findObject(By.desc("Görevi başlat").enabled(true)),4500)).click()
                var menuApproved=false
                var textApproved=false
                var planApproved=false
                val deadline=SystemClock.elapsedRealtime()+40000L
                while(SystemClock.elapsedRealtime()<deadline) {
                    val body=runCatching { device.findObject(By.pkg(ctx.packageName).textContains("İşlem onayı"))?.text }.getOrNull()
                    val menuText=page.label+" ayarını aç (ayar değişmez)"
                    val matchesText=cloud && !textApproved && body?.contains(RemotePlan.GROQ_MODEL)==true &&
                        body.contains("Ekran paylaşılmaz") && body.contains(goal)
                    val matchesPlan=cloud && textApproved && !planApproved && body?.contains("Bu adımlar uygulansın mı?")==true &&
                        (body.contains(menuText) || (body.contains("yalnızca telefonda uygulayacak") && body.contains(goal)))
                    val matchesMenu=!menuApproved && (body?.contains(menuText)==true ||
                        (goal=="Erişebilirlik menüsünü aç." && body?.contains("Görev için Android Ayarlar ekranı açılacak: accessibility")==true)) &&
                        body?.contains("Bu adımlar uygulansın mı?") == false
                    if(matchesText || matchesPlan || matchesMenu) {
                        val button=device.findObject(By.pkg(ctx.packageName).text("Bu işlemi onayla"))
                        if(button!=null && runCatching { button.click() }.isSuccess) {
                            if(matchesText)textApproved=true
                            if(matchesPlan)planApproved=true
                            if(matchesMenu)menuApproved=true
                        }
                    }
                    if(!AgentState.running.value && store.recent().firstOrNull()?.optString("runId")!=previous)break
                    SystemClock.sleep(140)
                }
                val verdict=store.recent().firstOrNull()?.takeIf{it.optString("runId")!=previous}
                val (pkg,label)=labels.getValue(page)
                val heading=device.hasObject(By.res(pkg,"base_sink_page_primary_title").text(label))
                val same=original==systemState()
                val count=cfg.requests-requests
                val ok=verdict?.optString("result")=="SUCCESS" && heading && (menuApproved || goal=="Erişebilirlik menüsünü aç.") && same &&
                    (if(cloud) textApproved && planApproved && count==1 else count==0)
                i.sendStatus(2,Bundle().apply { putString("deviceDestination",JSONObject().put("page",page.name)
                    .put("prompt",goal).put("pass",ok).put("heading",heading).put("unchanged",same).put("api",count).put("approved",menuApproved)
                    .put("result",verdict?.optString("result")).put("status",AgentState.status.value.take(150)).toString()) })
                if(!ok) failed+=goal
                if(AgentState.running.value) i.runOnMainSync { AgentController.stop() }
            }
        } finally {
            if (AgentState.running.value) i.runOnMainSync { AgentController.stop() }
            cfg.cloudConsent=priorCloud;cfg.groqTextFirst=priorText
        }
        assertTrue("Failed: $failed",failed.isEmpty())
    }
}