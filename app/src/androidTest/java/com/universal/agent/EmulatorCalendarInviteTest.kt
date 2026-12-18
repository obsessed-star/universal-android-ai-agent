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
class EmulatorCalendarInviteTest {
    @Test fun readsSingleInviteAndNeverEntersCalendar(){
        val i=InstrumentationRegistry.getInstrumentation()
        assumeTrue(android.os.Build.HARDWARE.contains("ranchu") &&
            InstrumentationRegistry.getArguments().getString("study")=="orbit-profile-qa")
        val c=i.targetContext
        val cfg=SecureSettings(c)
        cfg.setupDone=true
        val calls=cfg.requests
        val r=c.contentResolver
        val sample="orbit-qa-calendar-preview.ics"
        val raw=listOf("BEGIN:VCALENDAR","VERSION:2.0","METHOD:REQUEST","BEGIN:VEVENT",
            "SUMMARY:Kütüphane toplantısı","DTSTART:20261222T170000Z","DTEND:20261222T172000Z",
            "LOCATION:Salon 2\\, Samsun","DESCRIPTION:Fake public test","END:VEVENT","END:VCALENDAR").joinToString("\r\n").toByteArray()
        val u=checkNotNull(r.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI,ContentValues().apply{
            put(MediaStore.Downloads.DISPLAY_NAME,sample);put(MediaStore.Downloads.MIME_TYPE,"text/calendar")
            put(MediaStore.Downloads.RELATIVE_PATH,"Download/");put(MediaStore.Downloads.IS_PENDING,1)
        }))
        try{
            checkNotNull(r.openOutputStream(u)).use{it.write(raw)}
            r.update(u,ContentValues().apply{put(MediaStore.Downloads.IS_PENDING,0)},null,null)
            val d=UiDevice.getInstance(i)
            Configurator.getInstance().waitForIdleTimeout=550
            val field=By.pkg(c.packageName).clazz("android.widget.EditText")
            fun x(s:BySelector)=checkNotNull(d.wait(Until.findObject(s),14000)){"Missing "+s+" in "+d.currentPackageName}
            fun t(s:String)=By.pkg(c.packageName).text(s)
            fun mark(s:String){i.sendStatus(2,Bundle().apply{putString("profileCase",s)})}
            fun launch(){c.startActivity(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))}
            fun open(s:String){x(field).text=s;x(By.desc("Start task").enabled(true)).click();x(t("Choose invitation")).click()}
            launch()
            if(!d.wait(Until.hasObject(field),6500)){
                d.findObject(By.pkg("android").text(Pattern.compile("(?i)^wait$")))?.click()
                d.wakeUp();d.pressHome();launch()
            }
            open("Takvim davetni oku")
            x(By.pkg("com.android.documentsui").text(Pattern.compile("(?i)^orbit-qa-calendar-preview(?:\\.ics)?$"))).click()
            x(t("Invitation preview"))
            x(t("Kütüphane toplantısı"))
            x(By.pkg(c.packageName).textContains("22.12.2026 17:00:00 (UTC)"))
            x(By.pkg(c.packageName).textContains("22.12.2026 17:20:00 (UTC)"))
            x(t("Location: Salon 2, Samsun"))
            mark("1 PASS accurately shows Turkish title, timezone and place")
            x(t("No event was added and no response was sent."))
            assertEquals(c.packageName,d.currentPackageName)
            assertFalse(d.hasObject(t("Davet kabul et")))
            x(t("Close")).click()
            assertArrayEquals(raw,checkNotNull(r.openInputStream(u)).use{it.readBytes()})
            mark("2 PASS no calendar launch, reply or file changes")
            open(".ics dosyasını aç")
            d.pressBack()
            x(t("File selection canceled."))
            assertEquals(calls,cfg.requests)
            mark("3 PASS cancellation and no Groq request")
        }finally{r.delete(u,null,null)}
    }
}