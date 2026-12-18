package com.universal.agent

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import com.universal.agent.core.DirectSettingsPages
import com.universal.agent.core.DirectSettingsPages.Page
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import android.os.ParcelFileDescriptor
import android.os.SystemClock

@RunWith(AndroidJUnit4::class)
class EmulatorSettingsDiscoveryTest {
    @Test fun notificationHistory() = checkPage("Find the notifications I dismissed",
        Page.NOTIFICATION_HISTORY, "com.android.settings/.notification.history.NotificationHistoryActivity")
    @Test fun defaultApps() = checkPage("Where do I change the default browser?",
        Page.DEFAULTS, "com.android.permissioncontroller/.role.ui.DefaultAppListActivity")
    @Test fun usage() = checkPage("What is draining my battery?",
        Page.BATTERY_USAGE, "com.android.settings/.Settings\$PowerUsageAdvancedActivity")

    private fun checkPage(prompt:String, page:Page, component:String) {
        val i=InstrumentationRegistry.getInstrumentation()
        val ctx=i.targetContext
        assertTrue("Dedicated emulator only", android.os.Build.FINGERPRINT.contains("generic") ||
            android.os.Build.MODEL.contains("sdk",ignoreCase=true) || android.os.Build.MODEL.contains("emulator",ignoreCase=true))
        val d=UiDevice.getInstance(i)
        fun state():List<String?> = listOf(
            Settings.Secure.getString(ctx.contentResolver,"notification_history_enabled"),
            Settings.Global.getString(ctx.contentResolver,"low_power"),
            Intent(Intent.ACTION_VIEW, Uri.parse("https://example.invalid")).resolveActivity(ctx.packageManager)?.packageName
        )
        val before=state()
        assertEquals(page,DirectSettingsPages.parse(prompt))
        ActivityScenario.launch(MainActivity::class.java).use{ scenario ->
            scenario.onActivity{ assertTrue("Unable to open "+page.title,DirectSettingsPages.open(it,page)) }
            try{
                val deadline=SystemClock.elapsedRealtime()+7000
                var resumed:String?
                do {
                    resumed=ParcelFileDescriptor.AutoCloseInputStream(i.uiAutomation.executeShellCommand("dumpsys activity activities"))
                        .bufferedReader().useLines { lines -> lines.firstOrNull { it.contains("topResumedActivity=") } }
                    if(resumed?.contains(" $component ")==true) break
                    SystemClock.sleep(180)
                } while(SystemClock.elapsedRealtime()<deadline)
                assertTrue("Expected resumed activity $component, got $resumed", resumed?.contains(" $component ")==true)
                assertEquals(before,state())
            } finally{d.pressBack()}
        }
    }
}