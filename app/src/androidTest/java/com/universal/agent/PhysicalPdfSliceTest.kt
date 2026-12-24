package com.universal.agent
import android.content.ContentValues
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import com.universal.agent.core.PdfSlice
import com.universal.agent.storage.SecureSettings
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.regex.Pattern

@RunWith(AndroidJUnit4::class)
class PhysicalPdfSliceTest {
    @Test fun copiesOnlyRequestedPagesInOrderAndSaves(){
        val i=InstrumentationRegistry.getInstrumentation()
        assumeTrue(android.os.Build.MODEL == "NX799J" &&
            InstrumentationRegistry.getArguments().getString("study")=="orbit-own-redmagic")
        val c=i.targetContext
        val r=c.contentResolver
        val cfg=SecureSettings(c)
        check(cfg.setupDone) { "Complete Zerage setup first" }; Configurator.getInstance().uiAutomationFlags=android.app.UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES
        val calls=cfg.requests
        val doc=PdfDocument()
        val out=ByteArrayOutputStream()
        try {
            listOf(Color.RED,Color.GREEN,Color.BLUE).forEachIndexed{j,color->
                val page=doc.startPage(PdfDocument.PageInfo.Builder(420,595,j+1).create())
                try{page.canvas.drawColor(color)}finally{doc.finishPage(page)}
            }
            doc.writeTo(out)
        }finally{doc.close()}
        val bytes=out.toByteArray()
        val name="orbit-physical-qa-dec15-input.pdf"
        val source=checkNotNull(r.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI,ContentValues().apply{
            put(MediaStore.Downloads.DISPLAY_NAME,name);put(MediaStore.Downloads.MIME_TYPE,"application/pdf")
            put(MediaStore.Downloads.RELATIVE_PATH,"Download/");put(MediaStore.Downloads.IS_PENDING,1)
        }))
        try{
            checkNotNull(r.openOutputStream(source)).use{it.write(bytes)}
            r.update(source,ContentValues().apply{put(MediaStore.Downloads.IS_PENDING,0)},null,null)
            assertEquals(PdfSlice.Result.OutOfRange(3),PdfSlice.create(r,source,listOf(2,9),c.cacheDir))
            val copy=PdfSlice.create(r,source,listOf(3,1),c.cacheDir) as PdfSlice.Result.Ready
            val f=File.createTempFile("orbit-pdf-slice-",".pdf",c.cacheDir)
            try{
                f.writeBytes(copy.bytes)
                PdfRenderer(ParcelFileDescriptor.open(f,ParcelFileDescriptor.MODE_READ_ONLY)).use{pdf->
                    assertEquals(2,pdf.pageCount)
                    for(j in 0..1)pdf.openPage(j).use{page->
                        assertEquals(420,page.width);assertEquals(595,page.height)
                        val preview=Bitmap.createBitmap(84,119,Bitmap.Config.ARGB_8888)
                        try{
                            page.render(preview,null,null,PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            val pixel=preview.getPixel(42,59)
                            assertTrue(if(j==0)Color.blue(pixel)>200 && Color.red(pixel)<50 else Color.red(pixel)>200 && Color.blue(pixel)<50)
                        }finally{preview.recycle()}
                    }
                }
            }finally{f.delete()}
            i.sendStatus(2,Bundle().apply{putString("profileCase","0 PASS page 3 then page 1, invalid page rejected")})
            val d=UiDevice.getInstance(i)
            Configurator.getInstance().waitForIdleTimeout=500
            fun t(s:String)=By.pkg(c.packageName).text(s)
            fun node(sel:BySelector,ms:Long=6500)=d.wait(Until.findObject(sel),ms)
            fun tap(sel:BySelector,ms:Long=5500):Boolean{
                repeat(3){val x=node(sel,ms)?:return false
                    try{x.click();return true}catch(_:StaleObjectException){}
                }
                return false
            }
            fun downloads(){tap(By.desc(Pattern.compile("(?i).*(show roots|kök|kökler|gezinme çekmecesi|navigation drawer).*")),2500);tap(By.text(Pattern.compile("(?i)^(Downloads|İndirilenler|İndirilen Dosyalar)$")),4500)}
            c.startActivity(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            checkNotNull(node(By.pkg(c.packageName).clazz("android.widget.EditText").enabled(true),10500)).text="PDF’den sayfa ayır: 3, 1"
            assertTrue(tap(By.desc("Görevi başlat").enabled(true)))
            assertTrue(d.wait(Until.hasObject(t("Seçilen sayfalar: 3, 1")),5500))
            assertTrue(tap(t("PDF seç")))
            tap(By.desc(Pattern.compile("(?i)^(?:switch to )?list view$")),1500)
            if(!tap(By.text(name),3200)){downloads();assertTrue(tap(By.text(name)))}
            assertTrue(d.wait(Until.hasObject(t("Ayrı PDF hazır")),12000))
            assertTrue(d.wait(Until.hasObject(t("Sayfa sırası: 3, 1")),5000))
            i.sendStatus(2,Bundle().apply{putString("profileCase","1 PASS Android PDF picker and ordered preview")})
            assertTrue(tap(t("Ayrı PDF’yi kaydet")))
            val save=By.text(Pattern.compile("^(save|kaydet|Kaydet)$",Pattern.CASE_INSENSITIVE))
            val nameField=By.clazz("android.widget.EditText").enabled(true); if(!d.hasObject(nameField))downloads(); checkNotNull(node(nameField)).text="orbit-test-dev227-pages.pdf"; assertTrue(tap(save))
            assertTrue(d.wait(Until.hasObject(t("Ayrı PDF kaydedildi.")),9000))
            assertArrayEquals(bytes,checkNotNull(r.openInputStream(source)).use{it.readBytes()})
            assertEquals(calls,cfg.requests)
            i.sendStatus(2,Bundle().apply{putString("profileCase","2 PASS separate saved PDF, input unchanged")})
        }finally{r.delete(source,null,null)}
    }
}