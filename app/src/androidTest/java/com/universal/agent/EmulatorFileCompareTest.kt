package com.universal.agent

import android.content.ContentValues
import android.content.Intent
import android.os.Bundle
import android.provider.MediaStore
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
class EmulatorFileCompareTest {
    @Test fun readsOnlyTheSelectedPairAndKeepsBothFiles(){
        val i=InstrumentationRegistry.getInstrumentation()
        assumeTrue(android.os.Build.HARDWARE.contains("ranchu") &&
            InstrumentationRegistry.getArguments().getString("study")=="orbit-profile-qa")
        val c=i.targetContext
        val cfg=SecureSettings(c)
        cfg.setupDone=true
        val calls=cfg.requests
        val r=c.contentResolver
        val created=linkedMapOf<android.net.Uri,String>()
        val aName="orbit-qa-compare-a.txt"
        val bName="orbit-qa-compare-b.txt"
        val cName="orbit-qa-compare-c.txt"
        fun make(name:String,value:String){
            val uri=checkNotNull(r.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI,ContentValues().apply{
                put(MediaStore.Downloads.DISPLAY_NAME,name)
                put(MediaStore.Downloads.MIME_TYPE,"text/plain")
                put(MediaStore.Downloads.RELATIVE_PATH,"Download/")
                put(MediaStore.Downloads.IS_PENDING,1)
            }))
            created[uri]=value
            checkNotNull(r.openOutputStream(uri)).use{it.write(value.toByteArray(Charsets.UTF_8))}
            r.update(uri,ContentValues().apply{put(MediaStore.Downloads.IS_PENDING,0)},null,null)
        }
        try{
            make(aName,"Zerage deneme 1")
            make(bName,"Zerage deneme 1")
            make(cName,"Zerage deneme 2")
            val d=UiDevice.getInstance(i)
            Configurator.getInstance().waitForIdleTimeout=550
            val field=By.pkg(c.packageName).clazz("android.widget.EditText")
            fun node(s:BySelector)=checkNotNull(d.wait(Until.findObject(s),12000)){"Missing "+s+" in "+d.currentPackageName}
            fun t(s:String)=By.pkg(c.packageName).text(s)
            fun mark(s:String){i.sendStatus(2,Bundle().apply{putString("profileCase",s)})}
            fun launch(){c.startActivity(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))}
            fun begin(s:String){node(field).text=s;node(By.desc("Start task").enabled(true)).click();node(t("Choose first file")).click()}
            fun pick(s:String){node(By.pkg("com.android.documentsui").text(s)).click()}
            launch()
            if(!d.wait(Until.hasObject(field),6500)){
                d.findObject(By.pkg("android").text(Pattern.compile("(?i)^wait$")))?.click()
                d.wakeUp();d.pressHome();launch()
            }
            begin("Bu iki dosya aynı mı?")
            pick(aName)
            node(t("Choose second file")).click()
            pick(bName)
            node(t("The two files have identical contents"))
            node(t("Close")).click()
            mark("1 PASS independent files with identical bytes")
            begin("İki dosayayı karsilastir")
            pick(aName)
            node(t("Choose second file")).click()
            pick(cName)
            node(t("The two files have different contents"))
            node(t("Close")).click()
            mark("2 PASS same length does not imply identical")
            begin("Kopya dosya kontrolü")
            pick(aName)
            node(t("Choose second file")).click()
            d.pressBack()
            node(t("Comparison canceled"))
            node(t("Close")).click()
            for((uri,original) in created)assertEquals(original,checkNotNull(r.openInputStream(uri)).bufferedReader().use{it.readText()})
            assertEquals(calls,cfg.requests)
            mark("3 PASS cancelled safely; all fixtures unchanged")
        }finally{created.keys.forEach{r.delete(it,null,null)}}
    }
}