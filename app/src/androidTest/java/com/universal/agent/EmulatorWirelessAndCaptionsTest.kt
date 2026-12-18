package com.universal.agent

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.provider.Settings
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import com.universal.agent.core.*
import com.universal.agent.core.DirectSettingsPages.Page
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EmulatorWirelessAndCaptionsTest {
    private val i get()=InstrumentationRegistry.getInstrumentation()
    private val context get()=i.targetContext

    private fun settingsState()=listOf(
        Settings.Global.getString(context.contentResolver,Settings.Global.AIRPLANE_MODE_ON),
        Settings.Global.getString(context.contentResolver,Settings.Global.WIFI_ON),
        Settings.Secure.getString(context.contentResolver,"accessibility_captioning_enabled"),
        Settings.Secure.getString(context.contentResolver,"accessibility_captioning_font_scale")
    )
    @Test fun diagnoseRealAndroidStatusWithoutChangingSettings() {
        val p="I'm connected to Wi-Fi but there's no internet"
        assertTrue(InternetHelp.matches(p))
        val before=settingsState()
        val cm=context.getSystemService(ConnectivityManager::class.java)
        val network=cm.activeNetwork
        val caps=network?.let{cm.getNetworkCapabilities(it)}
        val got=InternetHelp.read(context)
        if (network==null) {
            assertTrue(got.state in setOf(InternetHelp.State.OFFLINE,InternetHelp.State.AIRPLANE_OFFLINE))
        } else if (caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)==true &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) {
            assertEquals(InternetHelp.State.VALIDATED,got.state)
        } else {
            assertNotEquals(InternetHelp.State.VALIDATED,got.state)
        }
        assertEquals(before,settingsState())
    }
    @Test fun hotspotSettingsDoNotStartHotspot() = verifyPage(
        "Where are the hotspot settings?",Page.HOTSPOT,"Tether")
    @Test fun captionSettingsDoNotChangeScale() = verifyPage(
        "Where do I make captions bigger?",Page.CAPTIONS,"Caption")

    private fun verifyPage(prompt:String,page:Page,componentTag:String) {
        val before=settingsState()
        assertEquals(page,DirectSettingsPages.parse(prompt))
        val component=checkNotNull(DirectSettingsPages.systemComponent(context.packageManager,page,page.action))
        assertTrue(component.className.contains(componentTag,true))
        val expected=component.flattenToShortString()
        ActivityScenario.launch(MainActivity::class.java).use{ scenario ->
            scenario.onActivity{assertTrue(DirectSettingsPages.open(it,page))}
            try{
                var resumed:String?
                val deadline=SystemClock.elapsedRealtime()+7000
                do {
                    resumed=ParcelFileDescriptor.AutoCloseInputStream(i.uiAutomation.executeShellCommand("dumpsys activity activities"))
                        .bufferedReader().useLines{ lines -> lines.firstOrNull{it.contains("topResumedActivity=")} }
                    if(resumed?.contains(" $expected ")==true)break
                    SystemClock.sleep(180)
                } while(SystemClock.elapsedRealtime()<deadline)
                assertTrue("Expected $expected, got $resumed",resumed?.contains(" $expected ")==true)
                assertEquals(before,settingsState())
            } finally {UiDevice.getInstance(i).pressBack()}
        }
    }
}
