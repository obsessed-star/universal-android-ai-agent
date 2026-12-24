package com.universal.agent

import android.content.Intent
import android.graphics.BitmapFactory
import android.os.Bundle
import android.os.ParcelFileDescriptor
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import com.google.zxing.BinaryBitmap
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.universal.agent.storage.SecureSettings
import java.util.regex.Pattern
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PhysicalTextQrTest{
    @Test fun keepsTextLocalAndWritesScannablePng(){
        val i=InstrumentationRegistry.getInstrumentation()
        assumeTrue(android.os.Build.MODEL == "NX799J" &&
            InstrumentationRegistry.getArguments().getString("study")=="orbit-own-redmagic")
        val c=i.targetContext
        val cfg=SecureSettings(c)
        check(cfg.setupDone) { "Complete Zerage setup first" }; Configurator.getInstance().uiAutomationFlags=android.app.UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES
        val calls=cfg.requests
        val d=UiDevice.getInstance(i)
        Configurator.getInstance().waitForIdleTimeout=550
        fun t(s:String)=By.pkg(c.packageName).text(s)
        fun tap(s:BySelector){
            repeat(4){
                val n=checkNotNull(d.wait(Until.findObject(s),11000)){"Missing "+s+" in "+d.currentPackageName}
                try{n.click();return}catch(_:StaleObjectException){}
            }
            error("Unstable selector "+s)
        }
        val field=By.pkg(c.packageName).clazz("android.widget.EditText")
        fun submit(text:String){
            checkNotNull(d.wait(Until.findObject(field),11000)).text=text
            tap(By.desc("Görevi başlat").enabled(true))
        }
        fun mark(s:String){i.sendStatus(2,Bundle().apply{putString("profileCase",s)})}
        fun launch(){c.startActivity(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))}
        launch()
        if(!d.wait(Until.hasObject(field),5500)){ d.wakeUp(); launch() }
        assertTrue("Zerage did not open: "+d.currentPackageName,d.wait(Until.hasObject(field),17000))
        submit("QR metni:")
        assertTrue(d.wait(Until.hasObject(By.pkg(c.packageName).textContains("Kısa bir metin yaz")),8500))
        tap(t("Kapat"))
        mark("1 PASS empty input stays in Zerage")
        val url=if(InstrumentationRegistry.getArguments().getString("alt")=="yes")"Buluşma: 14.00, ÖĞRENCİ salonu." else "KÜTÜPHANE: İkinci Kat; 2 kişi."
        submit((if(InstrumentationRegistry.getArguments().getString("alt")=="yes")"Yazı QR kodu oluştur: " else "Metni QR koda çevir: ")+url)
        assertTrue(d.wait(Until.hasObject(t(url)),8500))
        assertTrue(d.wait(Until.hasObject(By.desc("Metnin QR kodu")),8500))
        assertEquals(c.packageName,d.currentPackageName)
        mark("2 PASS QR preview without browser")
        tap(t("PNG kaydet"))
        tap(By.desc(Pattern.compile("(?i).*(show roots|kök|kökler|gezinme çekmecesi|navigation drawer).*")))
        tap(By.text(Pattern.compile("(?i)^(Downloads|İndirilenler|İndirilen Dosyalar)$")))
        checkNotNull(d.wait(Until.findObject(By.clazz("android.widget.EditText").textContains("orbit-metin-qr")),6500)){"QA filename field"}.text="orbit-test-dev227-qr.png"; tap(By.text(Pattern.compile("(?i)^(save|kaydet)$")))
        assertTrue(d.wait(Until.hasObject(t("QR kodu PNG olarak kaydedildi.")),12000))
        val bytes=ParcelFileDescriptor.AutoCloseInputStream(i.uiAutomation.executeShellCommand(
            "cat /sdcard/Download/orbit-test-dev227-qr.png")).use{it.readBytes()}
        val img=checkNotNull(BitmapFactory.decodeByteArray(bytes,0,bytes.size))
        try{
            val pixels=IntArray(img.width*img.height)
            img.getPixels(pixels,0,img.width,0,0,img.width,img.height)
            val result=QRCodeReader().decode(BinaryBitmap(HybridBinarizer(RGBLuminanceSource(img.width,img.height,pixels))))
            assertEquals(url,result.text)
        }finally{img.recycle()}
        assertEquals(calls,cfg.requests)
        mark("3 PASS saved PNG decodes to the exact literal UTF-8 text")
    }
}
