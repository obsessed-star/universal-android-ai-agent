package com.universal.agent
import android.content.ContentValues
import android.content.Intent
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import com.universal.agent.storage.SecureSettings
import java.io.ByteArrayOutputStream
import java.util.regex.Pattern
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
@RunWith(AndroidJUnit4::class)
class EmulatorZipPreviewTest {
    @Test fun listsArchiveAndSavesOnlyExplicitEntry() {
        val i=InstrumentationRegistry.getInstrumentation()
        assumeTrue(android.os.Build.HARDWARE.contains("ranchu") &&
            InstrumentationRegistry.getArguments().getString("study")=="orbit-profile-qa")
        val c=i.targetContext
        val cfg=SecureSettings(c)
        cfg.setupDone=true
        val calls=cfg.requests
        val r=c.contentResolver
        val zip="orbit-qa-archive.zip"
        val wanted="UTF-8: Çalışma notu\n".toByteArray()
        val sink=ByteArrayOutputStream()
        ZipOutputStream(sink).use{out->
            out.putNextEntry(ZipEntry("Ders/not.txt"));out.write(wanted);out.closeEntry()
            out.putNextEntry(ZipEntry("diger.txt"));out.write("Kopyalanmamalı".toByteArray());out.closeEntry()
        }
        val source=sink.toByteArray()
        val u=checkNotNull(r.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI,ContentValues().apply{
            put(MediaStore.Downloads.DISPLAY_NAME,zip);put(MediaStore.Downloads.MIME_TYPE,"application/zip")
            put(MediaStore.Downloads.RELATIVE_PATH,"Download/");put(MediaStore.Downloads.IS_PENDING,1)
        }))
        try{
            checkNotNull(r.openOutputStream(u)).use{it.write(source)}
            r.update(u,ContentValues().apply{put(MediaStore.Downloads.IS_PENDING,0)},null,null)
            val d=UiDevice.getInstance(i)
            Configurator.getInstance().waitForIdleTimeout=550
            val field=By.pkg(c.packageName).clazz("android.widget.EditText")
            fun n(s:BySelector)=checkNotNull(d.wait(Until.findObject(s),14000)){"Missing "+s+" in "+d.currentPackageName}
            fun tap(s:BySelector){
                repeat(4){try{n(s).click();return}catch(_:StaleObjectException){android.os.SystemClock.sleep(200)}}
                error("Stale "+s)
            }
            fun t(s:String)=By.pkg(c.packageName).text(s)
            fun mark(s:String){i.sendStatus(2,Bundle().apply{putString("profileCase",s)})}
            fun launch(){c.startActivity(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))}
            fun enter(s:String){n(field).text=s;tap(By.desc("Görevi başlat").enabled(true));tap(t("ZIP seç"))}
            launch()
            if(!d.wait(Until.hasObject(field),6500)){
                d.findObject(By.pkg("android").text(Pattern.compile("(?i)^wait$")))?.click()
                d.wakeUp();d.pressHome();launch()
            }
            enter("ZIP dosyasını incele")
            d.pressBack()
            n(t("Arşiv seçimi iptal edildi."))
            tap(t("Kapat"))
            mark("1 PASS cancellation leaves source untouched")
            enter("ZIP’in içinde ne var?")
            tap(By.pkg("com.android.documentsui").text(Pattern.compile("(?i)^orbit-qa-archive(?:\\.zip)?$")))
            n(t("ZIP içindeki dosyalar"))
            n(t("Ders/not.txt"))
            n(t("diger.txt"))
            mark("2 PASS lists both entries without exporting")
            tap(t("Ders/not.txt"))
            n(t("ZIP kopyası hazır"))
            tap(t("Kopyayı kaydet"))
            tap(By.descContains("Show roots"))
            tap(By.text("Downloads"))
            tap(By.text(Pattern.compile("(?i)^save$")))
            n(t("Seçilen dosyanın ayrı kopyası kaydedildi."))
            val copied=ParcelFileDescriptor.AutoCloseInputStream(i.uiAutomation.executeShellCommand("cat /sdcard/Download/orbit-not.txt")).use{it.readBytes()}
            assertArrayEquals(wanted,copied)
            assertArrayEquals(source,checkNotNull(r.openInputStream(u)).use{it.readBytes()})
            val other=ParcelFileDescriptor.AutoCloseInputStream(i.uiAutomation.executeShellCommand("test -f /sdcard/Download/orbit-diger.txt && echo exists")).bufferedReader().use{it.readText()}
            assertFalse(other.contains("exists"))
            assertEquals(calls,cfg.requests)
            mark("3 PASS precisely one selected file exported; original untouched")
        }finally{r.delete(u,null,null)}
    }
}