package com.universal.agent

import android.content.ContentValues
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Bundle
import android.provider.MediaStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import com.universal.agent.storage.SecureSettings
import java.util.regex.Pattern
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EmulatorScreenshotQrTest {
    @Test fun opensOnlySelectedImageAndShowsLiteralWithoutLaunchingBrowser(){
        val i=InstrumentationRegistry.getInstrumentation()
        assumeTrue(android.os.Build.HARDWARE.contains("ranchu") &&
            InstrumentationRegistry.getArguments().getString("study")=="orbit-profile-qa")
        val c=i.targetContext
        val cfg=SecureSettings(c)
        cfg.setupDone=true
        val calls=cfg.requests
        val r=c.contentResolver
        val created=mutableListOf<android.net.Uri>()
        val withQr="orbit-qa-qr-screenshot.png"
        val blank="orbit-qa-no-qr.png"
        val payload="https://example.org/FromScreenshot?day=7#code"
        fun make(name:String,value:String?){
            val uri=checkNotNull(r.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI,ContentValues().apply{
                put(MediaStore.Downloads.DISPLAY_NAME,name)
                put(MediaStore.Downloads.MIME_TYPE,"image/png")
                put(MediaStore.Downloads.RELATIVE_PATH,"Download/")
                put(MediaStore.Downloads.IS_PENDING,1)
            }))
            created.add(uri)
            val bmp=Bitmap.createBitmap(1280,2640,Bitmap.Config.ARGB_8888)
            try{
                bmp.eraseColor(Color.WHITE)
                if(value!=null){
                    val edge=440
                    val bits=QRCodeWriter().encode(value,BarcodeFormat.QR_CODE,edge,edge)
                    val square=Bitmap.createBitmap(IntArray(edge*edge){if(bits[it%edge,it/edge])Color.BLACK else Color.WHITE},edge,edge,Bitmap.Config.ARGB_8888)
                    try{Canvas(bmp).drawBitmap(square,171f,1250f,null)}finally{square.recycle()}
                }
                checkNotNull(r.openOutputStream(uri)).use{assertTrue(bmp.compress(Bitmap.CompressFormat.PNG,100,it))}
            }finally{bmp.recycle()}
            r.update(uri,ContentValues().apply{put(MediaStore.Downloads.IS_PENDING,0)},null,null)
        }
        try{
            make(withQr,payload)
            make(blank,null)
            val d=UiDevice.getInstance(i)
            Configurator.getInstance().waitForIdleTimeout=550
            val field=By.pkg(c.packageName).clazz("android.widget.EditText")
            fun node(s:BySelector)=checkNotNull(d.wait(Until.findObject(s),16000)){"Missing "+s+" in "+d.currentPackageName}
            fun t(s:String)=By.pkg(c.packageName).text(s)
            fun mark(s:String){i.sendStatus(2,Bundle().apply{putString("profileCase",s)})}
            fun launch(){c.startActivity(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))}
            fun pick(s:String){node(field).text=s;node(By.desc("Start task").enabled(true)).click();node(t("Choose image")).click()}
            fun chooseImage(name:String){
                val label=By.pkg("com.android.documentsui").text(Pattern.compile("(?i)^"+Pattern.quote(name.removeSuffix(".png"))+"(?:\\.png)?$"))
                fun optionalTap(s:BySelector){
                    repeat(4){
                        val view=d.wait(Until.findObject(s),1600) ?: return
                        try{view.click();return}catch(_:StaleObjectException){android.os.SystemClock.sleep(250)}
                    }
                }
                val list=By.desc(Pattern.compile("(?i)^(?:switch to )?list view$"))
                if(!d.wait(Until.hasObject(label),1800)){
                    optionalTap(list)
                    if(!d.wait(Until.hasObject(label),1800)){
                        optionalTap(By.descContains("Show roots"))
                        android.os.SystemClock.sleep(550)
                        if(d.hasObject(By.descContains("Hide roots")) || d.hasObject(By.text("Recent")))
                            optionalTap(By.pkg("com.android.documentsui").text("Downloads"))
                        optionalTap(list)
                    }
                }
                if(!d.wait(Until.hasObject(label),8000)){
                    val dump=java.io.ByteArrayOutputStream()
                    d.dumpWindowHierarchy(dump)
                    error("Image not listed: "+dump.toString("UTF-8").let{xml->
                        Regex("""(?:text|content-desc)="([^"]+)"""").findAll(xml).map{it.groupValues[1]}.distinct().toList()
                    })
                }
                repeat(3){try{node(label).click();return}catch(_:StaleObjectException){}}
                error("Image row changed: "+name)
            }
            launch()
            if(!d.wait(Until.hasObject(field),6500)){
                d.findObject(By.pkg("android").text(Pattern.compile("(?i)^wait$")))?.click()
                d.wakeUp();d.pressHome();launch()
            }
            pick("Ekran göruntsündeki QR kodunu oku")
            chooseImage(withQr)
            node(t("QR code contents"))
            node(t(payload))
            assertEquals(c.packageName,d.currentPackageName)
            node(t("Close")).click()
            mark("1 PASS screenshot decoded; browser not launched")
            pick("Fotoğraftan QR tara")
            chooseImage(blank)
            node(t("No QR code found"))
            node(t("Close")).click()
            mark("2 PASS no false code for blank image")
            pick("Bu karekodu oku")
            d.pressBack()
            node(t("QR scan canceled"))
            assertEquals(calls,cfg.requests)
            mark("3 PASS cancel without remote request")
        }finally{created.forEach{r.delete(it,null,null)}}
    }
}