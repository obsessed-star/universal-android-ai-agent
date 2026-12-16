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
class LocalShoppingMathRedMagicTest {
    @Test fun checksLocalTextAndRejectedSyntax() {
        val i=InstrumentationRegistry.getInstrumentation()
        val ctx=i.targetContext
        val args=InstrumentationRegistry.getArguments()
        assumeTrue(android.os.Build.MODEL=="NX799J" && args.getString("study")=="owned-shopping-math-study")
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
            "800 TL'ye yüzde 25 indirim olursa kaça düşer?" to "600.00 TL",
            "179,90 lira %15 indirimle ne kadar öderim?" to "152.92 TL",
            "250₺ %100 indirimli fiyatı kaç?" to "0.00 TL",
            "200 tl %12,5 indirim uygula" to "175.00 TL",
            "100 TL 3 kişiye eşit böl" to "1 person pays 33.34 TL, 2 people pay 33.33 TL each",
            "Hesap 240 lira 4 kişiyiz, kişi başı ne kadar düşer?" to "60.00 TL per person",
            "89.99 TL hesap 2 kişiye böl" to "1 person pays 45.00 TL, 1 person pays 44.99 TL",
            "450 TL 9 kisiye bol" to "50.00 TL per person",
            "750 gram 120 TL ise kilosu kaç lira?" to "160.00 TL / kg",
            "500 ml 42,50 lira litresi ne kadar eder?" to "85.00 TL / L",
            "6 adet 105₺ tanesi kaç olur?" to "17.50 TL / item",
            "3 tane 100 TL adedi ne kadar?" to "≈ 33.33 TL / item"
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
        field.text="50 TL 0 kişiye böl"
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