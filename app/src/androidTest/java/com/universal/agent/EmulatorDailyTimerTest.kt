package com.universal.agent
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.provider.AlarmClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import com.universal.agent.core.DailyTimer
import com.universal.agent.storage.SecureSettings
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EmulatorDailyTimerTest {
    @Test fun usesNativeClockOnlyAfterConfirmationAndCountdownDecreases() {
        val i=InstrumentationRegistry.getInstrumentation()
        val args=InstrumentationRegistry.getArguments()
        assumeTrue(android.os.Build.HARDWARE.contains("ranchu") && args.getString("study")=="orbit-profile-qa")
        val c=i.targetContext
        val ctl=SecureSettings(c)
        ctl.setupDone=true
        val calls=ctl.requests
        val alternate=args.getString("alternate")=="yes"
        val goal=if(alternate)"Yumurta için 1 dakika 30 saniye say" else "Çay için 2 dk tut"
        val expected=if(alternate)90 else 120
        val draft=checkNotNull(DailyTimer.parse(goal))
        val launch=DailyTimer.intent(draft)
        assertEquals(AlarmClock.ACTION_SET_TIMER,launch.action)
        assertEquals(expected,launch.getIntExtra(AlarmClock.EXTRA_LENGTH,-1))
        assertFalse(launch.getBooleanExtra(AlarmClock.EXTRA_SKIP_UI,true))
        val d=UiDevice.getInstance(i)
        Configurator.getInstance().waitForIdleTimeout=500
        fun t(s:String)=By.pkg(c.packageName).text(s)
        val field=By.pkg(c.packageName).clazz("android.widget.EditText").enabled(true)
        fun click(sel:BySelector){checkNotNull(d.wait(Until.findObject(sel),7500)).click()}
        c.startActivity(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        checkNotNull(d.wait(Until.findObject(field),10000)).text=goal
        click(By.desc("Görevi başlat").enabled(true))
        assertTrue(d.wait(Until.hasObject(t("Süre: "+draft.duration())),6000))
        click(t("Vazgeç"))
        assertEquals(c.packageName,d.currentPackageName)
        assertTrue(d.wait(Until.hasObject(field),5500))
        i.sendStatus(2,Bundle().apply{putString("profileCase","1 PASS cancellation did not open Clock")})
        click(By.desc("Görevi başlat").enabled(true))
        click(t("Saat’te başlat"))
        val clock="com.android.deskclock"
        assertTrue("DeskClock opened",d.wait(Until.hasObject(By.pkg(clock).depth(0)),9500))
        assertTrue("selected timer label",d.wait(Until.hasObject(By.pkg(clock).text(draft.clockLabel())),6000))
        val end=SystemClock.elapsedRealtime()+9500
        var first:Int?=null
        var decreasing=false
        while(SystemClock.elapsedRealtime()<end && !decreasing){
            val str=d.findObject(By.res(clock,"timer_time_text"))?.text
            val parts=str?.let{Regex("""[0-9]{1,2}:[0-9]{2}(?::[0-9]{2})?""").find(it)?.value?.split(':')}
            val value=parts?.fold(0){acc,x->60*acc+x.toInt()}
            if(value!=null && value in (expected-18)..expected){
                if(first?.let{value<it}==true)decreasing=true
                else first=value
            }
            if(!decreasing)SystemClock.sleep(260)
        }
        assertTrue("countdown must decrease on the native Clock",decreasing)
        assertEquals(calls,ctl.requests)
        i.sendStatus(2,Bundle().apply{putString("profileCase","2 PASS native ${expected}s countdown decreased")})
    }
}