package com.universal.agent

import android.content.ContentValues
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import com.universal.agent.core.PhotoPdf
import com.universal.agent.storage.SecureSettings
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.regex.Pattern

@RunWith(AndroidJUnit4::class)
class EmulatorMultiPhotoPdfTest {
    @Test fun preservesPageOrderAndSavesThroughAndroid(){
        val i=InstrumentationRegistry.getInstrumentation()
        assumeTrue(android.os.Build.HARDWARE.contains("ranchu") &&
            InstrumentationRegistry.getArguments().getString("study")=="orbit-profile-qa")
        val c=i.targetContext
        val r=c.contentResolver
        val cfg=SecureSettings(c)
        cfg.setupDone=true
        val calls=cfg.requests
        val made=mutableListOf<Pair<Uri,ByteArray>>()
        val bName="orbit-qa-b-blue.jpg"
        val aName="orbit-qa-a-red.jpg"
        fun photo(name:String,w:Int,h:Int,color:Int):Uri{
            val bitmap=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
            val bytes=try {
                bitmap.eraseColor(color)
                ByteArrayOutputStream().also{assertTrue(bitmap.compress(Bitmap.CompressFormat.JPEG,93,it))}.toByteArray()
            }finally{bitmap.recycle()}
            val uri=checkNotNull(r.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,ContentValues().apply{
                put(MediaStore.Images.Media.DISPLAY_NAME,name);put(MediaStore.Images.Media.MIME_TYPE,"image/jpeg")
                put(MediaStore.Images.Media.IS_PENDING,1);put(MediaStore.Images.Media.RELATIVE_PATH,"Pictures/")
            }))
            made+=uri to bytes
            checkNotNull(r.openOutputStream(uri)).use{it.write(bytes)}
            r.update(uri,ContentValues().apply{put(MediaStore.Images.Media.IS_PENDING,0)},null,null)
            return uri
        }
        try{
            val a=photo(aName,420,800,Color.RED)
            val b=photo(bName,800,420,Color.BLUE)
            assertNull(PhotoPdf.createPages(r,listOf(a,a)))
            val pdf=checkNotNull(PhotoPdf.createPages(r,listOf(b,a)))
            assertEquals(2,pdf.pages)
            val f=File.createTempFile("orbit-two-pages-", ".pdf",c.cacheDir)
            try{
                f.writeBytes(pdf.pdf)
                PdfRenderer(ParcelFileDescriptor.open(f,ParcelFileDescriptor.MODE_READ_ONLY)).use{renderer->
                    assertEquals(2,renderer.pageCount)
                    for(n in 0..1){
                        renderer.openPage(n).use{page->
                            assertEquals(if(n==0)842 else 595,page.width)
                            val sample=Bitmap.createBitmap(120,120,Bitmap.Config.ARGB_8888)
                            try{
                                sample.eraseColor(Color.WHITE)
                                page.render(sample,null,null,PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                val mid=sample.getPixel(60,60)
                                assertTrue(if(n==0)Color.blue(mid)>200 && Color.red(mid)<50 else Color.red(mid)>200 && Color.blue(mid)<50)
                            }finally{sample.recycle()}
                        }
                    }
                }
            }finally{f.delete()}
            i.sendStatus(2,Bundle().apply{putString("profileCase","0 PASS 2 rendered pages, blue before red, duplicate rejected")})
            val d=UiDevice.getInstance(i)
            Configurator.getInstance().waitForIdleTimeout=500
            fun t(s:String)=By.pkg(c.packageName).text(s)
            fun node(sel:BySelector,millis:Long=6500)=d.wait(Until.findObject(sel),millis)
            fun tap(sel:BySelector,millis:Long=2500):Boolean {
                repeat(3){val item=node(sel,millis)?:return false
                    try{item.click();return true}catch(_:StaleObjectException){}
                }
                return false
            }
            fun root(label:String){tap(By.descContains("Show roots"));tap(By.text(label))}
            fun choose(name:String){
                assertTrue(tap(t("Sayfa ekle"),7000))
                tap(By.desc(Pattern.compile("(?i)^(?:switch to )?list view$")),1300)
                if(!tap(By.text(name),2400)){
                    root("Images")
                    tap(By.desc(Pattern.compile("(?i)^(?:switch to )?list view$")),1300)
                    if(!tap(By.text(name),2700)){
                        tap(By.text("Pictures"))
                        assertTrue("photo list "+name,tap(By.text(name),6500))
                    }
                }
            }
            c.startActivity(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            checkNotNull(node(By.pkg(c.packageName).clazz("android.widget.EditText").enabled(true),10000)).text="İki fotoğrafı tek PDF yap"
            assertTrue(tap(By.desc("Görevi başlat").enabled(true)))
            assertTrue("prepare disabled with zero pages",d.wait(Until.hasObject(t("PDF hazırlamak için en az iki fotoğraf ekle.")),5500))
            choose(bName)
            assertTrue(d.wait(Until.hasObject(t("Sayfa 1: "+bName)),6100))
            assertTrue("prepare disabled with one page",d.wait(Until.hasObject(t("PDF hazırlamak için en az iki fotoğraf ekle.")),5500))
            choose(aName)
            assertTrue(d.wait(Until.hasObject(t("Sayfa 2: "+aName)),6100))
            i.sendStatus(2,Bundle().apply{putString("profileCase","1 PASS two files in manual order")})
            assertTrue(tap(t("PDF’yi hazırla").enabled(true)))
            assertTrue(d.wait(Until.hasObject(t("2 sayfa • A4")),13000))
            assertTrue(tap(t("PDF’yi kaydet")))
            val save=By.text(Pattern.compile("^save$",Pattern.CASE_INSENSITIVE))
            if(!tap(save,5500)){root("Downloads");assertTrue(tap(save,6000))}
            assertTrue("successful write",d.wait(Until.hasObject(t("PDF kaydedildi.")),9500))
            for((uri,expected) in made) assertArrayEquals(expected,checkNotNull(r.openInputStream(uri)).use{it.readBytes()})
            assertEquals(calls,cfg.requests)
            i.sendStatus(2,Bundle().apply{putString("profileCase","2 PASS 2-page PDF saved, both inputs unchanged")})
        }finally{made.forEach{r.delete(it.first,null,null)}}
    }
}