package com.universal.agent

import android.content.ContentValues
import android.content.Intent
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.provider.MediaStore
import android.provider.Telephony
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import com.universal.agent.core.*
import java.util.UUID
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EmulatorSmsFilesParcelTest {
    private val i get()=InstrumentationRegistry.getInstrumentation()

    @Test fun showsDefaultSmsComposerWithExactDraftWithoutSending() {
        val c=i.targetContext
        val pkg=checkNotNull(Telephony.Sms.getDefaultSmsPackage(c))
        val draft=checkNotNull(SmsDraftCommand.parse("Draft a text message: +1 (202) 555-0147 | Türkçe  deneme!"))
        val payload=SmsDraftLauncher.createIntent(draft)
        assertEquals(Intent.ACTION_SENDTO,payload.action)
        assertEquals("smsto:+12025550147",payload.dataString)
        assertEquals("Türkçe  deneme!",payload.getStringExtra("sms_body"))
        ActivityScenario.launch(MainActivity::class.java).use{ scenario ->
            scenario.onActivity{assertTrue(SmsDraftLauncher.open(it,draft))}
            try{
                var resumed:String?
                val deadline=SystemClock.elapsedRealtime()+7000
                do{
                    resumed=ParcelFileDescriptor.AutoCloseInputStream(i.uiAutomation.executeShellCommand("dumpsys activity activities"))
                        .bufferedReader().useLines{lines->lines.firstOrNull{it.contains("topResumedActivity=")}}
                    if(resumed?.contains(" $pkg/")==true)break
                    SystemClock.sleep(180)
                }while(SystemClock.elapsedRealtime()<deadline)
                assertTrue("Expected SMS composer $pkg, got $resumed",resumed?.contains(" $pkg/")==true)
            }finally{UiDevice.getInstance(i).pressHome()}
        }
    }

    @Test fun metadataCheckSeparatesExactLimitFromStrictlyUnder() {
        val r=i.targetContext.contentResolver
        val uri=checkNotNull(r.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI,ContentValues().apply{
            put(MediaStore.Downloads.DISPLAY_NAME,"orbit-size-fixture-"+UUID.randomUUID()+".bin")
            put(MediaStore.Downloads.MIME_TYPE,"application/octet-stream")
            put(MediaStore.Downloads.RELATIVE_PATH,"Download/")
            put(MediaStore.Downloads.IS_PENDING,1)
        }))
        try {
            checkNotNull(r.openOutputStream(uri)).use {it.write(ByteArray(2*1024*1024))}
            assertEquals(1,r.update(uri,ContentValues().apply{put(MediaStore.Downloads.IS_PENDING,0)},null,null))
            val size=AttachmentLimit.size(r,uri)
            assertEquals(2097152L,size)
            assertEquals(true,checkNotNull(AttachmentLimit.parse("Will this file fit within a 2 MiB limit?")).actual(size))
            assertEquals(false,checkNotNull(AttachmentLimit.parse("Is this file under 2 MiB?")).actual(size))
        }finally{assertEquals(1,r.delete(uri,null,null))}
    }

    @Test fun parcelPreviewDoesNotPutIdentifierInUrl() {
        val request=checkNotNull(ParcelTracking.parse("Aras Kargo paketim nerede? Takip no: 001234567890"))
        val address=Uri.parse(request.carrier.site)
        assertEquals("001234567890",request.code)
        assertEquals("www.araskargo.com.tr",address.host)
        assertNull(address.query)
        assertFalse(address.toString().contains(request.code))
    }
}
