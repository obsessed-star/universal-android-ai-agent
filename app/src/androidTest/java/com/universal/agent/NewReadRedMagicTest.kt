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
class NewReadRedMagicTest {
    @Test fun allReadPhrasesAgainstTheDevice() {
        val i=InstrumentationRegistry.getInstrumentation()
        val ctx=i.targetContext
        assumeTrue(android.os.Build.MODEL=="NX799J" && InstrumentationRegistry.getArguments().getString("study")=="owned-new-read")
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
            PhoneTask.Action.AUTO_ROTATE_STATUS to "Telefonu çevirdiğimde ekran kendi kendine döner mi?",
            PhoneTask.Action.AUTO_ROTATE_STATUS to "Telefonu yan yatırınca ekran da dönecek mi?",
            PhoneTask.Action.AUTO_ROTATE_STATUS to "Telefonu cevirince ekran da doner mi?",
            PhoneTask.Action.AUTO_BRIGHTNESS_STATUS to "Ekran ışığını telefon kendi mi ayarlıyor?",
            PhoneTask.Action.AUTO_BRIGHTNESS_STATUS to "Parlaklığı telefon kendi kendine ayarlıyor mu?",
            PhoneTask.Action.AUTO_BRIGHTNESS_STATUS to "Ekran parlakligini telefon kendisi mi ayarliyor?",
            PhoneTask.Action.CHARGE_STATUS to "Prize takılı ama gerçekten şarj oluyor mu?",
            PhoneTask.Action.CHARGE_STATUS to "Kablo bağlıyken pil dolmaya devam ediyor mu?",
            PhoneTask.Action.CHARGE_STATUS to "Telefon sarjda ama pil doluyor mu?",
            PhoneTask.Action.RINGER_MODE_STATUS to "Telefonun zil modu sessiz mi yoksa titreşimde mi?",
            PhoneTask.Action.RINGER_MODE_STATUS to "Bu telefon zil çalacak mı yoksa titreşimde mi?",
            PhoneTask.Action.RINGER_MODE_STATUS to "Telefonun zil modu sessiz mi yoksa titresimde mi?",
            PhoneTask.Action.SCREEN_TIMEOUT_STATUS to "Ekran boşta kalınca kaç saniyede kararıyor?",
            PhoneTask.Action.SCREEN_TIMEOUT_STATUS to "Telefona dokunmazsam ekran ne kadar sürede kapanır?",
            PhoneTask.Action.SCREEN_TIMEOUT_STATUS to "Ekran bosta kalinca kac saniyede karariyor?",
            PhoneTask.Action.AUTO_CLOCK_STATUS to "Telefon saati kendiliğinden mi ayarlanıyor?",
            PhoneTask.Action.AUTO_CLOCK_STATUS to "Saatini telefon kendi kendine mi ayarlıyor?",
            PhoneTask.Action.AUTO_CLOCK_STATUS to "Telefon saati kendiliginden mi ayarlaniyor?"
        )
        val cr=ctx.contentResolver
        val audio=ctx.getSystemService(AudioManager::class.java)
        fun expected(action:PhoneTask.Action):String? {
            return when(action) {
                PhoneTask.Action.AUTO_ROTATE_STATUS -> DisplayPreferences.rotationLabel(Settings.System.getInt(cr,Settings.System.ACCELEROMETER_ROTATION,-1))
                PhoneTask.Action.AUTO_BRIGHTNESS_STATUS -> DisplayStatus.summary(Settings.System.getInt(cr,Settings.System.SCREEN_BRIGHTNESS_MODE,-1),null,false)
                PhoneTask.Action.AUTO_CLOCK_STATUS -> DeviceClock.automaticPreferenceLabel(Settings.Global.getInt(cr,Settings.Global.AUTO_TIME,-1),false)
                PhoneTask.Action.RINGER_MODE_STATUS -> AudioStatus.ringer(audio.ringerMode)
                PhoneTask.Action.SCREEN_TIMEOUT_STATUS -> DisplayPreferences.timeoutLabel(Settings.System.getLong(cr,Settings.System.SCREEN_OFF_TIMEOUT,-1))
                PhoneTask.Action.CHARGE_STATUS -> {
                    val b=ctx.registerReceiver(null,IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                    BatteryStatus.chargingText(b?.getIntExtra(BatteryManager.EXTRA_STATUS,-1) ?: -1,
                        b?.getIntExtra(BatteryManager.EXTRA_PLUGGED,-1) ?: -1)
                }
                else -> null
            }
        }
        val allowed=cases.map { it.second } + listOf("Hafiza ayarini ac hele","Hafıza ayarını aç hele.")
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
                i.sendStatus(2,Bundle().apply { putString("newReadDevice",JSONObject().put("action",action.name).put("prompt",goal)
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