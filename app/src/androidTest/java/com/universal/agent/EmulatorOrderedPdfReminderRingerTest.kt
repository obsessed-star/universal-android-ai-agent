package com.universal.agent
import android.Manifest
import android.app.NotificationManager
import android.content.ContentValues
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.media.AudioManager
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.universal.agent.core.*
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EmulatorOrderedPdfReminderRingerTest {
    private val ctx get()=InstrumentationRegistry.getInstrumentation().targetContext
    @Test fun rendersMixedPdfPagesInSelectionOrderWithoutEditingSources() {
        val r=ctx.contentResolver
        val f=File.createTempFile("orbit-mixed-", ".pdf",ctx.cacheDir)
        val inputs=mutableListOf<Pair<android.net.Uri,ByteArray>>()
        fun image(format:Bitmap.CompressFormat,color:Int,ext:String,mime:String):android.net.Uri{
            val bmp=Bitmap.createBitmap(320,240,Bitmap.Config.ARGB_8888)
            val bytes=try{bmp.eraseColor(color);ByteArrayOutputStream().also{assertTrue(bmp.compress(format,95,it))}.toByteArray()}
                finally{bmp.recycle()}
            val u=checkNotNull(r.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI,ContentValues().apply{
                put(MediaStore.Downloads.DISPLAY_NAME,"orbit-mixed-"+UUID.randomUUID()+ext)
                put(MediaStore.Downloads.MIME_TYPE,mime)
                put(MediaStore.Downloads.RELATIVE_PATH,"Download/")
                put(MediaStore.Downloads.IS_PENDING,1)
            }))
            inputs+=u to bytes
            checkNotNull(r.openOutputStream(u)).use{it.write(bytes)}
            return u
        }
        try{
            val red=image(Bitmap.CompressFormat.JPEG,Color.RED,".jpg","image/jpeg")
            val blue=image(Bitmap.CompressFormat.PNG,Color.BLUE,".png","image/png")
            assertNull(PhotoPdf.createPages(r,listOf(blue,blue)))
            f.writeBytes(checkNotNull(PhotoPdf.createPages(r,listOf(blue,red))).pdf)
            PdfRenderer(ParcelFileDescriptor.open(f,ParcelFileDescriptor.MODE_READ_ONLY)).use{ pdf ->
                assertEquals(2,pdf.pageCount)
                val colors=(0..1).map{index->
                    pdf.openPage(index).use{page->
                        val sample=Bitmap.createBitmap(160,120,Bitmap.Config.ARGB_8888)
                        try{page.render(sample,null,null,PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);sample.getPixel(80,60)}
                        finally{sample.recycle()}
                    }
                }
                assertTrue(Color.blue(colors[0])>220 && Color.red(colors[0])<40)
                assertTrue(Color.red(colors[1])>220 && Color.blue(colors[1])<40)
            }
            inputs.forEach{(u,b)->assertArrayEquals(b,checkNotNull(r.openInputStream(u)).use{it.readBytes()})}
        }finally{inputs.forEach{(u,_)->r.delete(u,null,null)}; f.delete()}
    }
    @Test fun pendingCheckIsReadOnlyAndDeniedNotificationDoesNotCreateAlarm() {
        assertTrue(LocalReminder.isStatus("Bekleyen Zerage hatırlatmam var mı?"))
        val before=LocalReminder.pending(ctx)
        val denied=object:ContextWrapper(ctx){
            override fun checkSelfPermission(permission:String):Int=
                if(permission==Manifest.permission.POST_NOTIFICATIONS)PackageManager.PERMISSION_DENIED else super.checkSelfPermission(permission)
        }
        assertEquals(LocalReminder.Result.NO_NOTIFICATION,LocalReminder.schedule(denied,LocalReminder.Request("Synthetic reminder",3600)))
        assertEquals(before,LocalReminder.pending(ctx))
    }
    @Test fun ringerDiagnosisReadsRingStreamWithoutChangingAudioOrDnd() {
        assertTrue(RingerHelp.matches("Why doesn't my phone ring when someone calls?"))
        val a=ctx.getSystemService(AudioManager::class.java)
        val n=ctx.getSystemService(NotificationManager::class.java)
        fun state()=listOf(a.getStreamVolume(AudioManager.STREAM_RING),a.getStreamVolume(AudioManager.STREAM_MUSIC),a.ringerMode,n.currentInterruptionFilter)
        val before=state()
        assertEquals(before[0].toString()+" / "+a.getStreamMaxVolume(AudioManager.STREAM_RING),RingerHelp.read(ctx).ring)
        assertEquals(before,state())
    }
}