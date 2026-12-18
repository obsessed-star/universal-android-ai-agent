package com.universal.agent
import com.universal.agent.core.*
import com.universal.agent.ui.TaskRouting
import org.junit.Assert.*
import org.junit.Test

class AudioNotificationLinkWordingTest {
    @Test fun headphoneDiagnosisDoesNotSwitchAudio() {
        val p="My headphones are connected but sound is coming from my phone"
        assertEquals(TaskRouting.Route.HEADPHONE_HELP,TaskRouting.choose(p,false,false))
        assertFalse(HeadphoneHelp.matches("$p and disable Bluetooth"))
    }
    @Test fun notificationMenuRequiresOneNamedApplication() {
        val p="Open notification settings for Clock"
        assertEquals(TaskRouting.Route.APP_NOTIFICATION_HELP,TaskRouting.choose(p,false,false))
        assertEquals(AppNotificationHelp.Request("clock",false),AppNotificationHelp.parse(p))
        assertNull(AppNotificationHelp.parse("Open notification settings for Clock and Camera"))
    }
    @Test fun linkQrPreservesCaseAndEscapingWithoutOpeningLink() {
        val p="Make a QR code for this link: https://example.invalid/Schedule?title=Room%20A"
        assertEquals(TaskRouting.Route.LINK_QR,TaskRouting.choose(p,false,false))
        assertEquals("https://example.invalid/Schedule?title=Room%20A",LinkQr.parse(p)?.url)
        assertNull(LinkQr.parse("Make a QR code for this link: https://example.invalid/ and open it"))
    }
}
