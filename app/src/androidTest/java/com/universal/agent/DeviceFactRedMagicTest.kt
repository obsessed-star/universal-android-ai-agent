package com.universal.agent
import android.app.UiAutomation
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.os.BatteryManager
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
class DeviceFactRedMagicTest {
    @Test fun allReadPhrasesAgainstTheDevice() {
        val i=InstrumentationRegistry.getInstrumentation()
        val ctx=i.targetContext
        assumeTrue(android.os.Build.MODEL=="NX799J" && InstrumentationRegistry.getArguments().getString("study")=="owned-device-facts")
        check(!ctx.getSystemService(android.app.KeyguardManager::class.java).isDeviceLocked)
        val cfg=SecureSettings(ctx)
        val priorText=cfg.groqTextFirst
        val priorCloud=cfg.cloudConsent
        Configurator.getInstance().uiAutomationFlags=UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES
        val device=UiDevice.getInstance(i)
        Configurator.getInstance().waitForIdleTimeout=450L
        fun awaitState(label:String,test:()->Boolean) {
            val end=SystemClock.elapsedRealtime()+8500L
            while(!test()) { check(SystemClock.elapsedRealtime()<end) { label }; SystemClock.sleep(115) }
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
            PhoneTask.Action.DEVICE_MODEL to "Bu cihaz tam olarak hangi model?",
            PhoneTask.Action.DEVICE_MODEL to "Telefonun model adı ne?",
            PhoneTask.Action.DEVICE_MODEL to "Bu telefonun tam modelini söyle.",
            PhoneTask.Action.DEVICE_MODEL to "Telefonumun modlei hangisi?",
            PhoneTask.Action.ANDROID_RELEASE to "Bu telefon Android kaç kullanıyor?",
            PhoneTask.Action.ANDROID_RELEASE to "Android kaç yüklü bu telefonda?",
            PhoneTask.Action.ANDROID_RELEASE to "Telefonda Android’in hangi versiyonu kurulu?",
            PhoneTask.Action.ANDROID_RELEASE to "Android süruum kaç bu cihazda?",
            PhoneTask.Action.ANDROID_PATCH_LEVEL to "Güvenlik yamasının tarihi kaçtır?",
            PhoneTask.Action.ANDROID_PATCH_LEVEL to "Android’in son yüklü güvenlik yaması hangi günden?",
            PhoneTask.Action.ANDROID_PATCH_LEVEL to "Telefonda kurulu güvenlik yaması ne tarihli?",
            PhoneTask.Action.ANDROID_PATCH_LEVEL to "Güvenlik yaamsının tarihi ne?",
            PhoneTask.Action.DEVICE_BRAND to "Bu telefonun markası ne?",
            PhoneTask.Action.DEVICE_BRAND to "Telefonum hangi marka?",
            PhoneTask.Action.DEVICE_BRAND to "Cihazın markasını bana söyle.",
            PhoneTask.Action.DEVICE_BRAND to "Telefonun makrası ne?"
        )
        fun expected(action:PhoneTask.Action):String? {
            val model = android.os.Build.MODEL
            val brand = android.os.Build.BRAND
            return when(action) {
                PhoneTask.Action.DEVICE_MODEL -> model
                PhoneTask.Action.DEVICE_BRAND -> "Telefon markası: " + brand
                PhoneTask.Action.ANDROID_RELEASE -> "Android sürümü: " + android.os.Build.VERSION.RELEASE
                PhoneTask.Action.ANDROID_PATCH_LEVEL -> {
                    val date = java.time.LocalDate.parse(android.os.Build.VERSION.SECURITY_PATCH)
                    val format = java.time.format.DateTimeFormatter.ofPattern("d MMMM uuuu",java.util.Locale.forLanguageTag("tr"))
                    "Android güvenlik yaması: " + date.format(format)
                }
                else -> null
            }
        }
        val allowed=cases.map { it.second }+"Beni erişebilirlik menüsüne götür."+"Telefon hakında sayfasını göster."

        val runs=TaskRunStore(ctx)
        val failures=mutableListOf<String>()
        cfg.groqTextFirst=false
        cfg.cloudConsent=false
        try {
            for ((action,goal) in cases) {
                ctx.startActivity(Intent(ctx,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                val input=By.pkg(ctx.packageName).clazz("android.widget.EditText").enabled(true)
                awaitState("Typed phrase") {
                    try {
                        val field=device.findObject(input) ?: return@awaitState false
                        val current=field.text
                        if(!current.isNullOrEmpty() && current !in allowed) error("Existing user draft preserved")
                        if(current!=goal) { field.text=goal; false } else true
                    } catch (_: StaleObjectException) { false }
                }
                assertEquals(TaskRouting.Route.DEVICE,TaskRouting.choose(goal,cfg.plannerReady,cfg.agentReady))
                val previous=runs.recent().firstOrNull()?.optString("runId")
                val value=expected(action)
                val calls=cfg.requests
                checkNotNull(device.wait(Until.findObject(By.desc("Görevi başlat").enabled(true)),4000)).click()
                awaitState("Fresh result") { !AgentState.running.value && runs.recent().firstOrNull()?.optString("runId")!=previous }
                val rec=runs.recent().first()
                val stable=value!=null && expected(action)==value
                val pass=stable && AgentState.status.value.contains(checkNotNull(value)) && rec.optString("result")=="SUCCESS" &&
                    cfg.requests==calls && rec.optInt("apiRequests",-1)==0 && device.currentPackageName==ctx.packageName
                i.sendStatus(2,Bundle().apply { putString("deviceFact",JSONObject().put("action",action.name).put("prompt",goal)
                    .put("pass",pass).put("stable",stable).put("result",rec.optString("result")).put("api",cfg.requests-calls).toString()) })
                if(!pass) failures+=goal
            }
        } finally {
            if(AgentState.running.value) i.runOnMainSync { AgentController.stop() }
            cfg.cloudConsent=priorCloud;cfg.groqTextFirst=priorText
        }
        assertTrue("Failed: $failures",failures.isEmpty())
    }
}