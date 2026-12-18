package com.universal.agent

import android.content.ContentValues
import android.graphics.*
import android.net.Uri
import android.provider.MediaStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.universal.agent.core.*
import kotlinx.coroutines.runBlocking
import java.io.ByteArrayOutputStream
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EmulatorMediaAndArchiveWordingTest {
    private val ctx get()=InstrumentationRegistry.getInstrumentation().targetContext
    private val r get()=ctx.contentResolver

    private fun fixture(ext:String,mime:String,bytes:ByteArray, run:(Uri)->Unit) {
        val uri=checkNotNull(r.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI,ContentValues().apply{
            put(MediaStore.Downloads.DISPLAY_NAME,"orbit-local-"+UUID.randomUUID()+"."+ext)
            put(MediaStore.Downloads.MIME_TYPE,mime)
            put(MediaStore.Downloads.RELATIVE_PATH,"Download/")
            put(MediaStore.Downloads.IS_PENDING,1)
        }))
        try{
            checkNotNull(r.openOutputStream(uri)).use{it.write(bytes)}
            run(uri)
            assertArrayEquals(bytes,checkNotNull(r.openInputStream(uri)).use{it.readBytes()})
        } finally {assertEquals(1,r.delete(uri,null,null))}
    }
    @Test fun bundledOcrReadsSelectedNoticeAndDoesNotInventTextOnBlank() {
        assertTrue(PhotoText.matches("What does this screenshot say?"))
        val bmp=Bitmap.createBitmap(1200,680,Bitmap.Config.ARGB_8888)
        fun bytes()=ByteArrayOutputStream().also{assertTrue(bmp.compress(Bitmap.CompressFormat.PNG,100,it))}.toByteArray()
        try{
            bmp.eraseColor(Color.WHITE)
            Canvas(bmp).drawText("LIBRARY HOURS",80f,200f,Paint(Paint.ANTI_ALIAS_FLAG).apply{
                color=Color.BLACK;textSize=97f;typeface=Typeface.DEFAULT_BOLD
            })
            fixture("png","image/png",bytes()){ uri ->
                val proof=runBlocking {PhotoText.read(r,uri)} as PhotoText.Result.Found
                assertEquals("LIBRARY HOURS",proof.text.trim())
            }
            bmp.eraseColor(Color.WHITE)
            fixture("png","image/png",bytes()){uri ->
                assertEquals(PhotoText.Result.Blank,runBlocking {PhotoText.read(r,uri)})
            }
        } finally {bmp.recycle()}
    }
    @Test fun readsImageDimensionsFromHeaderWithoutResizing() {
        val bmp=Bitmap.createBitmap(640,360,Bitmap.Config.ARGB_8888)
        val bytes=try{ByteArrayOutputStream().also{assertTrue(bmp.compress(Bitmap.CompressFormat.PNG,100,it))}.toByteArray()}
            finally{bmp.recycle()}
        assertTrue(ImageFacts.accepts("What are the dimensions of this image?"))
        fixture("png","image/png",bytes){uri ->
            val facts=checkNotNull(AndroidImageFacts.inspect(r,uri))
            assertEquals(640,facts.width)
            assertEquals(360,facts.height)
            assertEquals("PNG",facts.format)
            assertEquals("16:9",facts.rows().toMap()["Aspect ratio"])
        }
    }
    @Test fun sameFilenameInTwoFoldersKeepsEachArchiveEntryDistinct() {
        assertTrue(ZipPreview.matches("What's inside this ZIP file?"))
        val output=ByteArrayOutputStream()
        ZipOutputStream(output).use{ zip ->
            listOf("week1/notes.txt" to "first", "week2/notes.txt" to "second").forEach{(path,text)->
                zip.putNextEntry(ZipEntry(path));zip.write(text.toByteArray());zip.closeEntry()
            }
        }
        fixture("zip","application/zip",output.toByteArray()){uri ->
            val archive=checkNotNull(ZipPreview.inspect(ctx.cacheDir,r,uri))
            assertEquals(listOf("week1/notes.txt","week2/notes.txt"),archive.items.map{it.path})
            val chosen=archive.items.single{it.path=="week2/notes.txt"}
            assertArrayEquals("second".toByteArray(),ZipPreview.extract(ctx.cacheDir,archive,chosen))
        }
    }
}
