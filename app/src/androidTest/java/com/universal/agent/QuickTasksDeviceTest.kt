package com.universal.agent

import android.app.UiAutomation
import android.content.Intent
import android.net.wifi.WifiManager
import android.os.Bundle
import android.app.usage.StorageStatsManager
import android.os.storage.StorageManager
import android.os.SystemClock
import android.text.format.Formatter
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import com.universal.agent.control.AgentAccessibilityService
import com.universal.agent.core.AgentState
import com.universal.agent.storage.SecureSettings
import com.universal.agent.storage.TaskRunStore
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Requires completed setup and the Zerage service. Only reads two device facts. */
@RunWith(AndroidJUnit4::class)
class QuickTasksDeviceTest {
    @Test fun cancellationAndTwoReadOnlyCommands() {
        val i = InstrumentationRegistry.getInstrumentation()
        val ctx = i.targetContext
        val settings = SecureSettings(ctx)
        assumeTrue(settings.setupDone && !AgentState.running.value)
        Configurator.getInstance().uiAutomationFlags = UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES
        val device = UiDevice.getInstance(i)
        val calls = settings.requests
        val runs = TaskRunStore(ctx)
        fun lastId() = runs.recent().firstOrNull()?.getString("runId")
        fun await(label: String, condition: () -> Boolean) {
            val deadline = SystemClock.elapsedRealtime() + 18000
            while (!condition()) {
                check(SystemClock.elapsedRealtime() < deadline) { label }
                Thread.sleep(100)
            }
        }
        fun press(label: String) {
            val selector = By.pkg(ctx.packageName).text(label).enabled(true)
            val text = checkNotNull(device.wait(Until.findObject(selector), 6000)) { label }
            // Some Compose versions expose the label as a child of the touch target.
            val button = generateSequence(text) { it.parent }.first { it.isClickable && it.isEnabled }
            val height = button.visibleBounds.height() / ctx.resources.displayMetrics.density
            assertTrue("Touch target below 48 dp for $label", height >= 48f)
            button.click()
        }
        val open = "Choose a quick task"
        ctx.startActivity(Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        await("Zerage service") { AgentAccessibilityService.instance != null }
        val previous = lastId()
        press(open)
        press("Cancel")
        assertTrue(device.wait(Until.hasObject(By.text(open)), 4000))
        assertFalse(AgentState.running.value)
        assertEquals(previous, lastId())
        assertEquals(calls, settings.requests)

        val wifi = checkNotNull(ctx.applicationContext.getSystemService(WifiManager::class.java))
        val storage = checkNotNull(ctx.getSystemService(StorageStatsManager::class.java))
        val english = ctx.createConfigurationContext(android.content.res.Configuration().apply { setLocale(java.util.Locale.ENGLISH) })
        fun space() = Formatter.formatShortFileSize(english, storage.getFreeBytes(StorageManager.UUID_DEFAULT))
        for ((label, goal) in listOf(
            "Is Wi-Fi on?" to "Wi-Fi açık mı?",
            "How much storage is free?" to "Telefonumda ne kadar boş yer var?"
        )) {
            val prior = lastId()
            press(open)
            val before = space()
            press(label)
            await("Missing result for $goal") { !AgentState.running.value && lastId() != prior }
            val report = runs.recent().first()
            val result = AgentState.status.value
            val matched = if (goal.startsWith("Wi-Fi")) {
                val expected = when (wifi.wifiState) {
                    WifiManager.WIFI_STATE_ENABLED -> "Wi-Fi is on"
                    WifiManager.WIFI_STATE_DISABLED -> "Wi-Fi is off"
                    WifiManager.WIFI_STATE_ENABLING -> "Wi-Fi is turning on"
                    WifiManager.WIFI_STATE_DISABLING -> "Wi-Fi is turning off"
                    else -> error("Wi-Fi unavailable")
                }
                result.startsWith(expected)
            } else listOf(before, space()).any { result.contains("Internal storage: $it free") }
            val row = JSONObject().put("goal", goal).put("matched", matched)
                .put("ms", report.getLong("durationMs")).put("result", report.getString("result"))
                .put("api", report.getInt("apiRequests")).put("steps", report.getInt("verifiedSteps"))
            i.sendStatus(2, Bundle().apply { putString("quick", row.toString()) })
            assertEquals(goal, AgentState.lastCommand.value)
            assertTrue("Unexpected readback for $goal", matched)
            assertTrue(device.wait(Until.hasObject(By.pkg(ctx.packageName).text(result)), 4000))
            assertEquals("SUCCESS", report.getString("result"))
            assertEquals(1, report.getInt("verifiedSteps"))
            assertEquals(0, report.getInt("apiRequests"))
            assertEquals(calls, settings.requests)
        }
    }
}
