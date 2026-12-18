package com.universal.agent

import android.content.ContentValues
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.ExifInterface
import android.provider.MediaStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.universal.agent.core.*
import com.universal.agent.ui.TaskRouting
import java.io.ByteArrayInputStream
import java.io.File
import java.util.UUID
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EmulatorDocumentPhotoTrashTest {
    private val context get()=InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun localDocumentPreservesTurkishLettersAndRejectsBinaryInput() {
        val command="Open this text file in large print"
        assertEquals(TaskRouting.Route.TEXT_READER, TaskRouting.choose(command,false,false))
        assertTrue(TextFileReader.accepts(command))
        val text="İstanbul, özgürce\r\nÇeşme; ığüşöç"
        assertEquals(TextFileReader.Result.Text(text), TextFileReader.read {
            ByteArrayInputStream(byteArrayOf(-1,-2)+text.toByteArray(Charsets.UTF_16LE))
        })
        assertEquals(TextFileReader.Result.Unsupported, TextFileReader.read { ByteArrayInputStream(byteArrayOf(0,3,4,5)) })
    }

    @Test fun cleanCopyDropsGpsButNeverModifiesTheSelectedJpeg() {
        val file=File.createTempFile("orbit-fixture-loc-", ".jpg",context.cacheDir)
        try {
            val photo=Bitmap.createBitmap(24,16,Bitmap.Config.ARGB_8888)
            try {
                file.outputStream().use { assertTrue(photo.compress(Bitmap.CompressFormat.JPEG,90,it)) }
            } finally {photo.recycle()}
            ExifInterface(file.absolutePath).apply {
                setAttribute(ExifInterface.TAG_GPS_LATITUDE,"1/1,30/1,0/1")
                setAttribute(ExifInterface.TAG_GPS_LATITUDE_REF,"N")
                setAttribute(ExifInterface.TAG_GPS_LONGITUDE,"2/1,15/1,0/1")
                setAttribute(ExifInterface.TAG_GPS_LONGITUDE_REF,"E")
                saveAttributes()
            }
            val bytes=file.readBytes()
            val r=context.contentResolver
            val uri=checkNotNull(r.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI,ContentValues().apply{
                put(MediaStore.Downloads.DISPLAY_NAME,"orbit-fixture-"+UUID.randomUUID()+".jpg")
                put(MediaStore.Downloads.MIME_TYPE,"image/jpeg")
                put(MediaStore.Downloads.RELATIVE_PATH,"Download/")
                put(MediaStore.Downloads.IS_PENDING,1)
            }))
            try {
                checkNotNull(r.openOutputStream(uri)).use{it.write(bytes)}
                val prompt="Fotoğrafın konum bilgisini silip kopyasını kaydet"
                assertEquals(TaskRouting.Route.PHOTO_PRIVACY,TaskRouting.choose(prompt,false,false))
                val orig=checkNotNull(PhotoPrivacy.read(r,uri))
                assertEquals(PhotoPrivacy.Fix(1.5,2.25),orig.fix)
                val copy=checkNotNull(PhotoPrivacy.cleanCopy(orig))
                val exif=ExifInterface(ByteArrayInputStream(copy))
                assertNull(exif.getAttribute(ExifInterface.TAG_GPS_LATITUDE))
                assertNull(exif.getAttribute(ExifInterface.TAG_GPS_LONGITUDE))
                val dim=BitmapFactory.Options().apply {inJustDecodeBounds=true}
                BitmapFactory.decodeByteArray(copy,0,copy.size,dim)
                assertEquals(24,dim.outWidth)
                assertEquals(16,dim.outHeight)
                assertArrayEquals(bytes,checkNotNull(r.openInputStream(uri)).use{it.readBytes()})
            } finally {assertEquals(1,r.delete(uri,null,null))}
        } finally {assertTrue(file.delete())}
    }

    @Test fun trashInstructionsStayBoundToTheNamedApplication() {
        val req=checkNotNull(TrashGuide.parse("Where is the trash in Google Photos?"))
        assertEquals(listOf(TrashGuide.Source.PHOTOS), TrashGuide.choices(req))
        val intent=TrashGuide.launchIntent(context.packageManager,TrashGuide.Source.PHOTOS)
        if(intent!=null) assertEquals("com.google.android.apps.photos",intent.component?.packageName)
        assertNull(TrashGuide.parse("Empty the trash in Google Photos"))
    }
}