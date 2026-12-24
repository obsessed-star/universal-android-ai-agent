package com.universal.agent

import android.app.UiAutomation
import android.content.Intent
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import com.universal.agent.control.AgentAccessibilityService
import com.universal.agent.core.AgentController
import com.universal.agent.core.AgentState
import com.universal.agent.storage.SecureSettings
import com.universal.agent.storage.TaskRunStore
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Requires an already configured device. No provider request, app approval or reward claim. */
@RunWith(AndroidJUnit4::class)
class AutoRoutingSmokeTest {
    @Test fun automaticRoutesStopAtDataApprovals() {
        val i = InstrumentationRegistry.getInstrumentation()
        val ctx = i.targetContext
        val settings = SecureSettings(ctx)
        assumeTrue(settings.setupDone && settings.directGroqPlanner && !AgentState.running.value)
        val calls = settings.requests
        val runs = TaskRunStore(ctx)
        Configurator.getInstance().uiAutomationFlags = UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES
        val device = UiDevice.getInstance(i)
        val input = By.pkg(ctx.packageName).clazz("android.widget.EditText").enabled(true)
        fun awaitState(label: String, condition: () -> Boolean) {
            val end = SystemClock.elapsedRealtime() + 18000
            while (!condition()) {
                check(SystemClock.elapsedRealtime() < end) { label }
                Thread.sleep(120)
            }
        }
        fun submit(goal: String) {
            device.wait(Until.findObject(input), 6000).text = goal
            awaitState("Typed command") { device.findObject(input)?.text == goal }
            device.wait(Until.findObject(By.desc("Start task").enabled(true)), 3000).click()
        }
        ctx.startActivity(Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        assertTrue(device.wait(Until.hasObject(input), 8000))
        awaitState("Accessibility service") { AgentAccessibilityService.instance != null }
        assertFalse(device.hasObject(By.textContains("Hafif mod")))
        assertFalse(device.hasObject(By.textContains("Groq agent")))
        try {
            val prior = runs.recent().firstOrNull()?.optString("runId")
            submit("Wi-Fi açık mı, sonra boş alanı göster")
            awaitState("Device task") { !AgentState.running.value && runs.recent().firstOrNull()?.optString("runId") != prior }
            val report = runs.recent().first()
            assertEquals("SUCCESS", report.getString("result"))
            assertEquals(2, report.getInt("verifiedSteps"))
            assertEquals(0, report.getInt("apiRequests"))
            submit("Wi-Fi açık olup olmadığını öğrenmek istiyorum ve dahili depolamamda ne kadar boş yer kaldığını öğrenmek istiyorum")
            awaitState("Text approval") { AgentState.status.value.contains("Waiting for approval: Zerage will send your command directly to the Groq API") }
            assertEquals(calls, settings.requests)
            i.runOnMainSync { AgentController.stop() }
            awaitState("Cancel") { !AgentState.running.value }
            submit("Chrome'da haber başlıklarını özetle")
            assertTrue("Scope approval", device.wait(Until.hasObject(By.text("Approve task")), 8000))
            device.findObject(By.text("Cancel")).click()
            device.wait(Until.findObject(By.text("Collect daily rewards")), 5000).click()
            assertTrue(device.wait(Until.hasObject(By.text("Collect rewards")), 5000))
            assertFalse(device.hasObject(By.text("Start locally")))
            device.findObject(By.text("Cancel")).click()
            assertEquals(calls, settings.requests)
        } finally {
            if (AgentState.running.value) i.runOnMainSync { AgentController.stop() }
        }
    }
}
