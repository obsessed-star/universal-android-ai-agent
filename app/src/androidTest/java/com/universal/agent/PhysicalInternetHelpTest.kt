package com.universal.agent
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Bundle
import android.provider.Settings
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import com.universal.agent.storage.SecureSettings
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PhysicalInternetHelpTest {
    @Test fun showsActualConnectionAndNoCloudCall(){
        val i=InstrumentationRegistry.getInstrumentation()
        assumeTrue(android.os.Build.MODEL == "NX799J" &&
            InstrumentationRegistry.getArguments().getString("study")=="orbit-own-redmagic")
        val c=i.targetContext
        val d=UiDevice.getInstance(i)
        Configurator.getInstance().waitForIdleTimeout=500
        val cfg=SecureSettings(c)
        check(cfg.setupDone) { "Complete Zerage setup first" }; Configurator.getInstance().uiAutomationFlags=android.app.UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES
        val count=cfg.requests
        fun state()=Settings.Global.getInt(c.contentResolver,Settings.Global.AIRPLANE_MODE_ON,0)
        val airplane=state()
        val cm=c.getSystemService(ConnectivityManager::class.java)
        fun expected():String {
            val n=cm.activeNetwork ?: return if(airplane==1) "Etkin bağlantı yok; uçak modu açık." else "Telefon şu anda etkin bir ağa bağlı görünmüyor."
            val k=cm.getNetworkCapabilities(n) ?: return "Bağlantının durumu okunamadı."
            val v=k.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            return when {
                !v && k.hasCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL) -> "Android, bu ağda bir giriş sayfası olduğunu bildiriyor."
                v && k.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) -> "Android internet erişimini doğruladı."
                !k.hasTransport(NetworkCapabilities.TRANSPORT_VPN) && k.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi bağlı, ancak Android internet erişimini doğrulamadı."
                !k.hasTransport(NetworkCapabilities.TRANSPORT_VPN) && k.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Mobil ağ bağlı, ancak Android internet erişimini doğrulamadı."
                else -> "Bir ağ bağlı, ancak Android internet erişimini doğrulamadı."
            }
        }
        val cases=listOf("Wi-Fi’ye bağlıyım ama internet yok, neden?","Telefon internete girmiyor, bir bakar mısın?",
            "Mobil internet neden çekmiyor?","Wifi cekiyo ama net yok")
        val edit=By.pkg(c.packageName).clazz("android.widget.EditText").enabled(true)
        fun t(s:String)=By.pkg(c.packageName).text(s)
        c.startActivity(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
        for((j,goal) in cases.withIndex()){
            checkNotNull(d.wait(Until.findObject(edit),10000)).text=goal
            checkNotNull(d.wait(Until.findObject(By.clazz("android.widget.EditText").text(goal)),3200))
            val finding=expected()
            checkNotNull(d.wait(Until.findObject(By.desc("Görevi başlat").enabled(true)),5500)).click()
            assertTrue(d.wait(Until.hasObject(t("İnternet bağlantısı")),6500))
            assertTrue(finding,d.wait(Until.hasObject(t(finding)),6500))
            checkNotNull(d.wait(Until.findObject(t("Kapat")),4500)).click()
            i.sendStatus(2,Bundle().apply{putString("profileCase","${j+1} PASS "+finding)})
        }
        assertEquals(airplane,state())
        assertEquals(count,cfg.requests)
    }
}