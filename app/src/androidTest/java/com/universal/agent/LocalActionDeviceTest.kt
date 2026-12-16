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

/** Opt-in check for an unlocked test phone. Never log UI contents, accept terms or place calls. */
@RunWith(AndroidJUnit4::class)
class LocalActionDeviceTest {
    @Test fun typedDeviceTasks() {
        val options = InstrumentationRegistry.getArguments()
        assumeTrue(options.getString("deviceTasks") == "yes")
        val i = InstrumentationRegistry.getInstrumentation()
        val ctx = i.targetContext
        val settings = SecureSettings(ctx)
        val store = TaskRunStore(ctx)
        val calls = settings.requests
        Configurator.getInstance().uiAutomationFlags = UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES
        val device = UiDevice.getInstance(i)
        val input = By.pkg(ctx.packageName).clazz("android.widget.EditText").enabled(true)
        fun awaitState(label: String, condition: () -> Boolean) {
            val end = SystemClock.elapsedRealtime() + 25000
            while (!condition()) {
                check(SystemClock.elapsedRealtime() < end) { label }
                Thread.sleep(120)
            }
        }
        fun home() {
            ctx.startActivity(Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            assertTrue(device.wait(Until.hasObject(input), 8000))
            awaitState("Service") { AgentAccessibilityService.instance?.agentInForeground() == true }
        }
        home()
        assumeTrue(!AgentState.running.value)
        val tests = linkedMapOf(
            LocalAction.RING_UP to "Telefonun zil sesini nasıl yükseltirim?",
            LocalAction.WHATSAPP_VIDEO to "WhatsApp'ta görüntülü arama nasıl yapılır?",
            LocalAction.FONT_OPEN to "Yazı boyutu ayarlarını aç",
            LocalAction.FONT_UP to "Yazıları bir kademe büyüt",
            LocalAction.MHRS to "MHRS'de randevu almayı adım adım anlat",
            LocalAction.LAB_RESULTS to "Tahlil sonuçlarıma nereden bakabilirim?"
        )
        val failed = mutableListOf<LocalAction>()
        fun fontScale() = Settings.System.getFloat(ctx.contentResolver, Settings.System.FONT_SCALE)
        val reversibleFont = options.getString("restoreFont") == "yes" && android.os.Build.MODEL == "NX799J" &&
            fontScale() == 1f
        var restore = false
        fun resetFont() {
            if (!restore) return
            val status = By.res("com.android.settings", "font_status")
            val sizeGroup = By.res("com.android.settings", "font_seek_bar")
            if (fontScale() != 1f) {
                check(device.wait(Until.hasObject(status.text("Büyük")), 5000)) { "Verify test font manually" }
                val previous = device.findObject(sizeGroup).findObject(By.desc("Varsayılan").clazz("android.widget.RadioButton"))
                check(previous.isClickable)
                previous.click()
                awaitState("Font restore") { fontScale() == 1f }
                check(device.wait(Until.hasObject(By.res("com.android.settings","font_status").text("Varsayılan")), 5000))
            }
            restore = false
        }
        try {
            for ((action, goal) in tests) {
                if (options.getString("only")?.split(",")?.contains(action.name) == false) continue
                assertEquals(TaskRouting.Route.DEVICE, TaskRouting.choose(goal, settings.plannerReady, settings.agentReady))
                assertEquals(listOf(LightStep.Local(action)), LightPlan.parse(goal))
                home()
                val previous = store.recent().firstOrNull()?.optString("runId")
                device.findObject(input).text = goal
                awaitState("Input") { device.findObject(input)?.text == goal }
                device.wait(Until.findObject(By.desc("Start task").enabled(true)), 3500).click()
                awaitState("Task or approval") {
                    AgentState.status.value.startsWith("Waiting for approval:") ||
                        (!AgentState.running.value && store.recent().firstOrNull()?.optString("runId") != previous)
                }
                val prompted = AgentState.status.value.startsWith("Waiting for approval:")
                if (prompted) {
                    val url = when (action) {
                        LocalAction.MHRS -> "https://mhrs.gov.tr/vatandas/"
                        LocalAction.LAB_RESULTS -> "https://enabiz.gov.tr/"
                        else -> null
                    }
                    val publicLink = url != null && options.getString("publicLinks") == "yes" &&
                        device.wait(Until.hasObject(By.pkg(ctx.packageName).textContains("\n$url\n")), 2500)
                    restore = action == LocalAction.FONT_UP && reversibleFont && fontScale() == 1f &&
                        device.currentPackageName == "com.android.settings" &&
                        device.wait(Until.hasObject(By.pkg(ctx.packageName).textContains("by one step? (default → large)")), 2500)
                    val button = if (publicLink || restore) "Approve action" else "Reject and stop"
                    device.wait(Until.findObject(By.pkg(ctx.packageName).text(button)), 3500).click()
                }
                awaitState("Result") { !AgentState.running.value && store.recent().firstOrNull()?.optString("runId") != previous }
                val report = store.recent().first()
                val result = report.getString("result")
                val verified = report.getInt("verifiedSteps")
                val status = AgentState.status.value
                val evidence = when (action) {
                    LocalAction.RING_UP -> prompted || (status.startsWith("Sound settings opened") &&
                        device.currentPackageName == "com.android.settings" && result == "HUMAN_INTERVENTION_REQUIRED") ||
                        status.contains("maximum") || status.contains("sabit")
                    LocalAction.WHATSAPP_VIDEO -> status.contains("WhatsApp") && device.currentPackageName == "com.whatsapp"
                    LocalAction.FONT_OPEN -> status.contains("settings opened") && device.currentPackageName == "com.android.settings"
                    LocalAction.FONT_UP -> prompted && device.currentPackageName == "com.android.settings" &&
                        (!reversibleFont || restore && fontScale() > 1f)
                    LocalAction.MHRS, LocalAction.LAB_RESULTS -> prompted && (options.getString("publicLinks") != "yes" ||
                        (status.contains("is open in Chrome") && device.currentPackageName == "com.android.chrome"))
                    else -> error("Unexpected request")
                }
                i.sendStatus(2, Bundle().apply { putString("probe", "$action result=$result steps=$verified prompt=$prompted evidence=$evidence api=${report.getInt("apiRequests")}") })
                assertEquals(calls, settings.requests)
                assertEquals(0, report.getInt("apiRequests"))
                val shouldComplete = action == LocalAction.FONT_OPEN || action == LocalAction.FONT_UP && reversibleFont
                if (!evidence || if (shouldComplete) result != "SUCCESS" || verified != 1
                    else result == "SUCCESS" || verified != 0) failed.add(action)
                resetFont()
                Thread.sleep(400)
            }
            assertTrue("Check $failed",failed.isEmpty())
        } finally {
            if (AgentState.running.value) i.runOnMainSync { AgentController.stop() }
            resetFont()
            home()
        }
    }
}
