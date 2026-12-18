package com.universal.agent

import android.content.ContentValues
import android.content.Intent
import android.media.MediaExtractor
import android.media.MediaFormat
import android.provider.MediaStore
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import com.universal.agent.core.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class EmulatorAudioDownloadVersionTest {
    private val i get()=InstrumentationRegistry.getInstrumentation()
    private val c get()=i.targetContext

    @Test fun clipRemainsASeparateFile() {
        val r=c.contentResolver
        val source=File.createTempFile("orbit-audio-source-",".m4a",c.cacheDir)
        val output=File.createTempFile("orbit-audio-output-",".m4a",c.cacheDir)
        val uri=checkNotNull(r.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI,ContentValues().apply{
            put(MediaStore.MediaColumns.DISPLAY_NAME,"orbit-audio-"+source.name)
            put(MediaStore.MediaColumns.MIME_TYPE,"audio/mp4")
            put(MediaStore.MediaColumns.IS_PENDING,1)
        }))
        try {
            EmulatorAudioClipTest().fixture(source)
            val original=source.readBytes()
            checkNotNull(r.openOutputStream(uri)).use{ it.write(original) }
            val range=checkNotNull(AudioClip.parse("Trim this voice recording from 00:02 to 00:05"))
            val got=AudioClip.clip(c.cacheDir,r,uri,range)
            assertTrue(got.toString(),got is AudioClip.Result.Ready)
            output.writeBytes((got as AudioClip.Result.Ready).bytes)
            val reader=MediaExtractor()
            try{
                reader.setDataSource(output.absolutePath)
                assertEquals(1,reader.trackCount)
                assertTrue(reader.getTrackFormat(0).getLong(MediaFormat.KEY_DURATION) in 2_930_000L..3_070_000L)
            }finally{reader.release()}
            assertArrayEquals(original,checkNotNull(r.openInputStream(uri)).use { it.readBytes() })
        }finally{r.delete(uri,null,null);source.delete();output.delete()}
    }

    @Test fun opensAndroidDocumentsOnly() {
        val kind=checkNotNull(DownloadFinder.parse("Where did the PDF I just downloaded go?"))
        val intent=checkNotNull(DownloadFinder.picker(c.packageManager,kind))
        assertEquals("application/pdf",intent.type)
        assertTrue(intent.getBooleanExtra(Intent.EXTRA_LOCAL_ONLY,false))
        val pkg=checkNotNull(intent.component).packageName
        val d=UiDevice.getInstance(i)
        ActivityScenario.launch(MainActivity::class.java).use{scenario->
            scenario.onActivity{it.startActivity(intent)}
            try{
                assertTrue(d.wait(Until.hasObject(By.pkg(pkg).depth(0)),10000))
                assertEquals(pkg,d.currentPackageName)
            }finally{d.pressBack()}
        }
    }

    @Test fun readsInstalledClockVersionWithoutLaunchingStore() {
        val request=checkNotNull(InstalledAppVersion.parse("What version of Clock is installed?"))
        val app=InstalledAppVersion.resolve(c,request).single()
        assertTrue(app.packageName,app.packageName.endsWith(".deskclock"))
        val got=InstalledAppVersion.read(c.packageManager,app)
        @Suppress("DEPRECATION")
        val expected=c.packageManager.getPackageInfo(app.packageName,0).versionName
        assertNotNull(expected)
        assertEquals(expected,got.version)
    }
}
