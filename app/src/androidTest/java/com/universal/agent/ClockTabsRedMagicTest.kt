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
class ClockTabsRedMagicTest {
    @Test fun verifiedClockDestinationsAndCitySearch() {
        val i=InstrumentationRegistry.getInstrumentation()
        val ctx=i.targetContext
        val args=InstrumentationRegistry.getArguments()
        assumeTrue(android.os.Build.MODEL=="NX799J" && args.getString("study")=="owned-clock-tab-study")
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
        val cases=listOf(
            "Kronometre sekmesini aç." to "STOPWATCH",
            "Geçen süreyi ölçen ekranı göster." to "STOPWATCH",
            "Kronoemtre ekranını göster." to "STOPWATCH",
            "Zamanlayıcı menüsünü açar mısın?" to "TIMERS",
            "Geri sayımların olduğu ekranı göster." to "TIMERS",
            "Geri sayım sekmesini aç." to "TIMERS",
            "Dünya saatlerini göster." to "WORLD",
            "Başka ülkelerde saatin kaç olduğu bölümü göster." to "WORLD",
            "Dünya saati sekmesini aç." to "WORLD",
            "Dünya saati şehir listesini aç." to "PICKER",
            "Dünya saatinde Londra’yı bul." to "Londra",
            "Saat uygulamasında Paris’i dünya saatinde göster." to "Paris",
            "Dünya saatinde Tokyo'yu ara." to "Tokyo"
        )
        val pkg="zte.com.cn.alarmclock"
        val allowed=cases.map{it.first}+"Hesap makinesinde 39 eksi 51 hesapla."
        val store=TaskRunStore(ctx)
        val failures=mutableListOf<String>()
        val originalAlarm=ctx.getSystemService(android.app.AlarmManager::class.java).nextAlarmClock?.triggerTime
        cfg.groqTextFirst=false
        cfg.cloudConsent=false
        try {
            for((goal,target) in cases) {
                ctx.startActivity(Intent(ctx,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                val input=By.pkg(ctx.packageName).clazz("android.widget.EditText").enabled(true)
                awaitState("Typed clock request"){
                    try {
                        val f=device.findObject(input) ?: return@awaitState false
                        if(!f.text.isNullOrEmpty() && f.text !in allowed) error("Existing user draft preserved")
                        if(f.text!=goal){f.text=goal;false}else true
                    } catch (_:StaleObjectException){false}
                }
                assertEquals(TaskRouting.Route.DEVICE,TaskRouting.choose(goal,cfg.plannerReady,cfg.agentReady,cfg.directGroqPlanner,true))
                val parsed=(LightPlan.parse(goal)?.singleOrNull() as? LightStep.Utility)?.task as? EverydayTask.ClockView
                val preview=ClockTabs.preview(checkNotNull(parsed))
                val before=store.recent().firstOrNull()?.optString("runId")
                val requests=cfg.requests
                checkNotNull(device.wait(Until.findObject(By.desc("Görevi başlat").enabled(true)),4500)).click()
                var approved=false
                val end=SystemClock.elapsedRealtime()+22500L
                while(SystemClock.elapsedRealtime()<end){
                    val body=runCatching { device.findObject(By.pkg(ctx.packageName).textContains("İşlem onayı"))?.text }.getOrNull()
                    if(!approved && body?.contains(preview)==true){
                        val btn=device.findObject(By.pkg(ctx.packageName).text("Bu işlemi onayla"))
                        if(btn!=null && runCatching{btn.click()}.isSuccess) approved=true
                    }
                    if(!AgentState.running.value && store.recent().firstOrNull()?.optString("runId")!=before)break
                    SystemClock.sleep(100)
                }
                val rec=store.recent().firstOrNull()?.takeIf { it.optString("runId")!=before }
                val proof=when(target){
                    "WORLD" -> device.hasObject(By.res(pkg,"add_button_global_time")) && device.hasObject(By.res(pkg,"tab1").hasDescendant(By.text("Dünya saati").selected(true)))
                    "STOPWATCH" -> device.hasObject(By.res(pkg,"laps_list")) && device.hasObject(By.res(pkg,"tab2").hasDescendant(By.text("Kronometre").selected(true)))
                    "TIMERS" -> device.hasObject(By.res(pkg,"countdown_grid")) && device.hasObject(By.res(pkg,"tab3").hasDescendant(By.text("Zamanlayıcı").selected(true)))
                    "PICKER" -> device.hasObject(By.res(pkg,"showCityList")) && device.hasObject(By.res("android","search_src_text"))
                    else -> device.hasObject(By.res(pkg,"showCityList")) && device.hasObject(By.res("android","search_src_text").text(target)) &&
                        device.hasObject(By.res(pkg,"cityname").text(java.util.regex.Pattern.compile("^" + java.util.regex.Pattern.quote(target) + "(?:, .+)?$")))
                }
                val unchanged=originalAlarm==ctx.getSystemService(android.app.AlarmManager::class.java).nextAlarmClock?.triggerTime
                val pass=approved && proof && unchanged && cfg.requests==requests && rec?.optString("result")=="SUCCESS"
                i.sendStatus(2,Bundle().apply{ putString("clockCase",JSONObject().put("target",target).put("prompt",goal)
                    .put("pass",pass).put("verifiedScreen",proof).put("alarmUnchanged",unchanged).put("api",cfg.requests-requests)
                    .put("result",rec?.optString("result")).put("status",AgentState.status.value.take(180)).toString()) })
                if(!pass) failures+=goal
                if(AgentState.running.value) i.runOnMainSync { AgentController.stop() }
            }
        } finally {
            if(AgentState.running.value) i.runOnMainSync { AgentController.stop() }
            cfg.cloudConsent=priorCloud;cfg.groqTextFirst=priorText
        }
        assertTrue("Failed: $failures",failures.isEmpty())
    }
}