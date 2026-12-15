package com.universal.agent
import android.app.Notification
import android.app.NotificationManager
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
class EmulatorLocalReminderTest {
    @Test fun confirmsCancelsAndReceivesUserWrittenLabelInBackground(){
        val i=InstrumentationRegistry.getInstrumentation()
        assumeTrue(android.os.Build.HARDWARE.contains("ranchu") &&
            InstrumentationRegistry.getArguments().getString("study")=="orbit-profile-qa")
        val c=i.targetContext
        val cfg=SecureSettings(c)
        cfg.setupDone=true
        val calls=cfg.requests
        val d=UiDevice.getInstance(i)
        val nm=c.getSystemService(NotificationManager::class.java)
        Configurator.getInstance().waitForIdleTimeout=550
        val field=By.pkg(c.packageName).clazz("android.widget.EditText")
        fun x(s:BySelector)=checkNotNull(d.wait(Until.findObject(s),14000)){"Missing "+s+" in "+d.currentPackageName}
        fun t(s:String)=By.pkg(c.packageName).text(s)
        fun mark(s:String){i.sendStatus(2,Bundle().apply{putString("profileCase",s)})}
        fun launch(){c.startActivity(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))}
        fun enter(s:String){x(field).text=s;x(By.desc("Görevi başlat").enabled(true)).click()}
        launch()
        if(!d.wait(Until.hasObject(field),6500)){
            d.findObject(By.pkg("android").text(Pattern.compile("(?i)^wait$")))?.click()
            d.wakeUp();d.pressHome();launch()
        }
        enter("Numuneyi teslim et diye 20 dakika sonra hatırlat")
        x(t("Numuneyi teslim et"))
        x(t("20 dakika sonra"))
        x(t("Vazgeç")).click()
        enter("Orbit hatırlatmasını iptal et")
        x(t("Bekleyen Orbit hatırlatması yok."))
        x(t("Kapat")).click()
        mark("1 PASS dismissal does not schedule")
        i.uiAutomation.grantRuntimePermission(c.packageName,"android.permission.POST_NOTIFICATIONS")
        assertTrue(nm.areNotificationsEnabled())
        enter("Numuneyi teslim et diye 20 dakika sonra hatırlat")
        x(t("Hatırlatmayı kur")).click()
        x(t("Hatırlatma kuruldu."))
        x(t("Kapat")).click()
        enter("Orbit hatırlatmasını iptal et")
        x(t("Numuneyi teslim et"))
        x(t("Hatırlatmayı iptal et")).click()
        x(t("Hatırlatma iptal edildi."))
        x(t("Kapat")).click()
        mark("2 PASS scheduled item can be cancelled explicitly")
        enter("10 saniye sonra hatırlat: Deneme teslimini kontrol et")
        x(t("Hatırlatmayı kur")).click()
        x(t("Hatırlatma kuruldu."))
        x(t("Kapat")).click()
        d.pressHome()
        val until=SystemClock.elapsedRealtime()+95_000
        var ok=false
        while(SystemClock.elapsedRealtime()<until && !ok){
            ok=nm.activeNotifications.any{
                it.id==1417 && it.notification.extras.getCharSequence(Notification.EXTRA_TITLE).toString()=="Orbit hatırlatma" &&
                    it.notification.extras.getCharSequence(Notification.EXTRA_TEXT).toString()=="Deneme teslimini kontrol et"
            }
            if(!ok)SystemClock.sleep(450)
        }
        assertTrue("Labeled notification did not arrive within the test window",ok)
        assertNotEquals(c.packageName,d.currentPackageName)
        assertEquals(calls,cfg.requests)
        nm.cancel(1417)
        mark("3 PASS Android delivered the exact reminder text with Orbit in background")
    }
}