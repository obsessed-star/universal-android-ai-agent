package com.universal.agent
import android.app.UiAutomation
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
class EverydayDeviceTest {
    @Test fun typedCommandsOnDisposableAndroid() {
        val instrument = InstrumentationRegistry.getInstrumentation()
        val ctx = instrument.targetContext
        val args = InstrumentationRegistry.getArguments()
        assumeTrue(Build.MODEL.startsWith("Android SDK") && Build.HARDWARE in setOf("ranchu","goldfish")
            && args.getString("orbitDisposable") == "yes")
        val settings = SecureSettings(ctx)
        assertFalse(settings.plannerReady)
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
            Triple("timer","Doksan saniyelik zamnlayıcı başlat.","90 seconds")
        )
        val only = args.getString("everyday")?.split(",")
        settings.setupDone = true
        try {
            ui.wakeUp()
            AospAccessibilityTestSetup.connect(ctx,ui)
            for ((id,command,label) in cases) {
                if (only != null && id !in only) continue
                ctx.startActivity(Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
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
                    else -> (code == "SUCCESS" || code == "HUMAN_INTERVENTION_REQUIRED") && status.contains(label,true)
                }
                val pass = finished && switches() == startSwitches && settings.requests == initialRequest &&
                    record?.optInt("apiRequests",-1) == 0 && accepted &&
                    // Missing trusted timer handler may stop before asking, which must fail the timer test.
                    (!wantsDialog || reviewSeen)
                instrument.sendStatus(2,Bundle().apply { putString("orbitEveryday",JSONObject().put("id",id)
                    .put("status",status).put("result",code).put("approval",reviewSeen).put("pass",pass)
                    .put("settingsUnchanged",switches()==startSwitches).put("package",ui.currentPackageName).toString()) })
                if (!pass) failures += id
                if (AgentState.running.value) instrument.runOnMainSync { AgentController.stop() }
            }
            assertTrue("Failed cases: $failures",failures.isEmpty())
        } finally {
            if (AgentState.running.value) instrument.runOnMainSync { AgentController.stop() }
            settings.setupDone = initialSetup
        }
    }
}
