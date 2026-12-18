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
class EmulatorInternetHelpTest {
    @Test fun showsActualConnectionAndNoCloudCall(){
        val i=InstrumentationRegistry.getInstrumentation()
        assumeTrue(android.os.Build.HARDWARE.contains("ranchu") &&
            InstrumentationRegistry.getArguments().getString("study")=="orbit-profile-qa")
        val c=i.targetContext
        val d=UiDevice.getInstance(i)
        Configurator.getInstance().waitForIdleTimeout=500
        val cfg=SecureSettings(c)
        cfg.setupDone=true
        val count=cfg.requests
        fun state()=Settings.Global.getInt(c.contentResolver,Settings.Global.AIRPLANE_MODE_ON,0)
        val airplane=state()
        val cm=c.getSystemService(ConnectivityManager::class.java)
        fun expected():String {
            val n=cm.activeNetwork ?: return if(airplane==1) "No active connection. Airplane mode is on." else "Your phone appears to be offline."
            val k=cm.getNetworkCapabilities(n) ?: return "Couldn't read the connection status."
            val v=k.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            return when {
                !v && k.hasCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL) -> "Android reports that this network requires sign-in."
                v && k.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) -> "Android confirmed internet access."
                !k.hasTransport(NetworkCapabilities.TRANSPORT_VPN) && k.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Connected to Wi-Fi. Android couldn't confirm internet access."
                !k.hasTransport(NetworkCapabilities.TRANSPORT_VPN) && k.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Connected to mobile data. Android couldn't confirm internet access."
                else -> "Connected to a network. Android couldn't confirm internet access."
            }
        }
        val cases=listOf("Wi-Fi’ye bağlıyım ama internet yok, neden?","Telefon internete girmiyor, bir bakar mısın?",
            "Mobil internet neden çekmiyor?","Wifi cekiyo ama net yok")
        val edit=By.pkg(c.packageName).clazz("android.widget.EditText").enabled(true)
        fun t(s:String)=By.pkg(c.packageName).text(s)
        c.startActivity(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        for((j,goal) in cases.withIndex()){
            checkNotNull(d.wait(Until.findObject(edit),10000)).text=goal
            val finding=expected()
            checkNotNull(d.wait(Until.findObject(By.desc("Start task").enabled(true)),5500)).click()
            assertTrue(d.wait(Until.hasObject(t("Internet connection")),6500))
            assertTrue(finding,d.wait(Until.hasObject(t(finding)),6500))
            checkNotNull(d.wait(Until.findObject(t("Close")),4500)).click()
            i.sendStatus(2,Bundle().apply{putString("profileCase","${j+1} PASS "+finding)})
        }
        assertEquals(airplane,state())
        assertEquals(count,cfg.requests)
    }
}