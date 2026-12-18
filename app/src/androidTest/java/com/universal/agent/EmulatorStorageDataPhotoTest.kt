package com.universal.agent

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.provider.Settings
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import com.universal.agent.core.DirectSettingsPages
import com.universal.agent.core.DirectSettingsPages.Page
import com.universal.agent.core.PhotoRotation
import java.io.ByteArrayOutputStream
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EmulatorStorageDataPhotoTest {
    private val i get()=InstrumentationRegistry.getInstrumentation()
    private val context get()=i.targetContext

    @Test fun opensNativeStorageWithoutChangingSettings() =
        verifyPage("What's taking up so much space on my phone?",Page.STORAGE_BREAKDOWN,"Storage")

    @Test fun opensNativeUsageWithoutTogglingMobileData() =
        verifyPage("Which app used the most mobile data this month?",Page.MOBILE_DATA_USAGE,"DataUsage")

    @Test fun rotatesSyntheticJpegWithExplicitDirection() {
        val request=checkNotNull(PhotoRotation.parse("Rotate this document scan 90 degrees clockwise and save a copy"))
        val turn=checkNotNull(request.turn)
        val source=Bitmap.createBitmap(320,160,Bitmap.Config.ARGB_8888)
        source.eraseColor(Color.BLUE)
        for (x in 0 until 160) for (y in 0 until 160) source.setPixel(x,y,Color.RED)
        val jpeg=ByteArrayOutputStream().also{assertTrue(source.compress(Bitmap.CompressFormat.JPEG,95,it))}.toByteArray()
        source.recycle()
        val original=jpeg.copyOf()
        val copy=checkNotNull(PhotoRotation.encode(jpeg,turn))
        val decoded=checkNotNull(BitmapFactory.decodeByteArray(copy.jpeg,0,copy.jpeg.size))
        try {
            assertEquals(160,decoded.width)
            assertEquals(320,decoded.height)
            assertTrue(Color.red(decoded.getPixel(50,40))>225)
            assertTrue(Color.blue(decoded.getPixel(50,280))>225)
            assertArrayEquals(original,jpeg)
        } finally {decoded.recycle();copy.preview.recycle()}
    }

    private fun verifyPage(prompt:String,page:Page,tag:String) {
        fun mobileData() = Settings.Global.getString(context.contentResolver,"mobile_data")
        val before=mobileData()
        assertEquals(page,DirectSettingsPages.parse(prompt))
        val dest=checkNotNull(DirectSettingsPages.systemComponent(context.packageManager,page,page.action))
        assertTrue(dest.className,dest.className.contains(tag,true))
        val expected=dest.flattenToShortString()
        ActivityScenario.launch(MainActivity::class.java).use{ scenario ->
            scenario.onActivity{assertTrue(DirectSettingsPages.open(it,page))}
            try{
                var resumed:String?
                val deadline=SystemClock.elapsedRealtime()+7000
                do{
                    resumed=ParcelFileDescriptor.AutoCloseInputStream(i.uiAutomation.executeShellCommand("dumpsys activity activities"))
                        .bufferedReader().useLines{lines -> lines.firstOrNull{it.contains("topResumedActivity=")}}
                    if(resumed?.contains(" $expected ")==true)break
                    SystemClock.sleep(180)
                }while(SystemClock.elapsedRealtime()<deadline)
                assertTrue("Expected $expected, got $resumed",resumed?.contains(" $expected ")==true)
                assertEquals(before,mobileData())
            }finally{UiDevice.getInstance(i).pressBack()}
        }
    }
}
