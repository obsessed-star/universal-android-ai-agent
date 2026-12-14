package com.universal.agent

import android.content.Intent
import android.os.Build
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import com.universal.agent.ui.CloudTaskApproval
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Renders the actual scoped consent UI in an isolated Android emulator, without a key or network. */
@RunWith(AndroidJUnit4::class)
class AppScopeDeviceTest {
    @Test fun namedAmbiguousAndPrivateTargetsAtTheConsentDialog() {
        assumeTrue(Build.MODEL.startsWith("Android SDK") && Build.HARDWARE in setOf("ranchu", "goldfish"))
        val i = InstrumentationRegistry.getInstrumentation()
        val ctx = i.targetContext
        val ui = UiDevice.getInstance(i)
        val apps = ctx.packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            .associate { it.activityInfo.packageName to it.loadLabel(ctx.packageManager).toString() }
        val settings = checkNotNull(apps["com.android.settings"])
        val clock = checkNotNull(apps["com.android.deskclock"])
        val contacts = checkNotNull(apps["com.android.contacts"])
        val command = mutableStateOf<String?>(null)
        val submitted = mutableListOf<String>()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity {
                it.setContent { MaterialTheme {
                    command.value?.let { goal ->
                        CloudTaskApproval("Test sağlayıcısı", goal, dismiss = { command.value = null },
                            submit = { pkg -> submitted += pkg })
                    }
                } }
            }
            fun show(goal: String) = scenario.onActivity { command.value = goal }
            fun cancel() {
                ui.wait(Until.findObject(By.text("Vazgeç")), 5000).click()
                assertTrue(ui.wait(Until.gone(By.text("Vazgeç")), 5000))
                assertTrue(submitted.isEmpty())
            }
            show("$clock uygulamasının içeriğini oku")
            assertTrue("A named app must be shown directly", ui.wait(Until.hasObject(By.text("Hedef: $clock")), 6000))
            assertFalse(ui.hasObject(By.text("Uygulama ara")))
            assertTrue(ui.hasObject(By.text("Bu görevi onayla").enabled(true)))
            cancel()
            show("$clock veya $settings içeriğini oku")
            assertTrue(ui.wait(Until.hasObject(By.text("Hangi uygulamayı kastettin?")), 5000))
            assertTrue(ui.hasObject(By.text(clock)))
            assertTrue(ui.hasObject(By.text(settings)))
            assertFalse(ui.hasObject(By.text("Bu görevi onayla")))
            cancel()
            show("$contacts uygulamasının içeriğini oku")
            assertTrue(ui.wait(Until.hasObject(By.text("Hedef kullanılamıyor")), 5000))
            assertFalse(ui.hasObject(By.text("Bu görevi onayla")))
            cancel()
        }
    }
}
