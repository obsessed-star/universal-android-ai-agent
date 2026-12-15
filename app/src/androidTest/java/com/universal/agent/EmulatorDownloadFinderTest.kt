package com.universal.agent

import android.content.ContentValues
import android.content.Intent
import android.graphics.pdf.PdfDocument
import android.os.Bundle
import android.provider.MediaStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import com.universal.agent.storage.SecureSettings
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EmulatorDownloadFinderTest {
    @Test fun startsInDownloadsFiltersPdfAndOnlyReturnsSelectedName(){
        val i=InstrumentationRegistry.getInstrumentation()
        assumeTrue(android.os.Build.HARDWARE.contains("ranchu") &&
            InstrumentationRegistry.getArguments().getString("study")=="orbit-profile-qa")
        val c=i.targetContext
        val cfg=SecureSettings(c)
        cfg.setupDone=true
        val count=cfg.requests
        val r=c.contentResolver
        val keep=mutableListOf<android.net.Uri>()
        fun add(name:String,mime:String){
            val item=checkNotNull(r.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI,ContentValues().apply{
                put(MediaStore.Downloads.DISPLAY_NAME,name);put(MediaStore.Downloads.MIME_TYPE,mime)
                put(MediaStore.Downloads.RELATIVE_PATH,"Download/");put(MediaStore.Downloads.IS_PENDING,1)
            }))
            keep.add(item)
            checkNotNull(r.openOutputStream(item)).use{out->
                if(mime=="application/pdf"){
                    val pdf=PdfDocument()
                    try{
                        val page=pdf.startPage(PdfDocument.PageInfo.Builder(72,72,1).create())
                        pdf.finishPage(page)
                        pdf.writeTo(out)
                    }finally{pdf.close()}
                }else out.write("Orbit QA".toByteArray())
            }
            r.update(item,ContentValues().apply{put(MediaStore.Downloads.IS_PENDING,0)},null,null)
        }
        val pdf="orbit-qa-test-form.pdf"
        val txt="orbit-qa-test-note.txt"
        try{
            add(pdf,"application/pdf")
            add(txt,"text/plain")
            val d=UiDevice.getInstance(i)
            Configurator.getInstance().waitForIdleTimeout=550L
            fun t(s:String)=By.pkg(c.packageName).text(s)
            fun a(s:BySelector)=checkNotNull(d.wait(Until.findObject(s),12000)){"Missing "+s+" in "+d.currentPackageName}
            fun mark(s:String){i.sendStatus(2,Bundle().apply{putString("profileCase",s)})}
            fun open(s:String){
                a(By.pkg(c.packageName).clazz("android.widget.EditText")).text=s
                a(By.desc("Görevi başlat").enabled(true)).click()
                a(t("Dosyaları göster")).click()
                a(By.pkg("com.android.documentsui").text("Downloads"))
            }
            c.startActivity(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            open("İndirdiğim PDF nerede?")
            a(By.pkg("com.android.documentsui").text(pdf))
            val nonPdf=d.findObject(By.pkg("com.android.documentsui").text(txt))
            if(nonPdf!=null){
                nonPdf.click()
                assertTrue("Non-PDF must not return a selection",d.wait(Until.hasObject(By.pkg("com.android.documentsui").text(pdf)),2000))
                assertEquals("com.android.documentsui",d.currentPackageName)
                assertFalse(d.hasObject(t("Seçilen dosya: "+txt)))
            }
            mark("1 PASS Downloads root, PDF only")
            a(By.pkg("com.android.documentsui").text(pdf)).click()
            a(t("Seçilen dosya: "+pdf))
            a(t("Kapat")).click()
            mark("2 PASS selected name returned")
            open("İndirdiğim dosya nereye gitti?")
            a(By.pkg("com.android.documentsui").text(pdf))
            a(By.pkg("com.android.documentsui").text(txt))
            mark("3 PASS Downloads root, all types")
            d.pressBack()
            a(t("Dosya seçimi iptal edildi."))
            assertEquals(count,cfg.requests)
            mark("4 PASS cancelled without selection")
        }finally{keep.forEach{r.delete(it,null,null)}}
    }
}
