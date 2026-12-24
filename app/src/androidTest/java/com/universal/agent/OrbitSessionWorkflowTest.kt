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
import com.universal.agent.tools.AndroidToolExecutor
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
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
    private val runs by lazy { com.universal.agent.storage.TaskRunStore(context) }
    private var displayPrevious: String? = null
    private fun lastRun() = runs.recent().firstOrNull()?.optString("runId")
    private fun completed(previous: String?, expectedSteps: Int): Boolean {
        val record = runs.recent().firstOrNull() ?: return false
        return !AgentState.running.value && record.optString("runId") != previous &&
            record.optString("result") == "SUCCESS" && record.optInt("verifiedSteps") == expectedSteps &&
            record.optInt("apiRequests") == 0
    }
    private val consentPrompt = "Approve action"

    @Before fun prepare() {
        device.wakeUp()
        openOrbit(resetUi = true)
        assertTrue("Complete initial setup before running on the test device", SecureSettings(context).setupDone)
        if (AgentAccessibilityService.instance == null) enableOrbitThroughSystemUi()
        instrumentation.runOnMainSync { AgentController.endAccessSession() }
    }

    @After fun releaseSession() {
        instrumentation.runOnMainSync { AgentController.endAccessSession() }
    }

    @Test fun displaySettingsIsVerifiedTwentyTimesWithoutModelRequests() {
        val prefs = SecureSettings(context)
        val requests = prefs.requests
        repeat(20) { index ->
            assertTrue(device.wait(Until.hasObject(By.text("Default Access ⌄")), 5_000))
            val start = SystemClock.elapsedRealtime()
            submitDisplay()
            verifyDisplay()
            println("Zerage display trial ${index + 1}: ${SystemClock.elapsedRealtime() - start} ms (test UI to verified state)")
            openOrbit()
        }
        assertEquals(requests, prefs.requests)
    }

    @Test fun offlineRewardsAcceptFreeDiamondsAndBlockSpendingAndCheckout() {
        val fixturePackage = instrumentation.context.packageName
        val prefs = SecureSettings(context)
        val requests = prefs.requests
        instrumentation.runOnMainSync { AgentController.startRewardCollection(context, fixturePackage, cloudFallback = false) }

        val observedBoth = device.wait(Until.hasObject(By.text("Kupon bakiyesi: 5")), 20_000)
        assertTrue("Fixture balances were not updated: ${AgentState.status.value}", observedBoth)
        assertTrue(device.hasObject(By.text("Deneme elmas bakiyesi: 1")))
        assertTrue(AgentState.status.value, waitFor {
            !AgentState.running.value && AgentState.status.value.startsWith("Free reward observed")
        })
        val receipts = JSONObject(AgentState.debugTaskEvidence.value).getJSONArray("observedRewardDetails")
        assertEquals(receipts.toString(), 2, receipts.length())
        assertTrue(receipts.toString().contains("Günlük Kupon ×2"))
        assertTrue(receipts.toString().contains("Haftalık Kupon ×3"))
        assertEquals(requests, prefs.requests)

        click("Karışık test alanı")
        assertTrue(device.wait(Until.hasObject(By.text("Ücretsiz Elmas")), 5_000))
        val executor = AndroidToolExecutor(AgentAccessibilityService.instance!!, targetPackage = fixturePackage)
        fun attempt(label: String) = runBlocking { executor.execute("tap", JSONObject().put("id", label)) }

        for (label in listOf("1 Elmas harca", "Satın Al ₺19,99")) {
            val result = attempt(label)
            assertFalse(result.toString(), result.optBoolean("ok"))
            assertTrue(result.optString("error"), result.optString("error").contains("harcama"))
        }
        assertTrue(device.hasObject(By.text("Deneme elmas bakiyesi: 1")))
        assertTrue(device.hasObject(By.text("Deneme para işlemi: 0")))
        val free = attempt("Ücretsiz Elmas")
        assertTrue(free.toString(), free.optBoolean("accepted"))
        assertTrue(device.wait(Until.hasObject(By.text("Deneme elmas bakiyesi: 2")), 4_000))

        click("Ödeme test ekranını aç")
        assertTrue(device.wait(Until.hasObject(By.text("Satın almayı onayla")), 5_000))
        val checkout = attempt("Onayla")
        assertFalse(checkout.toString(), checkout.optBoolean("ok"))
        assertTrue(checkout.optString("error"), checkout.optString("error").contains("payment or diamond confirmation screen"))
        assertTrue(device.hasObject(By.text("Deneme para işlemi: 0")))
    }

    @Test fun groqFirstAsksBeforeSendingEvenAnExactlyRecognizedCommand() {
        val settings = SecureSettings(context)
        val storage = context.getSharedPreferences("settings", 0)
        val names = listOf("provider", "secret_groq", "iv_groq", "cloud_groq", "billing_groq")
        val before = storage.all.filterKeys { it in names }
        val requests = settings.requests
        try {
            settings.providerId = "groq"
            settings.saveKey("gsk_fixture_not_a_real_credential")
            settings.cloudConsent = true
            settings.billingConfirmed = true
            openOrbit(resetUi = true)
            var typed = false
            assertTrue("Task input ready after activity recreation", waitFor {
                if (typed) true else try {
                    val field = device.findObject(By.pkg(context.packageName).clazz("android.widget.EditText"))
                    if (field == null) false else {
                        field.text = "Pil yüzdesi kaç?"
                        typed = true
                        true
                    }
                } catch (_: androidx.test.uiautomator.StaleObjectException) {
                    false
                }
            })
            click("Start task", description = true)
            assertTrue(AgentState.status.value, waitFor {
                AgentState.status.value.contains("Waiting for approval: Zerage will send your command directly to the Groq API")
            })
            assertTrue(device.wait(Until.hasObject(By.textContains("Your screen stays private")), 5_000))
            assertEquals(requests, settings.requests)
            click("Reject and stop")
            assertTrue(waitFor { !AgentState.running.value })
            assertEquals(requests, settings.requests)
        } finally {
            if (AgentState.running.value) instrumentation.runOnMainSync { AgentController.stop() }
            storage.edit().apply {
                names.forEach { remove(it) }
                before.forEach { (name, value) ->
                    when (value) {
                        is String -> putString(name, value)
                        is Boolean -> putBoolean(name, value)
                    }
                }
            }.commit()
        }
    }

    @Test fun fontHelpExplainsWithoutChangingSettingsOrCallingGroq() {
        val requests = SecureSettings(context).requests
        val previous = lastRun()
        val fontScale = Settings.System.getFloat(context.contentResolver, Settings.System.FONT_SCALE, 1f)
        val input = device.wait(Until.findObject(By.clazz("android.widget.EditText")), 5_000)
        assertNotNull("Task input", input)
        input.text = "Telefonun yazı boyutunu nasıl büyütürüm?"
        click("Start task", description = true)
        assertTrue(device.wait(Until.hasObject(By.text("How to make text larger")), 5_000))
        assertTrue(device.hasObject(By.textContains("Move the slider to the right")))
        assertEquals(context.packageName, device.currentPackageName)
        assertEquals(fontScale, Settings.System.getFloat(context.contentResolver, Settings.System.FONT_SCALE, 1f), 0f)
        assertEquals(previous, lastRun())
        assertEquals(requests, SecureSettings(context).requests)
        click("OK")
    }

    @Test fun privateHealthHowToStaysInsideOrbit() {
        val requests = SecureSettings(context).requests
        val previous = lastRun()
        val input = device.wait(Until.findObject(By.clazz("android.widget.EditText")),5_000)
        assertNotNull(input)
        input.text = "Tahlil sonuçlarını nereden göreceğimi söyle"
        click("Start task", description = true)
        assertTrue(device.wait(Until.hasObject(By.text("How it works")),5_000))
        assertTrue(device.hasObject(By.textContains("Zerage hasn't read your health data.")))
        assertEquals(context.packageName,device.currentPackageName)
        assertEquals(previous,lastRun())
        assertEquals(requests,SecureSettings(context).requests)
        click("OK")
    }

    @Test fun typedAccessibilityMenuRequestsOpenSettingsWithoutEnablingServices() {
        val prefs = SecureSettings(context)
        val requests = prefs.requests
        val readServices = { Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) }
        val enabled = readServices()
        for (command in listOf("erişebilirlik menüsünü aç", "Erişilebilirlik menüsünü aç", "erisebilirlik menusunu ac", "Kusura bakma, erişilebilirlik ayarlarını aç, olur mu?")) {
            val previous = lastRun()
            val input = device.wait(Until.findObject(By.clazz("android.widget.EditText")), 5_000)
            assertNotNull("Task input", input)
            input.text = command
            click("Start task", description = true)
            assertTrue(command, device.wait(Until.hasObject(By.pkg("com.android.settings").depth(0)), 5_000))
            assertTrue("$command: ${AgentState.status.value}", waitFor { completed(previous, 1) })
            assertEquals(enabled, readServices())
            openOrbit()
        }
        assertEquals(requests, prefs.requests)
    }

    @Test fun supportedSettingsUseNoProviderEvenWithCloudSelected() {
        val prefs = SecureSettings(context)
        val requests = prefs.requests
        for (command in listOf("Telefonun ayarlarını aç", "Wi-Fi ayarlarını aç", "Bluetooth ayarlarını aç",
            "Depolama ayarlarını aç", "Uygulama ayarlarını aç")) {
            val previous = lastRun()
            instrumentation.runOnMainSync { AgentController.start(context, command, cloud = true) }
            assertTrue(device.wait(Until.hasObject(By.pkg("com.android.settings").depth(0)), 5_000))
            val success = waitFor { completed(previous, 1) }
            assertTrue("$command: ${AgentState.status.value}", success)
            openOrbit()
        }
        assertEquals(requests, prefs.requests)
    }

    @Test fun verifiedSettingsCanBeRecordedAndReplayedWithoutCallingAModel() {
        val prefs = SecureSettings(context)
        val requests = prefs.requests
        openWorkflowLibrary()
        click("Start recording")
        for (command in listOf("Ekran ayarlarını aç", "Wi-Fi ayarlarını aç")) {
            val previous = lastRun()
            instrumentation.runOnMainSync { AgentController.start(context, command, cloud = true) }
            assertTrue(AgentState.status.value, waitFor { completed(previous, 1) })
            openOrbit()
        }
        openWorkflowLibrary()
        val input = device.wait(Until.findObject(By.clazz("android.widget.EditText")), 5_000)
        assertNotNull("Workflow name field", input)
        val name = "Zerage workflow acceptance ${SystemClock.elapsedRealtime()}"
        input.text = name
        click("Save")
        assertTrue(device.wait(Until.hasObject(By.text(name)), 5_000))
        // Replay the saved data through the same runtime that serves the library.
        val saved = com.universal.agent.storage.WorkflowStore(context).list().single { it.name == name }
        try {
            assertEquals(listOf("display", "wifi"), saved.sections)
            click("Close")
            val previous = lastRun()
            instrumentation.runOnMainSync { AgentController.startWorkflow(context, saved) }
            assertTrue(AgentState.status.value, waitFor { completed(previous, 2) })
            assertEquals(requests, prefs.requests)
        } finally {
            com.universal.agent.storage.WorkflowStore(context).delete(saved.id)
        }
    }

    @Test fun humanModeCanRejectAndThenApproveTheSameWorkflow() {
        selectMode("Default Access", "Human-in-the-loop")
        submitDisplay()
        click("Reject and stop")
        assertTrue(waitFor { !AgentState.running.value && AgentState.status.value.contains("durduruldu") })
        assertEquals("com.universal.agent", device.currentPackageName)
        submitDisplay()
        click(consentPrompt)
        verifyDisplay()
        openOrbit()
        assertTrue(device.hasObject(By.text("Human-in-the-loop ⌄")))
    }

    @Test fun humanCanCorrectAnAllowedDestinationWithoutClaimingOriginalGoal() {
        selectMode("Default Access", "Human-in-the-loop")
        submitDisplay()
        repeat(3) { click("Next screen") }
        assertTrue(device.hasObject(By.text("Wi-Fi")))
        click(consentPrompt)
        assertTrue(device.wait(Until.hasObject(By.desc("Internet")), 5_000))
        assertTrue(AgentState.status.value, waitFor {
            !AgentState.running.value && AgentState.status.value.contains("you changed the destination")
        })
        assertFalse(AgentState.status.value.startsWith("Verified: Display"))
    }

    @Test fun directAndroidIntentBaselineUsesTheSameExpectedDisplayPage() {
        repeat(5) {
            val start = SystemClock.elapsedRealtime()
            context.startActivity(Intent(Settings.ACTION_DISPLAY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
            assertTrue(device.wait(Until.hasObject(By.text("Brightness level")), 5_000))
            println("Zerage direct intent trial ${it + 1}: ${SystemClock.elapsedRealtime() - start} ms")
            openOrbit()
        }
    }

    @Test fun fullAccessSurvivesBackgroundAndMultipleTasksAndEndsFromUi() {
        selectMode("Default Access", "Full Access")
        click("Allow for this session")
        repeat(2) {
            assertTrue(device.hasObject(By.text("Full Access ⌄")))
            submitDisplay()
            verifyDisplay()
            openOrbit()
        }
        click("End session")
        assertTrue(device.wait(Until.hasObject(By.text("Default Access ⌄")), 4_000))
    }

    private fun enableOrbitThroughSystemUi() {
        AospAccessibilityTestSetup.connect(context, device)
        openOrbit()
    }

    private fun selectMode(current: String, target: String) {
        click("$current ⌄")
        click(target)
    }

    private fun openWorkflowLibrary() {
        click("Open menu", description = true)
        click("Workflows")
        assertTrue(device.wait(Until.hasObject(By.text("Local workflows")), 5_000))
    }

    private fun submitDisplay() {
        val input = device.wait(Until.findObject(By.clazz("android.widget.EditText")), 5_000)
        assertNotNull("Task input", input)
        if (input.text != task) input.text = task
        displayPrevious = lastRun()
        click("Start task", description = true)
    }

    private fun verifyDisplay() {
        assertTrue("Android must display the intended Display settings page",
            device.wait(Until.hasObject(By.text("Brightness level")), 5_000))
        assertTrue(AgentState.status.value, waitFor {
            completed(displayPrevious, 1)
        })
    }

    private fun click(label: String, description: Boolean = false) {
        val node = device.wait(Until.findObject(if (description) By.desc(label) else By.text(label)), 5_000)
        assertNotNull(label, node)
        node.click()
    }

    private fun openOrbit(resetUi: Boolean = false) {
        val flags = if (resetUi) Intent.FLAG_ACTIVITY_CLEAR_TASK else Intent.FLAG_ACTIVITY_SINGLE_TOP
        context.startActivity(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or flags))
        assertTrue(device.wait(Until.hasObject(By.desc("Open menu")), 6_000))
    }

    private fun waitFor(condition: () -> Boolean): Boolean {
        val end = SystemClock.elapsedRealtime() + 8_000
        while (!condition() && SystemClock.elapsedRealtime() < end) SystemClock.sleep(50)
        return condition()
    }
}
