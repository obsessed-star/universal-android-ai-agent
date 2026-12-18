package com.universal.agent

import com.universal.agent.core.DirectSettingsPages
import com.universal.agent.ui.TaskRouting
import org.junit.Assert.*
import org.junit.Test

class SettingsDiscoveryWordingTest {
    private fun check(text:String,page:DirectSettingsPages.Page) {
        assertEquals(page,DirectSettingsPages.parse(text))
        assertEquals(TaskRouting.Route.DIRECT_SETTINGS,TaskRouting.choose(text,false,false))
    }
    @Test fun dismissedAlerts() {
        check("Find the notifications I dismissed",DirectSettingsPages.Page.NOTIFICATION_HISTORY)
        assertNull(DirectSettingsPages.parse("Find the notifications I dismissed and delete them"))
    }
    @Test fun chooseApplicationSettingsButDoNotChangeDefault() {
        check("Where do I change the default browser?",DirectSettingsPages.Page.DEFAULTS)
        assertNull(DirectSettingsPages.parse("Change the default browser"))
    }
    @Test fun findBatteryUsageAndDoNotDisableApps() {
        check("What is draining my battery?",DirectSettingsPages.Page.BATTERY_USAGE)
        check("Şarjı en çok ne yiyor?",DirectSettingsPages.Page.BATTERY_USAGE)
        assertNull(DirectSettingsPages.parse("What is draining my battery? Force stop it"))
    }
}