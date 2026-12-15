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
class CalendarDayRedMagicTest {
    @Test fun navigatesToExactCalendarDates() {
        val i=InstrumentationRegistry.getInstrumentation()
        val ctx=i.targetContext
        val args=InstrumentationRegistry.getArguments()
        assumeTrue(android.os.Build.MODEL=="NX799J" && args.getString("study")=="owned-calendar-study")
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
        val pkg="com.google.android.calendar"
        val initialDay=java.time.LocalDate.now()
        val cases=listOf(
            "Takvimde 13 Ocak 2027 gününü aç." to java.time.LocalDate.of(2027,1,13),
            "Beni 18.12.2026 tarihine takvimde götür." to java.time.LocalDate.of(2026,12,18),
            "Takvimde yarını göster." to initialDay.plusDays(1),
            "Takvimde 3 gün sonrasını aç." to initialDay.plusDays(3),
            "Takvimde dünü açar mısın?" to initialDay.minusDays(1),
            "Takvimde bugünü göster." to initialDay,
            "Takvimde 29 Şubat 2028 gününü göster." to java.time.LocalDate.of(2028,2,29),
            "Takvimde 2027-02-06 tarihine git." to java.time.LocalDate.of(2027,2,6)
        )
        val allowed=cases.map{it.first}+"İndirilen TXT dosyalarını seçebileceğim ekranı aç."
        val store=TaskRunStore(ctx)
        val failures=mutableListOf<String>()
        val iso=java.time.format.DateTimeFormatter.ofPattern("EEEE d MMMM yyyy",java.util.Locale.forLanguageTag("tr-TR"))
        val nextAlarm=ctx.getSystemService(android.app.AlarmManager::class.java).nextAlarmClock?.triggerTime
        cfg.groqTextFirst=false
        cfg.cloudConsent=false
        try{
            ctx.startActivity(Intent(Intent.ACTION_MAIN).setComponent(
                android.content.ComponentName(pkg,"com.android.calendar.AllInOneActivity"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            val menu=checkNotNull(device.wait(Until.findObject(By.pkg(pkg).desc("Takvim Listesi ve Ayarlar çekmecesini göster")),4500))
            menu.click()
            val schedule=checkNotNull(device.wait(Until.findObject(By.pkg(pkg).desc("Program görünümü")),4500))
            schedule.click()
            for((goal,date) in cases){
                ctx.startActivity(Intent(ctx,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                val input=By.pkg(ctx.packageName).clazz("android.widget.EditText").enabled(true)
                awaitState("Typed calendar request"){
                    try{
                        val f=device.findObject(input) ?: return@awaitState false
                        if(!f.text.isNullOrEmpty() && f.text !in allowed) error("Existing user draft preserved")
                        if(f.text!=goal){f.text=goal;false}else true
                    }catch(_:StaleObjectException){false}
                }
                val expected=(LightPlan.parse(goal)?.singleOrNull() as? LightStep.Utility)?.task as? EverydayTask.CalendarDay
                assertEquals(date,checkNotNull(expected).target.date(initialDay))
                assertEquals(TaskRouting.Route.DEVICE,TaskRouting.choose(goal,cfg.plannerReady,cfg.agentReady,cfg.directGroqPlanner,true))
                val preview=CalendarDayTask.preview(expected.target)
                val before=store.recent().firstOrNull()?.optString("runId")
                val api=cfg.requests
                checkNotNull(device.wait(Until.findObject(By.desc("Görevi başlat").enabled(true)),4500)).click()
                var approved=false
                val stop=SystemClock.elapsedRealtime()+26000L
                while(SystemClock.elapsedRealtime()<stop){
                    val body=runCatching{device.findObject(By.pkg(ctx.packageName).textContains("İşlem onayı"))?.text}.getOrNull()
                    if(!approved && body?.contains(preview)==true){
                        val b=device.findObject(By.pkg(ctx.packageName).text("Bu işlemi onayla"))
                        if(b!=null && runCatching{b.click()}.isSuccess) approved=true
                    }
                    if(!AgentState.running.value && store.recent().firstOrNull()?.optString("runId")!=before)break
                    SystemClock.sleep(130)
                }
                val result=store.recent().firstOrNull()?.takeIf{it.optString("runId")!=before}
                val full=date.format(iso)+", Program Görünümünü Aç"
                val padded=date.format(java.time.format.DateTimeFormatter.ofPattern("EEEE dd MMMM yyyy",java.util.Locale.forLanguageTag("tr-TR")))+", Program Görünümünü Aç"
                val proof=device.currentPackageName==pkg &&
                       (device.hasObject(By.pkg(pkg).desc(full)) || device.hasObject(By.pkg(pkg).desc(padded)))
                val noAlarmChange=nextAlarm==ctx.getSystemService(android.app.AlarmManager::class.java).nextAlarmClock?.triggerTime
                val pass=approved && proof && noAlarmChange && cfg.requests==api && result?.optString("result")=="SUCCESS"
                i.sendStatus(2,Bundle().apply{putString("calendarCase",JSONObject().put("prompt",goal).put("date",date.toString())
                    .put("pass",pass).put("headingMatched",proof).put("api",cfg.requests-api)
                    .put("result",result?.optString("result")).put("status",AgentState.status.value.take(160)).toString())})
                if(!pass)failures+=goal
                if(AgentState.running.value)i.runOnMainSync{AgentController.stop()}
            }
        }finally{
            if(AgentState.running.value)i.runOnMainSync{AgentController.stop()}
            cfg.cloudConsent=priorCloud;cfg.groqTextFirst=priorText
        }
        assertTrue("Failed: $failures",failures.isEmpty())
    }
}