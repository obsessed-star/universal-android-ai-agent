package com.universal.agent

import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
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
class EmulatorRecentPromptSweepTest {
    data class Case(val id:String,val prompt:String,val evidence:String,val close:String)
    @Test fun allFourRecentTasksAcceptNaturalTurkishAndKeepActionsUnconfirmed(){
        val i=InstrumentationRegistry.getInstrumentation()
        assumeTrue(android.os.Build.HARDWARE.contains("ranchu") &&
            InstrumentationRegistry.getArguments().getString("study")=="orbit-profile-qa")
        val c=i.targetContext
        val cfg=SecureSettings(c);cfg.setupDone=true
        val calls=cfg.requests
        val d=UiDevice.getInstance(i)
        Configurator.getInstance().waitForIdleTimeout=440
        val field=By.pkg(c.packageName).clazz("android.widget.EditText")
        fun t(s:String)=By.pkg(c.packageName).text(s)
        fun x(s:BySelector)=checkNotNull(d.wait(Until.findObject(s),11000)){"Missing "+s+" in "+d.currentPackageName+
            "; visible="+d.findObjects(By.text(Pattern.compile(".+"))).mapNotNull{it.text}.joinToString(" / ")}
        fun tap(s:BySelector){
            repeat(4){
                try{x(s).click();return}catch(_:StaleObjectException){SystemClock.sleep(240)}
            }
            error("Unstable selector "+s)
        }
        fun launch(){c.startActivity(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))}
        launch()
        if(!d.wait(Until.hasObject(field),6500)){
            d.findObject(By.pkg("android").text(Pattern.compile("(?i)^wait$")))?.click()
            d.wakeUp();d.pressHome();launch()
        }
        val cases=listOf(
            Case("Q1","Metni QR koda çevir: Bugün çay saat 4’te.","Bugün çay saat 4’te.","Kapat"),
            Case("Q2","Şu yazıyı karekoda çevir: Kapı: 03, Çarşamba.","Kapı: 03, Çarşamba.","Kapat"),
            Case("Q3","Bu yazıyı QR koduna çevirir misin: İkinci kat, saat 14.30","İkinci kat, saat 14.30","Kapat"),
            Case("Q4","Metin qr kdu oluştur: Görüşme No: 007","Görüşme No: 007","Kapat"),
            Case("F1","Lütfen iki resmi alt alta koy.","Alt alta","Vazgeç"),
            Case("F2","Bu iki resmi kırpmadan yan yana getirir misin?","Yan yana","Vazgeç"),
            Case("F3","İki fotoyu üst üste değil yan yana koy.","Yan yana","Vazgeç"),
            Case("F4","İki fotğrafı yanyana birleştir.","Yan yana","Vazgeç"),
            Case("V1","Lütfen vardiyamı kaydet: 2031-01-31 20.00 ile 02.00, 30 dk mola","Net: 5 saat 30 dakika","Vazgeç"),
            Case("V2","Bu ay kaç saat çalıştım?","Toplam net: 0 dakika","Kapat"),
            Case("V3","Vardiya defterime işle: 2031-01-31 20:00-02:00, 30 dakika mola","Net: 5 saat 30 dakika","Vazgeç"),
            Case("V4","Vardya kayıtlarım: 2031-01","Toplam net: 0 dakika","Kapat"),
            Case("K1","Lütfen Aras kargo takip kodu: 001234567890.","Takip kodu: 001234567890","Vazgeç"),
            Case("K2","PTT kargom nerede: RR 000012345 TR","Takip kodu: RR000012345TR","Vazgeç"),
            Case("K3","Aras gönderimi sorgular mısın: 000012345678","Takip kodu: 000012345678","Vazgeç"),
            Case("K4","Yurtiçi kargo takp: 000987654321","Takip kodu: 000987654321","Vazgeç"),
        )
        val fail=mutableListOf<String>()
        for((id,prompt,evidence,close) in cases){
            try{
                x(field).text=prompt
                tap(By.desc("Görevi başlat").enabled(true))
                x(By.pkg(c.packageName).textContains(evidence))
                assertEquals(c.packageName,d.currentPackageName)
                tap(t(close))
                i.sendStatus(2,Bundle().apply{putString("profileCase",id+" PASS")})
            }catch(e:Exception){
                fail.add(id+": "+e.message)
                if(d.currentPackageName==c.packageName&&!d.hasObject(field))d.pressBack()
                if(!d.wait(Until.hasObject(field),2000))launch()
            }
        }
        assertEquals(calls,cfg.requests)
        assertTrue(fail.joinToString("\n"),fail.isEmpty())
    }
}