package com.universal.agent

import android.graphics.Color
import android.media.AudioManager
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import com.universal.agent.core.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EmulatorAudioNotificationLinkTest {
    private val i get()=InstrumentationRegistry.getInstrumentation()

    @Test fun headphoneDiagnosisReadsCurrentVolumeWithoutChangingIt() {
        val audio=i.targetContext.getSystemService(AudioManager::class.java)
        fun snapshot()=listOf(audio.getStreamVolume(AudioManager.STREAM_MUSIC),
            audio.getStreamVolume(AudioManager.STREAM_RING), audio.ringerMode)
        val before=snapshot()
        assertTrue(HeadphoneHelp.matches("My headphones are connected but sound is coming from my phone"))
        val status=HeadphoneHelp.read(i.targetContext)
        assertTrue(status.volume.startsWith(before[0].toString()+" / "))
        assertEquals(before,snapshot())
    }

    @Test fun notificationSettingsOpenOnlyForResolvedClockApp() {
        val request=checkNotNull(AppNotificationHelp.parse("Open notification settings for Clock"))
        val c=i.targetContext
        val clock=AppNotificationHelp.resolve(request,AppNotificationHelp.visibleApps(c)).single()
        assertTrue(clock.packageName in setOf("com.android.deskclock","com.google.android.deskclock"))
        ActivityScenario.launch(MainActivity::class.java).use{ scenario ->
            scenario.onActivity{
                assertFalse(AppNotificationHelp.open(it,request,AppNotificationHelp.Target("Clock",c.packageName)))
                assertTrue(AppNotificationHelp.open(it,request,clock))
            }
            try{
                var resumed:String?
                val deadline=SystemClock.elapsedRealtime()+7000
                do {
                    resumed=ParcelFileDescriptor.AutoCloseInputStream(i.uiAutomation.executeShellCommand("dumpsys activity activities"))
                        .bufferedReader().useLines{lines->lines.firstOrNull{it.contains("topResumedActivity=")}}
                    if(resumed?.contains("AppNotificationSettings") == true)break
                    SystemClock.sleep(180)
                } while(SystemClock.elapsedRealtime()<deadline)
                assertTrue("Notification settings not open: "+resumed,
                    resumed?.contains("com.android.settings/")==true && resumed.contains("AppNotificationSettings"))
            } finally {UiDevice.getInstance(i).pressBack()}
        }
    }

    @Test fun qrPixelsDecodeToExactUrlWithoutOpeningAnything() {
        val target=checkNotNull(LinkQr.parse("Make a QR code for this link: https://example.invalid/Schedule?title=Room%20A"))
        val matrix=LinkQr.matrix(target,384)
        val px=IntArray(matrix.width*matrix.height){if(matrix[it%matrix.width,it/matrix.width])Color.BLACK else Color.WHITE}
        assertEquals(ScreenshotQr.Result.Text(target.url),ScreenshotQr.decodePixels(px,matrix.width,matrix.height))
    }
}
