package com.universal.agent
import android.app.UiAutomation
import android.content.Intent
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Bundle
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import com.universal.agent.storage.SecureSettings
import com.universal.agent.storage.TaskRunStore
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DeviceStatusRedMagicTest {
    @Test fun showsObservedSystemFactsWithoutAgentOrRemoteRequests(){
        val i=InstrumentationRegistry.getInstrumentation()
        val ctx=i.targetContext
        assumeTrue(android.os.Build.MODEL=="NX799J" && InstrumentationRegistry.getArguments().getString("study")=="owned-device-status")
        check(!ctx.getSystemService(android.app.KeyguardManager::class.java).isDeviceLocked)
        Configurator.getInstance().uiAutomationFlags=UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES
        Configurator.getInstance().waitForIdleTimeout=450L
        val device=UiDevice.getInstance(i)
        val config=SecureSettings(ctx)
        val store=TaskRunStore(ctx)
        val calls=config.requests
        val priorRun=store.recent().firstOrNull()?.optString("runId")
        val prompts=listOf(
            "Telefonumun durum özetini göster",
            "Lütfen telefonun genel durumunu özetle.",
            "Pil, depolama ve bağlantı durumunu göster",
            "Sarj, bos alan ve internet durumunu ozetle",
            "Telefon ne durumda?",
            "Cihazın sistem özetini ver"
        )
        val field=By.pkg(ctx.packageName).clazz("android.widget.EditText").enabled(true)
        fun byText(t:String)=By.pkg(ctx.packageName).text(t)
        ctx.startActivity(Intent(ctx,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        for(goal in prompts){
            val f=checkNotNull(device.wait(Until.findObject(field),5500))
            check(f.text.isNullOrEmpty() || f.text in prompts){"Unrelated user draft preserved"}
            f.text=goal
            checkNotNull(device.wait(Until.findObject(By.desc("Start task").enabled(true)),4500)).click()
            assertTrue(device.wait(Until.hasObject(byText("Phone status")),5000))
            fun line(prefix:String)=checkNotNull(device.findObject(By.pkg(ctx.packageName).textStartsWith(prefix))).text
            val bm=ctx.getSystemService(BatteryManager::class.java)
            val expected=bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
            val pct=Regex("""Pil: %(\d+)""").find(line("Battery:"))?.groupValues?.get(1)?.toInt()
            val sameBattery=expected in 0..100 && pct!=null && kotlin.math.abs(expected-pct)<=1
            val bytes=ctx.filesDir
            val measured=Regex("""Dahili depolama: ([\d,.]+) GB boş / ([\d,.]+) GB""").find(line("Internal storage:"))
            val free=measured?.groupValues?.get(1)?.replace(".","")?.replace(',','.')?.toDoubleOrNull()
            val total=measured?.groupValues?.get(2)?.replace(".","")?.replace(',','.')?.toDoubleOrNull()
            val sameStorage=free!=null && total!=null && kotlin.math.abs(free-bytes.usableSpace/1e9)<0.2 &&
                kotlin.math.abs(total-bytes.totalSpace/1e9)<0.11
            val cm=ctx.getSystemService(ConnectivityManager::class.java)
            val net=cm.activeNetwork
            val caps=net?.let(cm::getNetworkCapabilities)
            val validated=caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)==true &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            val actual=line("Connection:")
            val sameNetwork=if(net==null)actual=="Connection: No active network" else {
                val kind=when {
                    caps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN)==true -> "VPN"
                    caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)==true -> "Wi‑Fi"
                    caps?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)==true -> "Mobile network"
                    caps?.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)==true -> "Ethernet"
                    else -> "Unknown connection type"
                }
                actual.startsWith("Connection: "+kind+" •") && actual.endsWith(if(validated)"Internet access verified" else "Internet access unverified")
            }
            val local=config.requests==calls && store.recent().firstOrNull()?.optString("runId")==priorRun
            val pass=sameBattery && sameStorage && sameNetwork && local
            i.sendStatus(2,Bundle().apply{putString("statusCase",JSONObject().put("goal",goal)
                .put("battery",sameBattery).put("storage",sameStorage).put("network",sameNetwork).put("local",local).put("pass",pass).toString())})
            assertTrue(goal,pass)
            checkNotNull(device.findObject(byText("Close"))).click()
        }
        device.findObject(field)?.takeIf{it.text in prompts}?.text=""
    }
}
