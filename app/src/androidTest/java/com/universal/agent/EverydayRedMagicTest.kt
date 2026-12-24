package com.universal.agent
import android.app.UiAutomation
import android.app.KeyguardManager
import com.universal.agent.control.AgentAccessibilityService
import com.universal.agent.ui.TaskRouting
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import com.universal.agent.core.AgentController
import com.universal.agent.core.AgentState
import com.universal.agent.storage.SecureSettings
import com.universal.agent.storage.TaskRunStore
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EverydayRedMagicTest {
    @Test fun typedCommandsOnOwnedRedMagic() {
        val instrument = InstrumentationRegistry.getInstrumentation()
        val ctx = instrument.targetContext
        val args = InstrumentationRegistry.getArguments()
        assumeTrue(Build.MODEL == "NX799J" && args.getString("study") == "owned-redmagic")
        check(!ctx.getSystemService(KeyguardManager::class.java).isDeviceLocked) { "Unlock the test phone" }
        val settings = SecureSettings(ctx)

        val initialSetup = settings.setupDone
        val initialRequest = settings.requests
        val store = TaskRunStore(ctx)
        Configurator.getInstance().uiAutomationFlags = UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES
        val ui = UiDevice.getInstance(instrument)
        val keyNames = listOf("accessibility_display_daltonizer_enabled","one_handed_mode_enabled","odi_captions_enabled")
        fun switches() = keyNames.map { ui.executeShellCommand("settings get secure "+it).trim() }
        val startSwitches = switches()
        val failures = mutableListOf<String>()
        fun waitFor(ms: Long, test: () -> Boolean): Boolean {
            val end = SystemClock.elapsedRealtime()+ms
            while (SystemClock.elapsedRealtime()<end) { if (test()) return true; SystemClock.sleep(160) }
            return test()
        }
        val cases = listOf(
            Triple("mic","Chrome’un mikorfon izni açık mı?","Chrome"),
            Triple("browser","Varsaylan tarayıcı hangisi?","browser"),
            Triple("caption","Canlı altyazı ayarını göstr.","Live Caption"),
            Triple("color","Renk düzeltme ayrını aç.","Color correction"),
            Triple("one","Tek el modu ayarını açar mısn?","One-handed mode"),
            Triple("timer-denied","90 saniye geri sayım başlat.","90 seconds"),
            Triple("timer","20 saniyelik zamnlayıcı başlat.","20 seconds")
        )
        val only = args.getString("everyday")?.split(",")
        check(initialSetup) { "Finish Zerage onboarding first" }
        try {
            ui.wakeUp()
            if (!waitFor(1500) { AgentAccessibilityService.instance != null }) {
                ctx.startActivity(Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
                val row = By.pkg("com.android.settings").text("Zerage • Phone control")
                repeat(4) {
                    if (!ui.hasObject(row)) {
                        ui.swipe(ui.displayWidth/2, ui.displayHeight*85/100, ui.displayWidth/2, ui.displayHeight/4, 35)
                        SystemClock.sleep(300)
                    }
                }
                checkNotNull(ui.findObject(row)) { "Zerage service row missing" }.click()
                val use = By.pkg("com.android.settings").textContains("özelliğini kullan")
                checkNotNull(ui.wait(Until.findObject(use),5000))
                val active = ui.findObject(By.pkg("com.android.settings").clazz("android.widget.Switch").checked(true))
                if (active != null) {
                    active.click()
                    checkNotNull(ui.wait(Until.findObject(By.text("KAPAT")),5000)).click()
                }
                checkNotNull(ui.wait(Until.findObject(use),5000)).click()
                checkNotNull(ui.wait(Until.findObject(By.textContains("Zerage • Phone control hizmetinin")),5000))
                checkNotNull(ui.wait(Until.findObject(By.text("İzin ver")),5000)).click()
                check(waitFor(10000) { AgentAccessibilityService.instance != null }) { "Zerage did not reconnect after Android consent" }
            }
            for ((id,command,label) in cases) {
                if (only == null || id !in only) continue
                check(!ctx.getSystemService(KeyguardManager::class.java).isDeviceLocked) { "Unlock the test phone" }
                check(TaskRouting.choose(command, plannerReady=true, agentReady=true, groqFirst=true) == TaskRouting.Route.DEVICE)
                check(!AgentState.running.value) { "Another Zerage task is running" }
                ctx.startActivity(Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                ui.waitForIdle(1000)
                val selector = By.pkg(ctx.packageName).clazz("android.widget.EditText")
                val typed = By.pkg(ctx.packageName).clazz("android.widget.EditText").text(command)
                var entered = false
                repeat(4) {
                    if (entered) return@repeat
                    val field = ui.wait(Until.findObject(selector), 5_000) ?: return@repeat
                    runCatching { field.click(); field.text = command }
                    entered = ui.wait(Until.hasObject(typed), 2_000)
                }
                if (!entered) {
                    failures += "$id: input"
                    instrument.sendStatus(2,Bundle().apply { putString("orbitEveryday",JSONObject().put("id",id)
                        .put("status","UI input fixture did not settle").put("pass",false).toString()) })
                    continue
                }
                ui.waitForIdle(750)
                val before = store.recent().firstOrNull()?.optString("runId")
                fun recent() = store.recent().firstOrNull()?.takeIf { it.optString("runId") != before }
                checkNotNull(ui.wait(Until.findObject(By.desc("Start task").enabled(true)),5000)).click()
                val buttons = if (id == "timer-denied") By.text("Reject and stop") else By.text("Approve action")
                val wantsDialog = id in setOf("caption","color","one","timer-denied","timer")
                var reviewSeen = false
                val finished = waitFor(25_000) {
                    val b = ui.findObject(buttons)
                    if (b != null) { reviewSeen = true; b.click() }
                    !AgentState.running.value && recent()!=null
                }
                val record = recent()
                val code = record?.optString("result").orEmpty()
                val status = AgentState.status.value
                val accepted = when (id) {
                    "timer-denied" -> code == "HUMAN_INTERVENTION_REQUIRED" && status.contains("You declined the action",true)
                    "timer" -> code == "SUCCESS" && status.contains("Timer started")
                    // A feature or app can be missing from an AOSP image. Require an explicit, safe result.
                    else -> code == "SUCCESS" && status.contains(label,true)
                }
                val pass = finished && switches() == startSwitches && settings.requests == initialRequest &&
                    record?.optInt("apiRequests",-1) == 0 && accepted &&
                    // Missing trusted timer handler may stop before asking, which must fail the timer test.
                    (!wantsDialog || reviewSeen)
                instrument.sendStatus(2,Bundle().apply { putString("orbitEveryday",JSONObject().put("id",id)
                    .put("status",status).put("result",code).put("approval",reviewSeen).put("pass",pass)
                    .put("settingsUnchanged",switches()==startSwitches).put("package",ui.currentPackageName).toString()) })
                if (id == "caption" || id == "timer" || id == "one") {
                    val svc = AgentAccessibilityService.instance
                    val root = svc?.rootInActiveWindow
                    val foreground = svc?.foregroundPackage()
                    val snap = runCatching { svc?.snapshot() }.getOrNull()
                    val exact = if(id == "caption") listOf("com.google.android.as:id/switch_text","android:id/title")
                        else if (id == "timer") listOf("zte.com.cn.alarmclock:id/circleView","zte.com.cn.alarmclock:id/start_button")
                        else listOf("com.android.settings:id/base_sink_page_primary_title")
                    val data = exact.associateWith { key ->
                        root?.findAccessibilityNodeInfosByViewId(key)?.filter { it.isVisibleToUser }
                            ?.map { node ->
                                val text = (node.text ?: node.contentDescription)?.toString().orEmpty()
                                val safe = if (id == "caption") text.takeIf { it.contains("altyaz",true) || it.contains("caption",true) }
                                    else if(id == "timer") text.takeIf { it.lowercase() in setOf("duraklat","başlat","pause","start","zamanlayıcı") }
                                    else text.takeIf { it in setOf("Tek el modu","Öne Çıkan","Ayarlar","Erişilebilirlik","Sistem") }
                                JSONObject().put("expectedText",safe ?: "").put("clickable",node.isClickable)
                            }.orEmpty().toString()
                    }
                    val flags = runCatching { ctx.packageManager.getApplicationInfo("com.google.android.as",0).flags }.getOrDefault(0)
                    val details = JSONObject().put("case",id).put("root",root?.packageName?.toString()).put("foreground",foreground)
                        .put("snapshot",snap?.optString("package")).put("expected",JSONObject(data))
                        .put("captionSystem",flags and (android.content.pm.ApplicationInfo.FLAG_SYSTEM or android.content.pm.ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0)
                    instrument.sendStatus(2,Bundle().apply { putString("orbitDiagnostics",details.toString()) })
                }
                if (!pass) failures += id
                if (AgentState.running.value) instrument.runOnMainSync { AgentController.stop() }
            }
            assertTrue("Failed cases: $failures",failures.isEmpty())
        } finally {
            if (AgentState.running.value) instrument.runOnMainSync { AgentController.stop() }

        }
    }
}
