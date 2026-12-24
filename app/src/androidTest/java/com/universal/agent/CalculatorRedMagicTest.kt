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
class CalculatorRedMagicTest {
    @Test fun matchesActualCalculatorDisplay() {
        val i=InstrumentationRegistry.getInstrumentation()
        val ctx=i.targetContext
        val args=InstrumentationRegistry.getArguments()
        assumeTrue(android.os.Build.MODEL=="NX799J" && args.getString("study")=="owned-calculator-study")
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
            val row = By.pkg("com.android.settings").text("Zerage • Phone control")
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
            checkNotNull(device.wait(Until.findObject(use),4000)) { "Zerage accessibility details unavailable" }
            val enabled = device.findObject(By.pkg("com.android.settings").clazz("android.widget.Switch").checked(true))
            if (enabled != null) {
                enabled.click()
                checkNotNull(device.wait(Until.findObject(By.text("KAPAT")),5000)).click()
            }
            checkNotNull(device.wait(Until.findObject(use),5000)).click()
            checkNotNull(device.wait(Until.findObject(By.textContains("Zerage • Phone control hizmetinin")),5000))
            checkNotNull(device.wait(Until.findObject(By.text("İzin ver")),5000)).click()
        }
        awaitState("Binding") { AgentAccessibilityService.instance != null }
        val cases=listOf(
            "Hesap makinesinde 153,5 + 28,4 hesapla." to "181.9",
            "Hesap makinasında 1300 eksi 475 göster." to "825",
            "Hesap makinesinde 8,5 çarpı 4 kaç eder?" to "34",
            "120 sayısını 8 sayısına böl, hesap makinesinde sonucu göster." to "15",
            "250 liranın yüzde 20 indirimli fiyatını hesap makinesinde göster." to "200",
            "Hesap makinesinde 1275 ÷ 5 göster." to "255",
            "Hesap makinesinde 47 + 36 hesapla." to "83",
            "Hesap makinesinde 39 eksi 51 hesapla." to "-12"
        )
        val pkg="com.google.android.calculator"
        val allowed=cases.map{it.first}+"Ana ekrana dön; Telefon hakkında menüsünü aç."+"Ekran ışığını telefon kendi mi ayarlıyor? Ekran boşta kalınca ne kadar sürede kapanıyor? Ekran menüsünü açar mısın?"
        val store=TaskRunStore(ctx)
        val failed=mutableListOf<String>()
        cfg.groqTextFirst=false
        cfg.cloudConsent=false
        try {
            for ((goal,expected) in cases) {
                ctx.startActivity(Intent(ctx,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                val input=By.pkg(ctx.packageName).clazz("android.widget.EditText").enabled(true)
                awaitState("Typed calculator phrase") {
                    try {
                        val f=device.findObject(input) ?: return@awaitState false
                        val current=f.text
                        if(!current.isNullOrEmpty() && current !in allowed) error("Existing user draft preserved")
                        if(current!=goal){f.text=goal;false}else true
                    } catch (_: StaleObjectException) {false}
                }
                assertEquals(TaskRouting.Route.DEVICE,TaskRouting.choose(goal,cfg.plannerReady,cfg.agentReady,cfg.directGroqPlanner,true))
                val parsed=(LightPlan.parse(goal)?.singleOrNull() as? LightStep.Utility)?.task as? EverydayTask.Calculation
                val expression=checkNotNull(parsed).expression
                val previous=store.recent().firstOrNull()?.optString("runId")
                val requests=cfg.requests
                checkNotNull(device.wait(Until.findObject(By.desc("Start task").enabled(true)),4500)).click()
                var allowedCalculation=false
                val deadline=SystemClock.elapsedRealtime()+28000L
                while (SystemClock.elapsedRealtime()<deadline) {
                    val body=runCatching { device.findObject(By.pkg(ctx.packageName).textContains("Review action"))?.text }.getOrNull()
                    if(!allowedCalculation && body?.contains("Calculate "+expression)==true &&
                        body.contains("in Calculator?\nThis will replace the current expression and keep your history.") &&
                        runCatching { checkNotNull(device.findObject(By.pkg(ctx.packageName).text("Approve action"))).click() }.isSuccess)
                        allowedCalculation=true
                    if (!AgentState.running.value && store.recent().firstOrNull()?.optString("runId")!=previous) break
                    SystemClock.sleep(140)
                }
                val record=store.recent().firstOrNull()?.takeIf{it.optString("runId")!=previous}
                val result=(device.findObject(By.res(pkg,"result_final")) ?: device.findObject(By.res(pkg,"result")))?.text
                val expectedText=expected.replace('.',',')
                val proof=device.currentPackageName==pkg &&
                    (result?.replace('−','-')==expected || result?.replace('−','-')==expectedText)
                val pass=proof && allowedCalculation && record?.optString("result")=="SUCCESS" && cfg.requests==requests
                i.sendStatus(2,Bundle().apply { putString("calcCase",JSONObject().put("prompt",goal).put("expect",expected)
                    .put("pass",pass).put("displayMatched",proof).put("approved",allowedCalculation).put("api",cfg.requests-requests)
                    .put("verdict",record?.optString("result")).put("status",AgentState.status.value.take(200)).toString()) })
                if(!pass) failed+=goal
                if(AgentState.running.value) i.runOnMainSync { AgentController.stop() }
            }
        } finally {
            if(AgentState.running.value) i.runOnMainSync { AgentController.stop() }
            cfg.cloudConsent=priorCloud;cfg.groqTextFirst=priorText
        }
        assertTrue("Failed: $failed",failed.isEmpty())
    }
}