package com.universal.agent
import android.content.ContentValues
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.graphics.pdf.PdfRenderer
import android.provider.MediaStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import com.universal.agent.storage.SecureSettings
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.util.regex.Pattern
import kotlin.random.Random

@RunWith(AndroidJUnit4::class)
class EmulatorPhotoPdfTest {
    @Test fun usesSystemPickerAndSavesOnePagePdf(){
        val i=InstrumentationRegistry.getInstrumentation()
        assumeTrue(android.os.Build.HARDWARE.contains("ranchu") &&
            InstrumentationRegistry.getArguments().getString("study")=="orbit-profile-qa")
        val c=i.targetContext
        val r=c.contentResolver
        val cfg=SecureSettings(c)
        cfg.setupDone=true
        val calls=cfg.requests
        val bitmap=Bitmap.createBitmap(1600,800,Bitmap.Config.ARGB_8888)
        val random=Random(72)
        val pixels=IntArray(1600*800){0xff000000.toInt() or random.nextInt(0x1000000)}
        bitmap.setPixels(pixels,0,1600,0,0,1600,800)
        val source=ByteArrayOutputStream().also{bitmap.compress(Bitmap.CompressFormat.JPEG,95,it)}.toByteArray()
        bitmap.recycle()
        val name="orbit-qa-pdf-source.jpg"
        val downloads=MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val uri=checkNotNull(r.insert(downloads,ContentValues().apply{
            put(MediaStore.Images.Media.DISPLAY_NAME,name); put(MediaStore.Images.Media.MIME_TYPE,"image/jpeg")
            put(MediaStore.Images.Media.IS_PENDING,1); put(MediaStore.Images.Media.RELATIVE_PATH,"Pictures/")
        }))
        try {
            checkNotNull(r.openOutputStream(uri)).use{it.write(source)}
            r.update(uri,ContentValues().apply{put(MediaStore.Images.Media.IS_PENDING,0)},null,null)
            val native=checkNotNull(com.universal.agent.core.PhotoPdf.create(r,uri))
            assertTrue(native.pdf.take(5).toByteArray().toString(Charsets.US_ASCII)=="%PDF-")
            val temporary=java.io.File.createTempFile("orbit-pdf-", ".pdf",c.cacheDir)
            try{
                temporary.writeBytes(native.pdf)
                PdfRenderer(ParcelFileDescriptor.open(temporary,ParcelFileDescriptor.MODE_READ_ONLY)).use{ doc ->
                    assertEquals(1,doc.pageCount)
                    doc.openPage(0).use{page->
                        assertEquals(842,page.width)
                        assertEquals(595,page.height)
                        val render=Bitmap.createBitmap(256,181,Bitmap.Config.ARGB_8888)
                        try {
                            render.eraseColor(0xffffffff.toInt())
                            page.render(render,null,null,PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            assertTrue(render.getPixel(127,90)!=0xffffffff.toInt())
                        }finally{render.recycle()}
                    }
                }
            }finally{temporary.delete()}
            assertFalse(com.universal.agent.core.PhotoCopy.writeBytes(r,uri,uri,native.pdf))
            i.sendStatus(2,Bundle().apply{putString("profileCase","0 PASS PDF render and source overwrite guard")})
            val d=UiDevice.getInstance(i)
            Configurator.getInstance().waitForIdleTimeout=500
            fun t(s:String)=By.pkg(c.packageName).text(s)
            fun found(sel:BySelector,time:Long=8000)=d.wait(Until.findObject(sel),time)
            fun picker()=d.wait(Until.hasObject(By.pkg("com.android.documentsui")),6500) ||
                d.currentPackageName?.endsWith("documentsui")==true
            fun clickFresh(sel:BySelector,time:Long=3200):Boolean {
                repeat(3) {
                    val obj=found(sel,time) ?: return false
                    try { obj.click(); return true } catch(_:StaleObjectException) { }
                }
                return false
            }
            fun root(label:String) {
                clickFresh(By.descContains("Show roots"))
                clickFresh(By.text(label))
            }
            fun image():UiObject2? {
                // The thumbnail also exposes a separate Preview action; select the actual file label.
                clickFresh(By.desc(Pattern.compile("(?i)^(?:switch to )?list view$")),1200)
                return found(By.text(name),3000) ?: found(By.text("orbit-qa-pdf-source"),1600)
            }
            c.startActivity(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            val field=By.pkg(c.packageName).clazz("android.widget.EditText").enabled(true)
            checkNotNull(found(field,11000)).text="Bu fotoğrafı PDF yap"
            checkNotNull(found(By.desc("Görevi başlat").enabled(true))).click()
            checkNotNull(found(t("JPEG seç"))){"JPEG consent"}.click()
            assertTrue("source picker",picker())
            var original=image()
            if(original==null){
                root("Images")
                original=image()
            }
            if(original==null && clickFresh(By.text("Pictures"))){original=image()}
            if(original==null) {
                val capture=java.io.File(c.cacheDir,"orbit-picker-test.xml")
                d.dumpWindowHierarchy(capture)
                val labels=Regex("""(?:text|content-desc)="([^"]+)"""").findAll(capture.readText())
                    .map{it.groupValues[1]}.distinct().take(50).joinToString(" | ")
                error("Original fixture not visible. Picker labels: "+labels)
            }
            original.click()
            if(!d.wait(Until.hasObject(t("1 sayfa • A4 yatay")),3500) &&
                d.currentPackageName?.endsWith("documentsui")==true){
                clickFresh(By.text(Pattern.compile("^(?:select|open|add|done)(?:\\s*\\(1\\))?$",Pattern.CASE_INSENSITIVE)),1800)
            }
            if(!d.wait(Until.hasObject(t("1 sayfa • A4 yatay")),9500)){
                val capture=java.io.File(c.cacheDir,"orbit-photo-preview-test.xml")
                d.dumpWindowHierarchy(capture)
                val labels=Regex("""(?:text|content-desc)="([^"]+)"""").findAll(capture.readText())
                    .map{it.groupValues[1]}.distinct().take(55).joinToString(" | ")
                error("Preview not visible, package "+d.currentPackageName+": "+labels)
            }
            assertTrue(d.wait(Until.hasObject(t("PDF hazır")),4500))
            i.sendStatus(2,Bundle().apply{putString("profileCase","1 PASS one A4 landscape page")})
            checkNotNull(found(t("PDF’yi kaydet"))).click()
            assertTrue("save picker",picker())
            val save=By.text(Pattern.compile("^save$",Pattern.CASE_INSENSITIVE))
            var saveButton=found(save,6000)
            if(saveButton==null){root("Downloads");saveButton=found(save,6500)}
            checkNotNull(saveButton){"save button"}.click()
            assertTrue("save confirmation",d.wait(Until.hasObject(t("PDF kaydedildi.")),9000))
            assertArrayEquals(source,checkNotNull(r.openInputStream(uri)).use{it.readBytes()})
            assertEquals(calls,cfg.requests)
            i.sendStatus(2,Bundle().apply{putString("profileCase","2 PASS saved, original bytes unchanged")})
        }finally{r.delete(uri,null,null)}
    }
}