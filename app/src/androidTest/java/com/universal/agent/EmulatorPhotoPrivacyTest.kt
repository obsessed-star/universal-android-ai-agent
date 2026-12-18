package com.universal.agent
import android.content.ContentValues
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.media.ExifInterface
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import com.universal.agent.storage.SecureSettings
import java.io.ByteArrayInputStream
import java.io.File
import java.util.regex.Pattern
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
@RunWith(AndroidJUnit4::class)
class EmulatorPhotoPrivacyTest {
    @Test fun readsAndSanitizesOnlySelectedSyntheticPhotos(){
        val i=InstrumentationRegistry.getInstrumentation()
        assumeTrue(android.os.Build.HARDWARE.contains("ranchu") &&
            InstrumentationRegistry.getArguments().getString("study")=="orbit-profile-qa")
        val c=i.targetContext
        val r=c.contentResolver
        val cfg=SecureSettings(c)
        cfg.setupDone=true
        val calls=cfg.requests
        val samples=linkedMapOf<android.net.Uri,ByteArray>()
        fun seed(name:String,withGps:Boolean){
            val f=File.createTempFile("orbit-test-photo-privacy-",".jpg",c.cacheDir)
            val bytes=try{
                val bmp=Bitmap.createBitmap(180,120,Bitmap.Config.ARGB_8888)
                try{bmp.eraseColor(Color.CYAN);f.outputStream().use{assertTrue(bmp.compress(Bitmap.CompressFormat.JPEG,93,it))}}
                finally{bmp.recycle()}
                val e=ExifInterface(f.absolutePath)
                e.setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL,"2024:02:29 15:26:07")
                if(withGps){
                    e.setAttribute(ExifInterface.TAG_GPS_LATITUDE,"12/1,30/1,0/1")
                    e.setAttribute(ExifInterface.TAG_GPS_LATITUDE_REF,"S")
                    e.setAttribute(ExifInterface.TAG_GPS_LONGITUDE,"20/1,15/1,0/1")
                    e.setAttribute(ExifInterface.TAG_GPS_LONGITUDE_REF,"E")
                }
                e.saveAttributes()
                f.readBytes()
            }finally{f.delete()}
            assertEquals(withGps,ExifInterface(ByteArrayInputStream(bytes)).getLatLong(FloatArray(2)))
            val uri=checkNotNull(r.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI,ContentValues().apply{
                put(MediaStore.Downloads.DISPLAY_NAME,name+".jpg");put(MediaStore.Downloads.MIME_TYPE,"image/jpeg")
                put(MediaStore.Downloads.RELATIVE_PATH,"Download/");put(MediaStore.Downloads.IS_PENDING,1)
            }))
            samples[uri]=bytes
            checkNotNull(r.openOutputStream(uri)).use{it.write(bytes)}
            r.update(uri,ContentValues().apply{put(MediaStore.Downloads.IS_PENDING,0)},null,null)
        }
        try{
            seed("orbit-qa-photo-located",true)
            seed("orbit-qa-photo-no-location",false)
            val d=UiDevice.getInstance(i)
            Configurator.getInstance().waitForIdleTimeout=550
            val field=By.pkg(c.packageName).clazz("android.widget.EditText")
            fun x(s:BySelector)=checkNotNull(d.wait(Until.findObject(s),14000)){"Missing "+s+" in "+d.currentPackageName}
            fun t(s:String)=By.pkg(c.packageName).text(s)
            fun mark(s:String){i.sendStatus(2,Bundle().apply{putString("profileCase",s)})}
            fun tap(s:BySelector,required:Boolean=true){
                repeat(4){
                    val n=d.wait(Until.findObject(s),if(required)14000 else 2000)
                    if(n==null){if(required)error("Missing "+s+" in "+d.currentPackageName) else return}
                    try{n.click();return}catch(_:StaleObjectException){android.os.SystemClock.sleep(220)}
                }
                if(required)error("Unstable "+s)
            }
            fun launch(){c.startActivity(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))}
            fun pick(s:String,name:String){
                x(field).text=s;tap(By.desc("Start task").enabled(true));tap(t("Choose JPEG"))
                val row=By.pkg("com.android.documentsui").text(Pattern.compile("(?i)^"+name+"(?:\\.jpg)?$"))
                val list=By.desc(Pattern.compile("(?i)^(?:switch to )?list view$"))
                if(!d.wait(Until.hasObject(row),1500)){
                    tap(list,false)
                    if(!d.wait(Until.hasObject(row),1500)){tap(By.descContains("Show roots"),false);tap(By.text("Downloads"),false);tap(list,false)}
                }
                tap(row)
            }
            launch()
            if(!d.wait(Until.hasObject(field),6500)){
                d.findObject(By.pkg("android").text(Pattern.compile("(?i)^wait$")))?.click()
                d.wakeUp();d.pressHome();launch()
            }
            pick("Fotoğraftaki konumu göster","orbit-qa-photo-located")
            x(t("Latitude: -12.50000 · Longitude: 20.25000"))
            assertEquals(c.packageName,d.currentPackageName)
            tap(t("Close"))
            mark("1 PASS actual synthetic GPS metadata read without map")
            pick("Fotoğrafta kayıtlı GPS var mı?","orbit-qa-photo-no-location")
            x(t("Could not read the saved location"))
            tap(t("Close"))
            mark("2 PASS missing GPS not guessed")
            pick("Fotoğrafı konum bilgisi olmadan kaydet","orbit-qa-photo-located")
            x(t("Copy ready without location data"))
            tap(t("Save copy"))
            tap(By.descContains("Show roots"));tap(By.text("Downloads"));tap(By.text(Pattern.compile("(?i)^save$")))
            x(t("JPEG copy saved without location data"))
            val copied=ParcelFileDescriptor.AutoCloseInputStream(i.uiAutomation.executeShellCommand("cat /sdcard/Download/orbit-konumsuz.jpg")).use{it.readBytes()}
            val out=ExifInterface(ByteArrayInputStream(copied))
            assertFalse(out.getLatLong(FloatArray(2)))
            assertNull(out.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL))
            for((uri,raw) in samples)assertArrayEquals(raw,checkNotNull(r.openInputStream(uri)).use{it.readBytes()})
            assertEquals(calls,cfg.requests)
            mark("3 PASS separate JPEG has no source GPS/date; originals unchanged")
        }finally{samples.keys.forEach{r.delete(it,null,null)}}
    }
}