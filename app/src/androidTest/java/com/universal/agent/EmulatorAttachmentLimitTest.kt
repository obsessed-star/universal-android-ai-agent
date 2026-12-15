package com.universal.agent
import android.content.ContentValues
import android.content.Intent
import android.os.Bundle
import android.provider.MediaStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import com.universal.agent.storage.SecureSettings
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EmulatorAttachmentLimitTest {
    @Test fun checksTheSelectedDocumentAndCancellation() {
        val i=InstrumentationRegistry.getInstrumentation()
        assumeTrue(android.os.Build.HARDWARE.contains("ranchu") &&
            InstrumentationRegistry.getArguments().getString("study")=="orbit-profile-qa")
        val c=i.targetContext
        val cfg=SecureSettings(c)
        cfg.setupDone=true
        val calls=cfg.requests
        val name="orbit-test-size-2048.txt"
        val resolver=c.contentResolver
        val data=ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME,name)
            put(MediaStore.Downloads.MIME_TYPE,"text/plain")
            put(MediaStore.Downloads.IS_PENDING,1)
            put(MediaStore.Downloads.RELATIVE_PATH,"Download/")
        }
        val uri=checkNotNull(resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI,data))
        try {
            checkNotNull(resolver.openOutputStream(uri)).use{it.write(ByteArray(2048){65})}
            resolver.update(uri,ContentValues().apply{put(MediaStore.Downloads.IS_PENDING,0)},null,null)
            val d=UiDevice.getInstance(i)
            Configurator.getInstance().waitForIdleTimeout=500
            val edit=By.pkg(c.packageName).clazz("android.widget.EditText").enabled(true)
            fun t(s:String)=By.pkg(c.packageName).text(s)
            c.startActivity(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            fun open(goal:String){
                checkNotNull(d.wait(Until.findObject(edit),9500)){"input"}.text=goal
                checkNotNull(d.wait(Until.findObject(By.desc("Görevi başlat").enabled(true)),5500)){"start"}.click()
                checkNotNull(d.wait(Until.findObject(t("Dosya seç")),6000)){"picker consent"}.click()
                check(d.wait(Until.hasObject(By.pkg("com.android.documentsui")),6500) ||
                      d.currentPackageName?.endsWith("documentsui")==true){"system picker"}
            }
            fun pick(){
                var file=d.wait(Until.findObject(By.text(name)),1800)
                if(file==null){
                    val drawer=d.wait(Until.findObject(By.descContains("Show roots")),4000)
                    if(drawer!=null)drawer.click()
                    checkNotNull(d.wait(Until.findObject(By.text("Downloads")),5000)){"Downloads root"}.click()
                    file=d.wait(Until.findObject(By.text(name)),5500)
                }
                checkNotNull(file){"synthetic file in picker"}.click()
            }
            val cases=listOf("Bu dosya 3 KB sınırına sığar mı?" to "Sınıra uyuyor",
                "Dosya boyutu sınırını kontrol et: 1 KB" to "Sınıra uymuyor",
                "Bu belge 2 KiB altında mı?" to "Sınıra uymuyor")
            for((k,pair) in cases.withIndex()){
                open(pair.first)
                pick()
                assertTrue(pair.second,d.wait(Until.hasObject(t(pair.second)),6500))
                assertTrue(d.wait(Until.hasObject(t("Dosya: 2.048 bayt")),6000))
                checkNotNull(d.wait(Until.findObject(t("Kapat")),5500)).click()
                i.sendStatus(2,Bundle().apply{putString("profileCase","${k+1} PASS ${pair.second}")})
            }
            open(cases.first().first)
            d.pressBack()
            assertTrue(d.wait(Until.hasObject(t("Dosya seçimi iptal edildi.")),6000))
            i.sendStatus(2,Bundle().apply{putString("profileCase","4 PASS cancellation")})
            assertEquals(calls,cfg.requests)
        }finally{
            resolver.delete(uri,null,null)
        }
    }
}