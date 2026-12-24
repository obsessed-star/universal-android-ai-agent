package com.universal.agent

import android.content.ContentValues
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.provider.MediaStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import com.universal.agent.storage.SecureSettings
import java.io.ByteArrayOutputStream
import java.util.regex.Pattern
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PhysicalPhotoPairTest{
    @Test fun userPicksTwoSourcesAndSavesExactLayout(){
        val i=InstrumentationRegistry.getInstrumentation()
        val args=InstrumentationRegistry.getArguments()
        assumeTrue(android.os.Build.MODEL == "NX799J"&&args.getString("study")=="orbit-own-redmagic")
        val stack=args.getString("stack")=="yes"
        val c=i.targetContext
        val cfg=SecureSettings(c);check(cfg.setupDone) { "Complete Zerage setup first" }; Configurator.getInstance().uiAutomationFlags=android.app.UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES
        val calls=cfg.requests
        val r=c.contentResolver
        val d=UiDevice.getInstance(i)
        Configurator.getInstance().waitForIdleTimeout=550
        fun sample(name:String,w:Int,h:Int,color:Int,png:Boolean):Pair<android.net.Uri,ByteArray>{
            val b=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
            b.eraseColor(color)
            val bytes=ByteArrayOutputStream().also{b.compress(if(png)Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG,95,it)}.toByteArray()
            b.recycle()
            val uri=checkNotNull(r.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI,ContentValues().apply{
                put(MediaStore.Downloads.DISPLAY_NAME,name)
                put(MediaStore.Downloads.MIME_TYPE,if(png)"image/png" else "image/jpeg")
                put(MediaStore.Downloads.IS_PENDING,1);put(MediaStore.Downloads.RELATIVE_PATH,"Download/")
            }))
            checkNotNull(r.openOutputStream(uri)).use{it.write(bytes)}
            r.update(uri,ContentValues().apply{put(MediaStore.Downloads.IS_PENDING,0)},null,null)
            return uri to bytes
        }
        fun mark(v:String){i.sendStatus(2,Bundle().apply{putString("profileCase",v)})}
        fun x(s:BySelector,ms:Long=11000)=checkNotNull(d.wait(Until.findObject(s),ms)){"Missing "+s+" in "+d.currentPackageName+""}
        fun t(s:String)=By.pkg(c.packageName).text(s)
        fun tap(s:BySelector){
            repeat(4){
                try{x(s).click();return}catch(_:StaleObjectException){SystemClock.sleep(240)}
            }
            error("Unstable UI "+s)
        }
        fun downloads(){
            tap(By.desc(Pattern.compile("(?i).*(show roots|kök|kökler|gezinme çekmecesi|navigation drawer).*")));tap(By.text(Pattern.compile("(?i)^(Downloads|İndirilenler|İndirilen Dosyalar)$")))
        }
        fun pick(name:String){
            downloads()
            d.wait(Until.findObject(By.desc(Pattern.compile("(?i)^(?:switch to )?(?:list view|liste görünümü|liste görünümüne geç)$"))),1000)?.let{
                try{it.click()}catch(_:StaleObjectException){}
            }
            val selector=By.text(Pattern.compile("^"+name+"(?:\\.(?:jpg|png))?$",Pattern.CASE_INSENSITIVE))
            val found=d.wait(Until.findObject(selector),2200)
            if(found!=null){found.click();return}
            val search=d.wait(Until.findObject(By.desc(Pattern.compile("(?i)^(Search|Ara)$"))),2400)
            if(search!=null){
                search.click()
                val box=d.wait(Until.findObject(By.clazz("android.widget.EditText")),3500)
                if(box!=null){
                    box.text=name
                    d.pressEnter()
                }
            }
            tap(selector)
        }
        fun launch(){c.startActivity(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))}
        val (a,originalA)=sample("orbit-physical-qa-dec15-pair-a.jpg",400,200,Color.RED,false)
        val (b,originalB)=sample("orbit-physical-qa-dec15-pair-b.png",100,300,Color.BLUE,true)
        try{
            val field=By.pkg(c.packageName).clazz("android.widget.EditText")
            launch()
            if(!d.wait(Until.hasObject(field),6500)){
                d.findObject(By.pkg("android").text(Pattern.compile("(?i)^wait$")))?.click()
                d.wakeUp();d.pressHome();launch()
            }
            fun submit(){
                x(field).text=if(stack)"Fotoğrafları birleştir, altalta olsun" else "İki fotoğrafı yan yana koy"
                tap(By.desc("Görevi başlat").enabled(true))
            }
            submit()
            tap(t("İlk fotoğrafı seç"));pick("orbit-physical-qa-dec15-pair-a")
            SystemClock.sleep(650);tap(t("İkinci fotoğrafı seç"));pick("orbit-physical-qa-dec15-pair-a")
            x(By.pkg(c.packageName).textContains("Aynı dosya iki kez seçildi"))
            tap(t("Kapat"))
            mark("1 PASS duplicate rejected")
            submit()
            tap(t("İlk fotoğrafı seç"));pick("orbit-physical-qa-dec15-pair-a")
            SystemClock.sleep(650);tap(t("İkinci fotoğrafı seç"));pick("orbit-physical-qa-dec15-pair-b")
            x(t(if(stack)"400 × 500 piksel" else "500 × 300 piksel"))
            tap(t("Yeni JPEG kaydet"))
            downloads()
            checkNotNull(d.wait(Until.findObject(By.clazz("android.widget.EditText").textContains("orbit-birlestirilmis-fotograf")),6500)){"QA filename field"}.text="orbit-test-dev227-pair.jpg"; tap(By.text(Pattern.compile("(?i)^(save|kaydet)$")))
            x(t("Birleştirilmiş fotoğraf kaydedildi."))
            val raw=ParcelFileDescriptor.AutoCloseInputStream(i.uiAutomation.executeShellCommand(
                "cat /sdcard/Download/orbit-test-dev227-pair.jpg")).use{it.readBytes()}
            val result=checkNotNull(BitmapFactory.decodeByteArray(raw,0,raw.size))
            try{
                assertEquals(if(stack)400 else 500,result.width)
                assertEquals(if(stack)500 else 300,result.height)
                assertTrue(Color.red(result.getPixel(40,80))>230)
                assertTrue(Color.blue(result.getPixel(if(stack)180 else 450,if(stack)270 else 80))>230)
                assertTrue(Color.green(result.getPixel(if(stack)20 else 40,if(stack)260 else 10))>230)
            }finally{result.recycle()}
            mark("2 PASS output order dimensions and padding")
            assertArrayEquals(originalA,checkNotNull(r.openInputStream(a)).use{it.readBytes()})
            assertArrayEquals(originalB,checkNotNull(r.openInputStream(b)).use{it.readBytes()})
            assertEquals(calls,cfg.requests)
            mark("3 PASS source bytes unchanged")
        }finally{r.delete(a,null,null);r.delete(b,null,null)}
    }
}