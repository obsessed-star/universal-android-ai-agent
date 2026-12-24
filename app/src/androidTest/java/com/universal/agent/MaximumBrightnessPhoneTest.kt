package com.universal.agent

import android.os.Build
import android.content.Intent
import android.os.SystemClock
import android.provider.Settings
import android.app.UiAutomation
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Configurator
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import com.universal.agent.control.AgentAccessibilityService
import com.universal.agent.core.AgentState
import com.universal.agent.storage.TaskRunStore
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MaximumBrightnessPhoneTest {
    private fun connectRedMagic(context: android.content.Context, device: UiDevice) {
        if (AgentAccessibilityService.instance != null) return
        context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        val orbit = By.pkg("com.android.settings").textStartsWith("Zerage")
        repeat(4) {
            if (!device.hasObject(orbit)) {
                device.swipe(device.displayWidth / 2, device.displayHeight * 85 / 100,
                    device.displayWidth / 2, device.displayHeight / 4, 35)
                SystemClock.sleep(300)
            }
        }
        checkNotNull(device.wait(Until.findObject(orbit), 4500)).click()
        check(device.wait(Until.hasObject(By.pkg("com.android.settings").textStartsWith("Use Zerage")), 5500))
        val switch = By.pkg("com.android.settings").clazz("android.widget.Switch")
        val control = checkNotNull(device.wait(Until.findObject(switch), 4000))
        if (control.isChecked) {
            control.click()
            check(device.wait(Until.hasObject(By.textStartsWith("Turn off Zerage")), 5000))
            checkNotNull(device.findObject(By.text("TURN OFF"))).click()
            check(device.wait(Until.hasObject(switch.checked(false)), 5000))
        }
        checkNotNull(device.wait(Until.findObject(By.pkg("com.android.settings").textStartsWith("Use Zerage")), 4500)).click()
        check(device.wait(Until.hasObject(By.textStartsWith("Allow Zerage")), 5000))
        checkNotNull(device.wait(Until.findObject(By.text("Allow")), 4500)).click()
    }

    @Test fun unmatchedAppMenuOffersGroqExecution() {
        val i=InstrumentationRegistry.getInstrumentation()
        assumeTrue(Build.MODEL=="NX799J" && InstrumentationRegistry.getArguments().getString("orbitPilot")=="redmagic")
        val c=i.targetContext
        val app=c.packageName
        Configurator.getInstance().uiAutomationFlags=UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES
        Configurator.getInstance().waitForIdleTimeout=350L
        val d=UiDevice.getInstance(i)
        assertFalse(AgentState.running.value)
        connectRedMagic(c,d)
        val execute = InstrumentationRegistry.getArguments().getString("executeMenu") == "yes"
        val inferApp = InstrumentationRegistry.getArguments().getString("inferApp") == "yes"
        val calculator = "com.google.android.calculator"
        val goal = if (inferApp) "I would like to see the sine and cosine keys" else if (execute) "I need to see the sine and cosine keys in Calculator"
            else "In Calculator, open the scientific keypad"
        fun key(id:String,label:String):Boolean = d.hasObject(By.res(calculator,id)) ||
            d.hasObject(By.pkg(calculator).text(label)) || d.hasObject(By.pkg(calculator).desc(label))
        if (execute) {
            val launch = checkNotNull(c.packageManager.getLaunchIntentForPackage(calculator))
            c.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            assertTrue(d.wait(Until.hasObject(By.pkg(calculator).depth(0)),10000))
            val formula = checkNotNull(d.findObject(By.res(calculator,"formula"))) { "No safe calculator preflight" }
            assertTrue("Calculator contains no entered data",formula.text.orEmpty().isBlank())
            assertFalse("Calculator history is not open",d.hasObject(By.res(calculator,"history_recycler_view")))
        }
        assertNull(com.universal.agent.core.LightPlan.parse(goal))
        d.executeShellCommand("am start -n $app/.MainActivity")
        val input=By.pkg(app).clazz("android.widget.EditText")
        val field=checkNotNull(d.wait(Until.findObject(input),18000))
        assertTrue("Unrelated draft left alone",field.text.orEmpty() in setOf("",goal,"full brightness","minimum brightness","Type a request","Ask Zerage"))
        field.text=goal
        assertTrue(d.wait(Until.hasObject(By.pkg(app).clazz("android.widget.EditText").text(goal)),7000))
        checkNotNull(d.wait(Until.findObject(By.pkg(app).desc("Start task").enabled(true)),6000)).click()
        try {
            assertTrue("Text-only approval not shown",d.wait(Until.hasObject(By.pkg(app).textContains("send your command directly to the Groq API")),15000))
            checkNotNull(d.wait(Until.findObject(By.pkg(app).text("Approve action")),4000)).click()
            val scope=d.wait(Until.findObject(By.pkg(app).text("Continue with Groq")),65000)
            assertNotNull("No separate app approval: "+AgentState.status.value,scope)
            assertTrue(d.hasObject(By.pkg(app).textContains("No built-in task matched")))
            if (inferApp) assertTrue("Qwen inferred Calculator without an app name",d.hasObject(By.pkg(app).text("App: Calculator")))
            if (!execute) {
                i.sendStatus(2, android.os.Bundle().apply { putString("groqHandoff", "Qwen offered separately approved in-app execution; no app screen data sent") })
                checkNotNull(d.findObject(By.pkg(app).text("Cancel"))).click()
            } else {
                assertTrue("Only the Calculator scope is approved", d.hasObject(By.pkg(app).text("App: Calculator")))
                val reports=TaskRunStore(c)
                val previous=reports.recent().firstOrNull()?.optString("runId")
                checkNotNull(scope).click()
                val end=SystemClock.elapsedRealtime()+85000
                while(SystemClock.elapsedRealtime()<end &&
                    (AgentState.running.value || reports.recent().firstOrNull()?.optString("runId")==previous)) SystemClock.sleep(140)
                assertFalse("Scope did not finish",AgentState.running.value)
                val report=reports.recent().first()
                assertNotEquals("A separate scoped run must finish",previous,report.optString("runId"))
                assertEquals(AgentState.status.value,"SUCCESS",report.optString("result"))
                assertEquals("qwen/qwen3.8-27b",report.optString("model"))
                assertTrue("Scientific keys independently visible",d.currentPackageName==calculator &&
                    key("fun_sin","sin") && key("fun_cos","cos"))
                i.sendStatus(2, android.os.Bundle().apply { putString("groqHandoff", "Qwen completed the unmatched request; native sine and cosine keys verified") })
            }
        } finally {
            if(AgentState.running.value)com.universal.agent.core.AgentController.stop()
        }
    }

    @Test fun fullBrightnessCommitsAndVerifies() {
        val i = InstrumentationRegistry.getInstrumentation()
        assumeTrue(Build.MODEL == "NX799J" && InstrumentationRegistry.getArguments().getString("orbitPilot") == "redmagic")
        val c = i.targetContext
        val app = c.packageName
        Configurator.getInstance().uiAutomationFlags = UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES
        Configurator.getInstance().waitForIdleTimeout = 350L
        val d = UiDevice.getInstance(i)
        fun level() = Settings.System.getInt(c.contentResolver, Settings.System.SCREEN_BRIGHTNESS, -1)
        fun mode() = Settings.System.getInt(c.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, -1)
        assertEquals(0, mode())
        val before = level()
        assertTrue(before in 1..254)
        assertFalse(AgentState.running.value)
        val reports = TaskRunStore(c)
        val previous = reports.recent().firstOrNull()?.optString("runId")
        val minimum = InstrumentationRegistry.getArguments().getString("minimum") == "yes"
        val limit = if (minimum) "minimum" else "maximum"
        val goal = if (minimum) "minimum brightness" else "full brightness"
        val input = By.pkg(app).clazz("android.widget.EditText")
        try {
            connectRedMagic(c,d)
            d.executeShellCommand("am start -n $app/.MainActivity")
            val field = checkNotNull(d.wait(Until.findObject(input), 15000))
            assertTrue("Unrelated draft left alone", field.text.orEmpty() in setOf("",goal,"full brightness","minimum brightness","Type a request","Ask Zerage"))
            val connection = SystemClock.elapsedRealtime()+10000
            while (AgentAccessibilityService.instance?.unlocked()!=true && SystemClock.elapsedRealtime()<connection) SystemClock.sleep(100)
            assertTrue("Zerage service is active and phone unlocked",AgentAccessibilityService.instance?.unlocked()==true)
            field.text=goal
            assertTrue(d.wait(Until.hasObject(input.text(goal)), 7000))
            checkNotNull(d.wait(Until.findObject(By.pkg(app).desc("Start task").enabled(true)),6000)).click()
            val end=SystemClock.elapsedRealtime()+45000
            fun done()=!AgentState.running.value && reports.recent().firstOrNull()?.optString("runId")!=previous
            var approvals=0
            while(!done() && SystemClock.elapsedRealtime()<end) {
                if(d.hasObject(By.pkg(app).textContains("Set screen brightness to $limit?"))) {
                    d.findObject(By.pkg(app).text("Approve action"))?.let {
                        assertTrue(++approvals<=2)
                        it.click()
                        SystemClock.sleep(550)
                    }
                }
                SystemClock.sleep(120)
            }
            assertTrue("Zerage did not finish the brightness task",done())
            val report=reports.recent().first()
            assertEquals(AgentState.status.value+" (brightness "+before+" -> "+level()+")","SUCCESS",report.optString("result"))
            assertEquals(0,report.optInt("apiRequests", -1))
            assertEquals(1,report.optInt("verifiedSteps"))
            val expected = if (minimum) 1 else 255
            assertEquals("RedMagic manual brightness reading",expected,level())
            assertEquals("Brightness mode unchanged",0,mode())
            i.sendStatus(2, android.os.Bundle().apply { putString("brightnessLimit", "$before->$expected; local; verified") })
        } finally {
            if(mode()==0 && level()!=before) d.executeShellCommand("settings put system screen_brightness $before")
        }
        assertEquals("Original brightness restored",before,level())
    }
}
