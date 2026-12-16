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
class LocalDateMathRedMagicTest {
    @Test fun checksLocalTextAndRejectedSyntax() {
        val i=InstrumentationRegistry.getInstrumentation()
        val ctx=i.targetContext
        val args=InstrumentationRegistry.getArguments()
        assumeTrue(android.os.Build.MODEL=="NX799J" && args.getString("study")=="owned-date-math-study")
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
        val cases=listOf(
            "1 Ocak 2027 hangi güne denk geliyor?" to "Friday, 1 January 2027",
            "29.02.2028 haftanın hangi günü?" to "Tuesday, 29 February 2028",
            "2027-01-01 gunlerden ne?" to "Friday, 1 January 2027",
            "15/12/2026 ile 01/01/2027 arasında kaç gün var?" to "17 days",
            "2027-01-02 ve 2026-12-30 arasında kaç gün?" to "3 days",
            "1 Mart 2028 ile 28 Şubat 2028 arasında kaç gün var" to "2 days",
            "31 Aralık 2026'dan 2 gün sonra hangi tarih?" to "Saturday, 2 January 2027",
            "1 Mart 2028 tarihinden 1 gün önce tarih ne olur?" to "Tuesday, 29 February 2028",
            "2027-01-01'den 1 gun once ne zaman?" to "Thursday, 31 December 2026",
            "2027-02-01 tarihinden 9 gün sonra ayın kaçı olur?" to "Wednesday, 10 February 2027",
            "15.12.2026 ile 15.12.2026 arasında kaç gün eder?" to "0 days",
            "1 Ocak 2027'ye kaç gün kaldı?" to java.time.temporal.ChronoUnit.DAYS.between(java.time.LocalDate.now(), java.time.LocalDate.of(2027,1,1)).let { n -> if (n>0) "$n days remaining" else if(n<0) (-n).toString()+" days ago" else "Today" }
        )
        val allowed=cases.map{it.first}+"Hizli ayarlari ac"
        val store=TaskRunStore(ctx)
        val failures=mutableListOf<String>()
        ctx.startActivity(Intent(ctx,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        val input=By.pkg(ctx.packageName).clazz("android.widget.EditText").enabled(true)
        val trigger=By.desc("Start task").enabled(true)
        for((goal,expected) in cases){
            awaitState("Typed text command"){
                try {
                    val f=device.findObject(input) ?: return@awaitState false
                    if(!f.text.isNullOrEmpty() && f.text !in allowed) error("Unrelated user draft preserved")
                    if(f.text!=goal){f.text=goal;false}else true
                }catch(_:StaleObjectException){false}
            }
            val startRun=store.recent().firstOrNull()?.optString("runId")
            val callCount=cfg.requests
            val permissionAvailable=AgentAccessibilityService.instance!=null
            checkNotNull(device.wait(Until.findObject(trigger),4500)).click()
            val header=device.wait(Until.hasObject(By.pkg(ctx.packageName).text("Text result")),5000)
            val exact=device.hasObject(By.pkg(ctx.packageName).text(expected))
            val noRun=startRun==store.recent().firstOrNull()?.optString("runId")
            val pass=header && exact && noRun && cfg.requests==callCount && device.currentPackageName==ctx.packageName
            i.sendStatus(2,Bundle().apply{putString("textCase",JSONObject().put("prompt",goal).put("pass",pass)
                .put("exactResult",exact).put("noPhoneRun",noRun).put("api",cfg.requests-callCount)
                .put("accessibilityBound",permissionAvailable).toString())})
            if(!pass) failures+=goal
            if(header)checkNotNull(device.wait(Until.findObject(By.pkg(ctx.packageName).text("Close")),3000)).click()
        }

        val field=checkNotNull(device.wait(Until.findObject(input),4000))
        check(field.text.isNullOrEmpty() || field.text in allowed)
        field.text="29 Şubat 2027 hangi gün?"
        val before=store.recent().firstOrNull()?.optString("runId")
        val calls=cfg.requests
        checkNotNull(device.wait(Until.findObject(trigger),4000)).click()
        val help=device.wait(Until.hasObject(By.pkg(ctx.packageName).text("Incomplete text command")),4000)
        val noLeak=help && cfg.requests==calls && before==store.recent().firstOrNull()?.optString("runId")
        i.sendStatus(2,Bundle().apply{putString("incompleteTextStayedLocal",noLeak.toString())})
        if(help) checkNotNull(device.findObject(By.pkg(ctx.packageName).text("Edit request"))).click()
        if(noLeak) device.findObject(input)?.text=""
        assertTrue("Malformed text routed away",noLeak)
        assertTrue("Failed: $failures",failures.isEmpty())
    }
}