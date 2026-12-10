package com.universal.agent

import android.app.UiAutomation
import android.content.Intent
import android.os.SystemClock
import android.provider.Settings
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Configurator
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import com.universal.agent.core.AgentController
import com.universal.agent.core.AgentState
import com.universal.agent.control.AgentAccessibilityService
import com.universal.agent.storage.SecureSettings
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OrbitSessionWorkflowTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val device by lazy {
        Configurator.getInstance().uiAutomationFlags = UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES
        UiDevice.getInstance(instrumentation)
    }
    private val task = "Ekran ayarlarını aç"
    private val consentPrompt = "Bu işlemi onayla"

    @Before fun prepare() {
        device.wakeUp()
        openOrbit()
        assertTrue("Complete initial setup before running on the test device", SecureSettings(context).setupDone)
        if (AgentAccessibilityService.instance == null) enableOrbitThroughSystemUi()
        instrumentation.runOnMainSync { AgentController.endAccessSession() }
        resetTask()
    }

    @After fun releaseSession() {
        instrumentation.runOnMainSync { AgentController.endAccessSession() }
    }

    @Test fun displaySettingsIsVerifiedTwentyTimesWithoutModelRequests() {
        val prefs = SecureSettings(context)
        val requests = prefs.requests
        repeat(20) { index ->
            assertTrue(device.wait(Until.hasObject(By.text("Default Access ⌄")), 5_000))
            val input = device.wait(Until.findObject(By.clazz("android.widget.EditText")), 5_000)
            assertNotNull("Task input", input)
            if (input.text != task) input.text = task
            val start = SystemClock.elapsedRealtime()
            click("Görevi başlat", description = true)
            verifyDisplay()
            println("Orbit display trial ${index + 1}: ${SystemClock.elapsedRealtime() - start} ms (test UI to verified state)")
            openOrbit()
        }
        assertEquals(requests, prefs.requests)
    }

    @Test fun supportedSettingsUseNoProviderEvenWithCloudSelected() {
        val prefs = SecureSettings(context)
        val requests = prefs.requests
        for (command in listOf("Telefonun ayarlarını aç", "Wi-Fi ayarlarını aç", "Bluetooth ayarlarını aç",
            "Depolama ayarlarını aç", "Uygulama ayarlarını aç")) {
            instrumentation.runOnMainSync { AgentController.start(context, command, cloud = true) }
            assertTrue(device.wait(Until.hasObject(By.pkg("com.android.settings").depth(0)), 5_000))
            val success = waitFor { !AgentState.running.value && AgentState.status.value.startsWith("Doğrulandı:") }
            assertTrue("$command: ${AgentState.status.value}", success)
            openOrbit()
        }
        assertEquals(requests, prefs.requests)
    }

    @Test fun humanModeCanRejectAndThenApproveTheSameWorkflow() {
        selectMode("Default Access", "Human-in-the-loop")
        click(task)
        click("Reddet ve durdur")
        assertTrue(waitFor { !AgentState.running.value && AgentState.status.value.contains("durduruldu") })
        assertEquals("com.universal.agent", device.currentPackageName)
        resetTask()
        click(task)
        click(consentPrompt)
        verifyDisplay()
        openOrbit()
        assertTrue(device.hasObject(By.text("Human-in-the-loop ⌄")))
    }

    @Test fun fullAccessSurvivesBackgroundAndMultipleTasksAndEndsFromUi() {
        selectMode("Default Access", "Full Access")
        click("Bu oturumda izin ver")
        repeat(2) {
            if (it > 0) resetTask()
            assertTrue(device.hasObject(By.text("Full Access ⌄")))
            click(task)
            verifyDisplay()
            openOrbit()
        }
        click("Oturumu bitir")
        assertTrue(device.wait(Until.hasObject(By.text("Default Access ⌄")), 4_000))
    }

    private fun enableOrbitThroughSystemUi() {
        context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        click("Orbit • Telefon kontrolü")
        val label = "Use Orbit • Telefon kontrolü"
        click(label)
        val turnOff = device.wait(Until.findObject(By.text("TURN OFF")), 1_500)
        if (turnOff != null) {
            turnOff.click()
            click(label)
        }
        val allow = device.wait(Until.findObject(By.res("android", "accessibility_permission_enable_allow_button")), 5_000)
        if (allow != null) allow.click()
        assertTrue("Orbit must be connected through Android Accessibility settings", waitFor { AgentAccessibilityService.instance != null })
        openOrbit()
    }

    private fun selectMode(current: String, target: String) {
        click("$current ⌄")
        click(target)
    }

    private fun resetTask() {
        click("Menüyü aç", description = true)
        click("＋  Yeni görev")
        assertTrue(device.wait(Until.hasObject(By.text("Neler yapalım?")), 5_000))
    }

    private fun verifyDisplay() {
        assertTrue("Android must display the intended Display settings page",
            device.wait(Until.hasObject(By.text("Brightness level")), 5_000))
        assertTrue(AgentState.status.value, waitFor {
            !AgentState.running.value && AgentState.status.value.startsWith("Doğrulandı: Ekran")
        })
    }

    private fun click(label: String, description: Boolean = false) {
        val node = device.wait(Until.findObject(if (description) By.desc(label) else By.text(label)), 5_000)
        assertNotNull(label, node)
        node.click()
    }

    private fun openOrbit() {
        context.startActivity(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP))
        assertTrue(device.wait(Until.hasObject(By.desc("Menüyü aç")), 6_000))
    }

    private fun waitFor(condition: () -> Boolean): Boolean {
        val end = SystemClock.elapsedRealtime() + 8_000
        while (!condition() && SystemClock.elapsedRealtime() < end) SystemClock.sleep(50)
        return condition()
    }
}
