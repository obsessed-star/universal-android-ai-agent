package com.universal.agent

import android.app.Activity
import android.app.Instrumentation
import android.app.UiAutomation
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RedMagic229LocalFlowTest {
    private val i = InstrumentationRegistry.getInstrumentation()
    private val c = i.targetContext
    private val p = c.packageName
    private val caseText = listOf(
        "Küçük harfle yaz: İSTANBUL IŞIK", "Bu metinde kaç kelime var: bugün iki kitap aldım",
        "Mesai hesabı: 18.00 ile ertesi gün 02.00, 30 dk mola", "PTT kargom nerede: RR 000012345 TR",
        "Yumurta için 1 dakika 30 saniye say", "Çay için 2 dk tut",
        "küçük harfe çevir: İZMİR IŞIĞI", "Kelime say: bugün iki kitap aldım",
        "Harf ve boşlukları say: İz mir", "Metni dosyadan büyük yazıyla oku")
    private lateinit var d:UiDevice
    private val field = By.pkg(p).clazz("android.widget.EditText").enabled(true)
    private fun t(s:String)=By.pkg(p).text(s)
    private fun n(s:BySelector,ms:Long=8500)=checkNotNull(d.wait(Until.findObject(s),ms)){"Expected test UI: "+s}
    private fun mark(s:String)=i.sendStatus(2,Bundle().apply{putString("phoneCase",s)})
    @Before fun prepare(){
        assumeTrue(android.os.Build.MODEL=="NX799J" && InstrumentationRegistry.getArguments().getString("study")=="orbit-own-redmagic")
        Configurator.getInstance().uiAutomationFlags=UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES
        Configurator.getInstance().waitForIdleTimeout=350L
        d=UiDevice.getInstance(i)
        assertTrue("Unlock phone first",d.isScreenOn)
        c.startActivity(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
    }
    private fun submit(s:String){
        val f=n(field)
        check(f.text.isNullOrBlank() || f.text in caseText){"Existing draft protected"}
        f.text=s
        if(!d.wait(Until.hasObject(By.pkg(p).clazz("android.widget.EditText").text(s)),2500)){ n(field).text=s }
        n(By.pkg(p).clazz("android.widget.EditText").text(s),2800)
        n(By.pkg(p).desc("Görevi başlat").enabled(true)).click()
    }
    private fun checkResult(s:String, expected:String){submit(s);n(By.pkg(p).textContains(expected));n(t("Kapat")).click();SystemClock.sleep(550)}
    @Test fun lowerCase(){checkResult(caseText[0],"istanbul ışık");checkResult(caseText[6],"izmir ışığı");mark("LOWER PASS")}
    @Test fun wordCount(){checkResult(caseText[1],"4 kelime");checkResult(caseText[7],"4 kelime");mark("WORDS PASS")}
    @Test fun shiftMath(){checkResult(caseText[2],"Net süre: 7 saat 30 dakika");mark("SHIFT_MATH PASS")}
    @Test fun parcelRoute(){
        var received:String?=null
        val capture=object:Instrumentation.ActivityMonitor(){
            override fun onStartActivity(intent:Intent):Instrumentation.ActivityResult?{
                if(intent.action!=Intent.ACTION_VIEW || intent.data?.scheme!="https")return null
                received=intent.dataString
                return Instrumentation.ActivityResult(Activity.RESULT_CANCELED,null)
            }
        }
        i.addMonitor(capture)
        try{
            submit(caseText[3]);n(t("Takip kodu: RR000012345TR"));n(t("Resmî siteyi aç")).click();i.waitForIdleSync()
            assertTrue("Only the official site, no identifier in URL",
                received?.let{android.net.Uri.parse(it).host in setOf("gonderitakip.ptt.gov.tr","www.ptt.gov.tr","ptt.gov.tr") && !it.contains("000012345")}==true)
            mark("PARCEL PASS verified browser handoff; no external site contacted")
        }finally{i.removeMonitor(capture)}
    }
    @Test fun timer(){
        val clock="zte.com.cn.alarmclock"
        submit(caseText[4])
        n(t("Saat’te başlat")).click()
        n(By.pkg(clock).depth(0),8500)
        val end=SystemClock.elapsedRealtime()+7900
        val timer=Regex("""(?<!\d)(?:00:)?(\d{1,2}):(\d{2})(?!\d)""")
        var prev:Int?=null
        var first:Int?=null
        var second:Int?=null
        while(SystemClock.elapsedRealtime()<end && second==null){
            val seen=d.findObjects(By.pkg(clock).text(java.util.regex.Pattern.compile(".*[0-9]:[0-9]{2}.*")))
                .flatMap{timer.findAll(it.text.orEmpty()).map{m->m.groupValues[1].toInt()*60+m.groupValues[2].toInt()}.toList()}
                .filter{it in 72..90}.distinct()
            if(seen.size==1){
                val v=seen.single()
                if(prev?.let{v<it && it-v<=4}==true){first=prev;second=v}else prev=v
            }
            if(second==null)SystemClock.sleep(230)
        }
        check(first!=null && second!=null){"ZTE Clock opened but countdown could not be verified"}
        mark("TIMER PASS countdown "+first+" -> "+second)
    }
}
