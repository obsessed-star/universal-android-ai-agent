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
class WorldClockRedMagicTest {
    @Test fun checksLocalTextAndRejectedSyntax() {
        val i=InstrumentationRegistry.getInstrumentation()
        val ctx=i.targetContext
        val args=InstrumentationRegistry.getArguments()
        assumeTrue(android.os.Build.MODEL=="NX799J" && args.getString("study")=="owned-world-clock-study")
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
            "2026-12-15 İstanbul'da saat 23:30 iken Tokyo'da saat kaç?" to "Istanbul: 15 December 2026, 23:30\nTokyo: 16 December 2026, 05:30",
            "2026-12-15 Londra’da saat 12:15 iken New York’ta saat kaç olur?" to "London: 15 December 2026, 12:15\nNew York: 15 December 2026, 07:15",
            "2026-07-15 Londra'da saat 12:15 iken İstanbul'da saat kaç?" to "London: 15 July 2026, 12:15\nIstanbul: 15 July 2026, 14:15",
            "2026-12-15 Samsun'da saat 12:00 iken Yeni Delhi'de kaç?" to "Samsun: 15 December 2026, 12:00\nNew Delhi: 15 December 2026, 14:30",
            "2026-12-15 İstanbul'da saat 12:00 iken Katmandu'da saat kaç?" to "Istanbul: 15 December 2026, 12:00\nKathmandu: 15 December 2026, 14:45",
            "Samsun ve İstanbul arasındaki saat farkı ne kadar?" to "Samsun and Istanbul have the same time.",
            "2026-03-29 Londra'da saat 01:30 iken Paris'te saat kaç?" to "This time falls in a daylight saving gap. Choose another time.",
            "2026-10-25 Londra'da saat 01:30 iken Paris'te saat kaç?" to "This time occurs twice. Choose a time away from the clock change."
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
        field.text="Atlantis\u0027te saat kaç?"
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