package com.universal.agent
import android.content.ContentValues
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.provider.Settings
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import com.universal.agent.storage.SecureSettings
import java.util.regex.Pattern
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
@RunWith(AndroidJUnit4::class)
class EmulatorPhotoTextTest {
    @Test fun extractsTurkishNoticeOfflineThenRejectsBlankAndAllowsCancel(){
        val i=InstrumentationRegistry.getInstrumentation()
        assumeTrue(android.os.Build.HARDWARE.contains("ranchu") &&
            InstrumentationRegistry.getArguments().getString("study")=="orbit-profile-qa")
        val c=i.targetContext
        val cfg=SecureSettings(c)
        cfg.setupDone=true
        val calls=cfg.requests
        val r=c.contentResolver
        val handles=mutableListOf<android.net.Uri>()
        fun shell(command:String){ParcelFileDescriptor.AutoCloseInputStream(i.uiAutomation.executeShellCommand(command)).use{it.readBytes()}}
        val originalAirplane=Settings.Global.getInt(r,Settings.Global.AIRPLANE_MODE_ON,0)!=0
        val originalWifi=Settings.Global.getInt(r,Settings.Global.WIFI_ON,0)!=0
        val notice="orbit-qa-ocr-notice.png"
        val blank="orbit-qa-ocr-blank.png"
        fun make(name:String,withText:Boolean){
            val uri=checkNotNull(r.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI,ContentValues().apply{
                put(MediaStore.Downloads.DISPLAY_NAME,name);put(MediaStore.Downloads.MIME_TYPE,"image/png")
                put(MediaStore.Downloads.RELATIVE_PATH,"Download/");put(MediaStore.Downloads.IS_PENDING,1)
            }))
            handles.add(uri)
            val bmp=Bitmap.createBitmap(1600,850,Bitmap.Config.ARGB_8888)
            try{
                bmp.eraseColor(Color.WHITE)
                if(withText){
                    val p=Paint(Paint.ANTI_ALIAS_FLAG).apply{color=Color.BLACK;textSize=105f;typeface=Typeface.create("sans-serif",Typeface.BOLD)}
                    Canvas(bmp).apply{drawText("KÜTÜPHANE",125f,245f,p);drawText("ÇALIŞMA SALONU",125f,410f,p)}
                }
                checkNotNull(r.openOutputStream(uri)).use{assertTrue(bmp.compress(Bitmap.CompressFormat.PNG,100,it))}
            }finally{bmp.recycle()}
            r.update(uri,ContentValues().apply{put(MediaStore.Downloads.IS_PENDING,0)},null,null)
        }
        try{
            shell("cmd connectivity airplane-mode enable")
            shell("svc wifi disable")
            assertEquals(1,Settings.Global.getInt(r,Settings.Global.AIRPLANE_MODE_ON,0))
            make(notice,true);make(blank,false)
            val d=UiDevice.getInstance(i)
            Configurator.getInstance().waitForIdleTimeout=550
            val field=By.pkg(c.packageName).clazz("android.widget.EditText")
            fun find(s:BySelector,ms:Long=22000)=d.wait(Until.findObject(s),ms)
            fun node(s:BySelector)=checkNotNull(find(s)){"Missing "+s+" in "+d.currentPackageName}
            fun t(s:String)=By.pkg(c.packageName).text(s)
            fun tap(s:BySelector,required:Boolean=true){
                repeat(4){
                    val a=find(s,if(required)14000 else 1800)?:if(required)error("Missing "+s+" in "+d.currentPackageName)else return
                    try{a.click();return}catch(_:StaleObjectException){android.os.SystemClock.sleep(220)}
                }
                if(required)error("Unstable "+s)
            }
            fun mark(s:String){i.sendStatus(2,Bundle().apply{putString("profileCase",s)})}
            fun launch(){c.startActivity(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))}
            fun open(s:String){node(field).text=s;tap(By.desc("Görevi başlat").enabled(true));tap(t("Görsel seç"))}
            fun choose(name:String){
                val row=By.pkg("com.android.documentsui").text(Pattern.compile("(?i)^"+Pattern.quote(name.removeSuffix(".png"))+"(?:\\.png)?$"))
                val list=By.desc(Pattern.compile("(?i)^(?:switch to )?list view$"))
                if(find(row,1300)==null){
                    tap(list,false)
                    if(find(row,1500)==null){
                        tap(By.descContains("Show roots"),false)
                        android.os.SystemClock.sleep(500)
                        tap(By.text("Downloads"),false)
                        tap(list,false)
                    }
                }
                tap(row)
            }
            launch()
            if(!d.wait(Until.hasObject(field),6500)){
                d.findObject(By.pkg("android").text(Pattern.compile("(?i)^wait$")))?.click()
                d.wakeUp();d.pressHome();launch()
            }
            open("Fotograftki yazıyı bana oku")
            choose(notice)
            node(t("Fotoğraftan okunan yazı"))
            node(By.pkg(c.packageName).textContains("KÜTÜPHANE"))
            node(By.pkg(c.packageName).textContains("ÇALIŞMA SALONU"))
            tap(t("Kapat"))
            mark("1 PASS exact Turkish OCR in airplane mode")
            open("Bu resimde ne yazıyor?")
            choose(blank)
            node(By.pkg(c.packageName).textContains("Okunabilir yazı bulunamadı."))
            tap(t("Kapat"))
            mark("2 PASS no invented text on blank image")
            open("Fotoğrafı yazıya çevir")
            d.pressBack()
            node(t("Görsel seçimi iptal edildi."))
            assertEquals(calls,cfg.requests)
            mark("3 PASS selected-image flow cancelled without remote interpreter")
        }finally{
            handles.forEach{r.delete(it,null,null)}
            shell(if(originalAirplane)"cmd connectivity airplane-mode enable" else "cmd connectivity airplane-mode disable")
            shell(if(originalWifi)"svc wifi enable" else "svc wifi disable")
        }
    }
}