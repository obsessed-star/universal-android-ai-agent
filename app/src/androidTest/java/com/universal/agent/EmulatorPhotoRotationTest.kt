package com.universal.agent

import android.content.ContentValues
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Bundle
import android.os.SystemClock
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import com.universal.agent.core.PhotoRotation
import com.universal.agent.storage.SecureSettings
import java.io.ByteArrayOutputStream
import java.util.regex.Pattern
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EmulatorPhotoRotationTest {
    @Test fun rotatesKnownPixelsAndSavesSeparateFile(){
        val i=InstrumentationRegistry.getInstrumentation()
        val args=InstrumentationRegistry.getArguments()
        assumeTrue(android.os.Build.HARDWARE.contains("ranchu") && args.getString("study")=="orbit-profile-qa")
        val left=args.getString("left")=="yes"
        val c=i.targetContext
        val cfg=SecureSettings(c)
        cfg.setupDone=true
        val requests=cfg.requests
        val r=c.contentResolver
        val name="orbit-qa-sideways.jpg"
        val result="orbit-fotograf-cevrilmis.jpg"
        val original=Bitmap.createBitmap(400,260,Bitmap.Config.ARGB_8888)
        Canvas(original).apply{
            drawColor(Color.BLUE)
            drawRect(0f,0f,200f,260f,Paint().apply{color=Color.RED})
        }
        val bytes=ByteArrayOutputStream().also{original.compress(Bitmap.CompressFormat.JPEG,95,it)}.toByteArray()
        original.recycle()
        val uri=checkNotNull(r.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI,ContentValues().apply{
            put(MediaStore.Downloads.DISPLAY_NAME,name);put(MediaStore.Downloads.MIME_TYPE,"image/jpeg")
            put(MediaStore.Downloads.IS_PENDING,1);put(MediaStore.Downloads.RELATIVE_PATH,"Download/")
        }))
        fun mark(s:String){i.sendStatus(2,Bundle().apply{putString("profileCase",s)})}
        fun verify(data:ByteArray,turn:PhotoRotation.Turn){
            val b=checkNotNull(BitmapFactory.decodeByteArray(data,0,data.size))
            try{
                val half=turn==PhotoRotation.Turn.HALF
                assertEquals(if(half)400 else 260,b.width)
                assertEquals(if(half)260 else 400,b.height)
                val a=b.getPixel(40,40)
                val z=b.getPixel(if(half)360 else 40,if(half)40 else 360)
                if(turn==PhotoRotation.Turn.RIGHT){
                    assertTrue(Color.red(a)>225 && Color.blue(z)>225)
                }else{
                    assertTrue(Color.blue(a)>225 && Color.red(z)>225)
                }
            }finally{b.recycle()}
        }
        try{
            checkNotNull(r.openOutputStream(uri)).use{it.write(bytes)}
            r.update(uri,ContentValues().apply{put(MediaStore.Downloads.IS_PENDING,0)},null,null)
            for(turn in PhotoRotation.Turn.entries){
                val out=checkNotNull(PhotoRotation.create(r,uri,turn))
                verify(out.jpeg,turn)
                out.preview.recycle()
            }
            mark("1 PASS pixels verified in all three directions")
            val d=UiDevice.getInstance(i)
            Configurator.getInstance().waitForIdleTimeout=550
            fun t(s:String)=By.pkg(c.packageName).text(s)
            fun f(s:BySelector,ms:Long=7500)=d.wait(Until.findObject(s),ms)
            fun tap(s:BySelector,ms:Long=7500){
                repeat(4){
                    val node=checkNotNull(f(s,ms)){"Missing "+s+" in "+d.currentPackageName}
                    try{node.click();return}catch(_:StaleObjectException){SystemClock.sleep(260)}
                }
                error("File picker view kept changing: "+s)
            }
            fun selectRoot(name:String){
                SystemClock.sleep(350)
                tap(By.descContains("Show roots"))
                tap(By.text(name))
            }
            c.startActivity(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            checkNotNull(f(By.pkg(c.packageName).clazz("android.widget.EditText"),11000)).text=
                if(left)"Belge fotoğrafı yan duruyor, düzelt" else "Bu fotoğrafı sağa çevir"
            tap(By.desc("Görevi başlat").enabled(true))
            if(left)tap(t("Sola 90°"))
            tap(t("JPEG seç"))
            selectRoot("Downloads")
            val label=By.text(Pattern.compile("^orbit-qa-sideways(?:\\.jpg)?$",Pattern.CASE_INSENSITIVE))
            f(By.desc(Pattern.compile("(?i)^(?:switch to )?list view$")),1200)?.let {
                try{it.click()}catch(_:StaleObjectException){}
            }
            tap(label,9500)
            tap(t("Çevrilmiş kopyayı kaydet"),12000)
            // Choose a known synthetic destination, then verify actual saved pixels through emulator shell.
            selectRoot("Downloads")
            tap(By.text(Pattern.compile("(?i)^save$")))
            checkNotNull(f(t("Çevrilmiş kopya kaydedildi."),11000))
            val data=ParcelFileDescriptor.AutoCloseInputStream(i.uiAutomation.executeShellCommand("cat /sdcard/Download/"+result)).use{it.readBytes()}
            verify(data,if(left)PhotoRotation.Turn.LEFT else PhotoRotation.Turn.RIGHT)
            mark("2 PASS saved JPEG dimensions and direction")
            assertArrayEquals(bytes,checkNotNull(r.openInputStream(uri)).use{it.readBytes()})
            assertEquals(requests,cfg.requests)
            mark("3 PASS source bytes unchanged")
        }finally{r.delete(uri,null,null)}
    }
}
