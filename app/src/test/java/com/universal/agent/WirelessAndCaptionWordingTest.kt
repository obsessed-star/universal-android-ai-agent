package com.universal.agent
import com.universal.agent.core.*
import com.universal.agent.ui.TaskRouting
import org.junit.Assert.*
import org.junit.Test
class WirelessAndCaptionWordingTest {
    @Test fun wifiDiagnosisDoesNotResetNetworks() {
        val p="I'm connected to Wi-Fi but there's no internet"
        assertEquals(TaskRouting.Route.INTERNET_HELP,TaskRouting.choose(p,false,false))
        assertFalse(InternetHelp.matches("$p; reset network settings"))
    }
    @Test fun hotspotNavigationDoesNotEnableIt() {
        val p="Where are the hotspot settings?"
        assertEquals(DirectSettingsPages.Page.HOTSPOT,DirectSettingsPages.parse(p))
        assertEquals(TaskRouting.Route.DIRECT_SETTINGS,TaskRouting.choose(p,false,false))
        assertNull(DirectSettingsPages.parse("Turn on the hotspot and share the password"))
    }
    @Test fun captionsNavigationDoesNotChangeTheirSize() {
        val p="Where do I make captions bigger?"
        assertEquals(DirectSettingsPages.Page.CAPTIONS,DirectSettingsPages.parse(p))
        assertEquals(TaskRouting.Route.DIRECT_SETTINGS,TaskRouting.choose(p,false,false))
        assertNull(DirectSettingsPages.parse("Enable captions and make them bigger"))
    }
}
