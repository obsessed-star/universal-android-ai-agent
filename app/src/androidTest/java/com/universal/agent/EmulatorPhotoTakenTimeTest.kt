package com.universal.agent

import android.content.ContentValues
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.media.ExifInterface
import android.os.Bundle
import android.provider.MediaStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import com.universal.agent.storage.SecureSettings
import java.io.File
import java.util.regex.Pattern
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EmulatorPhotoTakenTimeTest {
    @Test fun reportsCaptureMetadataAndDoesNotSubstituteEditTime(){
        val i=InstrumentationRegistry.getInstrumentation()
        assumeTrue(android.os.Build.HARDWARE.contains("ranchu") &&
            InstrumentationRegistry.getArguments().getString("study")=="orbit-profile-qa")
        val c=i.targetContext
        val r=c.contentResolver
        val cfg=SecureSettings(c)
        cfg.setupDone=true
        val calls=cfg.requests
        val files=mutableListOf<Pair<android.net.Uri,ByteArray>>()
        fun seed(name:String,capture:Boolean,offset:String?=null){
            val temp=File.createTempFile("orbit-test-exif-",".jpg",c.cacheDir)
            val data=try{
                val image=Bitmap.createBitmap(96,64,Bitmap.Config.ARGB_8888)
                image.eraseColor(Color.CYAN)
                try{temp.outputStream().use{image.compress(Bitmap.CompressFormat.JPEG,90,it)}}finally{image.recycle()}
                val exif=ExifInterface(temp.absolutePath)
                exif.setAttribute(ExifInterface.TAG_DATETIME,"2026:12:15 11:09:12")
                if(capture)exif.setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL,"2024:02:29 15:26:07")
                if(offset!=null)exif.setAttribute(ExifInterface.TAG_OFFSET_TIME_ORIGINAL,offset)
                exif.saveAttributes()
                temp.readBytes()
            }finally{temp.delete()}
            val uri=checkNotNull(r.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI,ContentValues().apply{
                put(MediaStore.Downloads.DISPLAY_NAME,name+".jpg");put(MediaStore.Downloads.MIME_TYPE,"image/jpeg")
                put(MediaStore.Downloads.RELATIVE_PATH,"Download/");put(MediaStore.Downloads.IS_PENDING,1)
            }))
            files.add(uri to data)
            checkNotNull(r.openOutputStream(uri)).use{it.write(data)}
            r.update(uri,ContentValues().apply{put(MediaStore.Downloads.IS_PENDING,0)},null,null)
        }
        try{
            seed("orbit-capture-zoned",true,"+03:00")
            seed("orbit-capture-nozone",true)
            seed("orbit-capture-missing",false)
            val d=UiDevice.getInstance(i)
            Configurator.getInstance().waitForIdleTimeout=550
            fun t(s:String)=By.pkg(c.packageName).text(s)
            fun a(s:BySelector)=checkNotNull(d.wait(Until.findObject(s),10500)){"Missing "+s+" in "+d.currentPackageName}
            fun tap(s:BySelector){
                repeat(3){try{a(s).click();return}catch(_:StaleObjectException){}}
                error("Unstable picker row")
            }
            fun pick(s:String){
                if(!d.hasObject(By.text("Downloads"))){
                    tap(By.descContains("Show roots"));tap(By.text("Downloads"))
                }
                d.wait(Until.findObject(By.desc(Pattern.compile("(?i)^(?:switch to )?list view$"))),1400)?.let{
                    try{it.click()}catch(_:StaleObjectException){}
                }
                tap(By.text(Pattern.compile("^"+s+"(?:\\.jpg)?$")))
            }
            fun mark(s:String){i.sendStatus(2,Bundle().apply{putString("profileCase",s)})}
            fun open(s:String){
                a(By.pkg(c.packageName).clazz("android.widget.EditText")).text=s
                tap(By.desc("Görevi başlat").enabled(true))
                tap(t("JPEG seç"))
            }
            c.startActivity(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            open("Bu fotoğraf ne zaman çekilmiş?")
            pick("orbit-capture-zoned")
            a(t("Çekim bilgisi: 29.02.2024 15:26:07"))
            a(t("Saat farkı: UTC+03:00"))
            tap(t("Kapat"))
            mark("1 PASS EXIF original date and time offset")
            open("Fotoğrafın çekim tarihini söyle")
            pick("orbit-capture-nozone")
            a(t("Çekim bilgisi: 29.02.2024 15:26:07"))
            a(t("Saat dilimi kayıtlı değil."))
            tap(t("Kapat"))
            mark("2 PASS no timezone guessed")
            open("Resim hangi tarihte çekilmiş?")
            pick("orbit-capture-missing")
            a(t("Dosyada geçerli bir çekim tarihi yok. Dosya tarihini çekim tarihi olarak göstermiyorum."))
            tap(t("Kapat"))
            mark("3 PASS edit date not presented as capture")
            open("Şu fotoğraf saat kaçta çekilmiş?")
            d.pressBack()
            a(t("Fotoğraf seçimi iptal edildi."))
            for((uri,data) in files)assertArrayEquals(data,checkNotNull(r.openInputStream(uri)).use{it.readBytes()})
            assertEquals(calls,cfg.requests)
            mark("4 PASS cancelled, original bytes unchanged")
        }finally{files.forEach{r.delete(it.first,null,null)}}
    }
}
