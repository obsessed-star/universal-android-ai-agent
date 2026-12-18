package com.universal.agent

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.telecom.TelecomManager
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import com.universal.agent.core.*
import java.io.ByteArrayOutputStream
import java.io.File
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EmulatorEverydayOutputIntegrityTest {
    private val i get()=InstrumentationRegistry.getInstrumentation()

    @Test fun resizeActualJpegAndCheckItsDecodedSize() {
        val bitmap=Bitmap.createBitmap(1600,900,Bitmap.Config.ARGB_8888)
        val pixels=IntArray(1600*900)
        val random=java.util.Random(293)
        for(k in pixels.indices) pixels[k]=random.nextInt() or -16777216
        bitmap.setPixels(pixels,0,1600,0,0,1600,900)
        val original=try {ByteArrayOutputStream().also {assertTrue(bitmap.compress(Bitmap.CompressFormat.JPEG,96,it))}.toByteArray()}
            finally {bitmap.recycle()}
        val untouched=original.copyOf()
        val cap=checkNotNull(PhotoCopy.limit("Bu fotoğrafın en uzun kenarı 800 piksel olsun"))
        val copy=(PhotoCopy.encode(original,cap) as PhotoCopy.Result.Ready).copy
        assertTrue(copy.jpeg.size < untouched.size)
        val size=BitmapFactory.Options().apply{inJustDecodeBounds=true}
        BitmapFactory.decodeByteArray(copy.jpeg,0,copy.jpeg.size,size)
        assertEquals(800,size.outWidth)
        assertEquals(450,size.outHeight)
        assertArrayEquals(untouched,original)
    }

    @Test fun exportWritesOnlyTheLiteralBodyInUtf8() {
        val file=File.createTempFile("orbit-export-fixture-", ".txt",i.targetContext.cacheDir)
        try{
            val body="Örnek: satır  1\r\nBir sonraki satır."
            val draft=checkNotNull(TextFileExport.parse("Save this as a .txt file: Örnek | $body"))
            assertEquals("Örnek.txt",draft.fileName)
            assertTrue(TextFileExport.write(draft){file.outputStream()})
            assertArrayEquals(body.toByteArray(Charsets.UTF_8),file.readBytes())
        } finally {assertTrue(file.delete())}
    }

    @Test fun harmlessNumberOpensDefaultDialerWithoutCall() {
        val c=i.targetContext
        assertTrue(android.os.Build.MODEL.contains("sdk",true) || android.os.Build.FINGERPRINT.contains("generic"))
        val telecom=c.getSystemService(TelecomManager::class.java)
        val pkg=checkNotNull(telecom.defaultDialerPackage)
        val n=checkNotNull(DialDraft.parse("Put +1 (202) 555-0147 in the dialer but don't call"))
        assertEquals("+12025550147",n)
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { assertTrue(DialDraft.open(it,n)) }
            try {
                var resumed:String?
                val deadline=SystemClock.elapsedRealtime()+7000
                do {
                    resumed=ParcelFileDescriptor.AutoCloseInputStream(i.uiAutomation.executeShellCommand("dumpsys activity activities"))
                        .bufferedReader().useLines { lines -> lines.firstOrNull { it.contains("topResumedActivity=") } }
                    if(resumed?.contains(" $pkg/")==true) break
                    SystemClock.sleep(180)
                } while(SystemClock.elapsedRealtime()<deadline)
                assertTrue("Expected dialer foreground: "+resumed,resumed?.contains(" $pkg/")==true)
            } finally {UiDevice.getInstance(i).pressBack()}
        }
    }
}
