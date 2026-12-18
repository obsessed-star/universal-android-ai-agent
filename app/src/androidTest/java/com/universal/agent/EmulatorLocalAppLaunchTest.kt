package com.universal.agent

import android.content.Intent
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import com.universal.agent.storage.SecureSettings
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EmulatorLocalAppLaunchTest {
    @Test fun opensSettingsByName() = verify("Open Settings", "com.android.settings")

    @Test fun opensInstalledClockByPackage() {
        val c = InstrumentationRegistry.getInstrumentation().targetContext
        val pkg = c.packageManager.queryIntentActivities(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0
        ).map { it.activityInfo.packageName }.distinct().firstOrNull {
            it == "com.android.deskclock" || it == "com.google.android.deskclock"
        } ?: error("Emulator Clock is missing")
        verify("Launch $pkg", pkg)
    }

    private fun verify(command: String, target: String) {
        val i = InstrumentationRegistry.getInstrumentation()
        val c = i.targetContext
        val d = UiDevice.getInstance(i)
        val config = SecureSettings(c)
        config.setupDone = true
        val before = config.requests
        ActivityScenario.launch(MainActivity::class.java).use {
            val field = checkNotNull(d.wait(Until.findObject(By.pkg(c.packageName).clazz("android.widget.EditText")), 10_000))
            field.text = command
            val go = checkNotNull(d.wait(Until.findObject(By.pkg(c.packageName).desc("Start task").enabled(true)), 5_000))
            go.click()
            assertTrue("Expected $target to open; foreground=${d.currentPackageName}",
                d.wait(Until.hasObject(By.pkg(target).depth(0)), 10_000))
            assertEquals(target, d.currentPackageName)
            assertEquals(before, config.requests)
        }
    }
}
