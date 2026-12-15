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
class LocalMeasuresRedMagicTest {
    @Test fun checksLocalTextAndRejectedSyntax() {
        val i=InstrumentationRegistry.getInstrumentation()
        val ctx=i.targetContext
        val args=InstrumentationRegistry.getArguments()
        assumeTrue(android.os.Build.MODEL=="NX799J" && args.getString("study")=="owned-measure-study")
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
            "2,5 litre kaç mililitre?" to "2500 mL",
            "750 mL'yi litreye çevir" to "0,75 L",
            "3 kilometre kaç metre eder?" to "3000 m",
            "183 cm'yi metreye dönüştür" to "1,83 m",
            "1 inç kaç santimetre yapar?" to "2,54 cm",
            "1 mil kaç kilometre olur?" to "1,609344 km",
            "1,25 kilo kaç gram?" to "1250 g",
            "2 lb kaç kilogram?" to "0,90718474 kg",
            "−40 °C kaç °F?" to "-40 °F",
            "98,6 Fahrenheit kaç santigrat?" to "37 °C",
            "100 Fahrenheit kaç santigrat?" to "≈ 37,777777777778 °C",
            "Ölçü dönüştür: 1.5 m -> cm" to "150 cm"
        )
        val allowed=cases.map{it.first}+"Hizli ayarlari ac"
        val store=TaskRunStore(ctx)
        val failures=mutableListOf<String>()
        ctx.startActivity(Intent(ctx,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        val input=By.pkg(ctx.packageName).clazz("android.widget.EditText").enabled(true)
        val trigger=By.desc("Görevi başlat").enabled(true)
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
            val header=device.wait(Until.hasObject(By.pkg(ctx.packageName).text("Metin sonucu")),5000)
            val exact=device.hasObject(By.pkg(ctx.packageName).text(expected))
            val noRun=startRun==store.recent().firstOrNull()?.optString("runId")
            val pass=header && exact && noRun && cfg.requests==callCount && device.currentPackageName==ctx.packageName
            i.sendStatus(2,Bundle().apply{putString("textCase",JSONObject().put("prompt",goal).put("pass",pass)
                .put("exactResult",exact).put("noPhoneRun",noRun).put("api",cfg.requests-callCount)
                .put("accessibilityBound",permissionAvailable).toString())})
            if(!pass) failures+=goal
            if(header)checkNotNull(device.wait(Until.findObject(By.pkg(ctx.packageName).text("Kapat")),3000)).click()
        }

        val field=checkNotNull(device.wait(Until.findObject(input),4000))
        check(field.text.isNullOrEmpty() || field.text in allowed)
        field.text="2 litre kaç gram"
        val before=store.recent().firstOrNull()?.optString("runId")
        val calls=cfg.requests
        checkNotNull(device.wait(Until.findObject(trigger),4000)).click()
        val help=device.wait(Until.hasObject(By.pkg(ctx.packageName).text("Metin komutu eksik")),4000)
        val noLeak=help && cfg.requests==calls && before==store.recent().firstOrNull()?.optString("runId")
        i.sendStatus(2,Bundle().apply{putString("incompleteTextStayedLocal",noLeak.toString())})
        if(help) checkNotNull(device.findObject(By.pkg(ctx.packageName).text("Komutu düzenle"))).click()
        if(noLeak) device.findObject(input)?.text=""
        assertTrue("Malformed text routed away",noLeak)
        assertTrue("Failed: $failures",failures.isEmpty())
    }
}