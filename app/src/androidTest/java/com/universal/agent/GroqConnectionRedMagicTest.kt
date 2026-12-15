package com.universal.agent
import android.app.UiAutomation
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import com.universal.agent.control.AgentAccessibilityService
import com.universal.agent.core.*
import com.universal.agent.storage.SecureSettings
import com.universal.agent.storage.TaskRunStore
import com.universal.agent.ui.TaskRouting
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.json.JSONObject

@RunWith(AndroidJUnit4::class)
class GroqConnectionRedMagicTest {
    @Test fun syntheticWiFiQuestion() {
        val instrument = InstrumentationRegistry.getInstrumentation()
        val ctx = instrument.targetContext
        assumeTrue(android.os.Build.MODEL == "NX799J" && InstrumentationRegistry.getArguments().getString("study") == "owned-groq-wifi")
        val cfg = SecureSettings(ctx)
        assertTrue("Text-only mode enabled",cfg.groqTextReady)
        assertFalse("Cloud screen mode remains disabled",cfg.cloudConsent)
        Configurator.getInstance().uiAutomationFlags=UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES
        val device=UiDevice.getInstance(instrument)
        Configurator.getInstance().waitForIdleTimeout=450L
        fun awaitState(label:String,test:()->Boolean) {
            val until=SystemClock.elapsedRealtime()+9500
            while(!test()) { check(SystemClock.elapsedRealtime()<until) { label }; SystemClock.sleep(130) }
        }
        if (AgentAccessibilityService.instance == null) {
            ctx.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
            val row = By.pkg("com.android.settings").text("Orbit • Telefon kontrolü")
            repeat(4) {
                if (!device.hasObject(row)) {
                    device.swipe(device.displayWidth/2, device.displayHeight*85/100, device.displayWidth/2, device.displayHeight/4, 35)
                    SystemClock.sleep(300)
                }
            }
            checkNotNull(device.findObject(row)) { "Orbit service row missing" }.click()
            val use = By.pkg("com.android.settings").textContains("özelliğini kullan")
            checkNotNull(device.wait(Until.findObject(use),5000))
            val enabled = device.findObject(By.pkg("com.android.settings").clazz("android.widget.Switch").checked(true))
            if (enabled != null) {
                enabled.click()
                checkNotNull(device.wait(Until.findObject(By.text("KAPAT")),5000)).click()
            }
            checkNotNull(device.wait(Until.findObject(use),5000)).click()
            checkNotNull(device.wait(Until.findObject(By.textContains("Orbit • Telefon kontrolü hizmetinin")),5000))
            checkNotNull(device.wait(Until.findObject(By.text("İzin ver")),5000)).click()
        }
        awaitState("Binding") { AgentAccessibilityService.instance != null }
        ctx.startActivity(Intent(ctx,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        val goal="Evdeki kablosuz ağa şu an bağlanmış mıyım?"
        val field=device.wait(Until.findObject(By.pkg(ctx.packageName).clazz("android.widget.EditText")),5000)
        assertNotNull("Orbit task field",field)
        val old=field!!.text.orEmpty()
        check(old.isBlank() || old in setOf("Hafiza ayarini ac hele","Hafıza ayarını aç hele.",goal,"Telefon saati kendiliginden mi ayarlaniyor?","Hafizanin yuzde kaci hala bos?")) { "Existing user draft was left alone" }
        assertEquals(TaskRouting.Route.GROQ_FIRST,TaskRouting.choose(goal,true,false,true,true))
        val store=TaskRunStore(ctx); val before=store.recent().firstOrNull()?.optString("runId")
        val calls=cfg.requests
        field.text=goal
        awaitState("Fresh typed command") { device.findObject(By.pkg(ctx.packageName).clazz("android.widget.EditText"))?.text == goal }
        val send=device.wait(Until.findObject(By.desc("Görevi başlat").enabled(true)),5000)
        assertNotNull("Task start button",send)
        try {
            send!!.click()
            val body=device.wait(Until.findObject(By.pkg(ctx.packageName).text(java.util.regex.Pattern.compile("(?s).*" + java.util.regex.Pattern.quote(RemotePlan.GROQ_MODEL) + ".*Ekran paylaşılmaz.*" + java.util.regex.Pattern.quote(goal) + ".*"))),9000)
            val sameText = body?.text?.contains(goal)==true
            val saysNoScreens = body?.text?.contains("Ekran paylaşılmaz")==true
            instrument.sendStatus(2,Bundle().apply { putString("groqPreflight",JSONObject().put("panelFound",body!=null)
                .put("matchesTest",sameText).put("noScreens",saysNoScreens).put("running",AgentState.running.value)
                .put("safeTestStatus",AgentState.status.value.take(210)).toString()) })
            check(sameText && saysNoScreens) { "No verified text-only consent screen" }
            checkNotNull(device.wait(Until.findObject(By.pkg(ctx.packageName).text("Bu işlemi onayla")),4000)).click()
            var approved=false
            var fallback=false
            val cutoff=SystemClock.elapsedRealtime()+25000L
            while (SystemClock.elapsedRealtime()<cutoff) {
                val proposed = device.findObject(By.pkg(ctx.packageName).text(java.util.regex.Pattern.compile(
                    "(?s).*İşlem onayı.*(?:Bir Wi-Fi ağına bağlı olup olmadığını göster|yalnızca telefonda uygulayacak:.*Evdeki kablosuz ağa).*")))
                if(!approved && proposed != null) {
                    fallback = proposed.text?.contains("Groq yanıtı alınamadı")==true
                    checkNotNull(device.wait(Until.findObject(By.pkg(ctx.packageName).text("Bu işlemi onayla")),4000)).click()
                    approved=true
                }
                if(!AgentState.running.value && store.recent().firstOrNull()?.optString("runId")!=before) break
                SystemClock.sleep(160)
            }
            val outcome=store.recent().firstOrNull()?.takeIf { it.optString("runId")!=before }
            val status=AgentState.status.value
            instrument.sendStatus(2,Bundle().apply { putString("groqDevice",JSONObject()
                .put("approvedPlan",approved).put("apiCalls",cfg.requests-calls).put("outcome",outcome?.optString("result"))
                .put("localFallback",fallback).put("wifiOutcome",status.contains("Wi-Fi ağına bağlı")).put("endStatus",status.take(160)).put("http",Regex("HTTP [0-9]{3}").find(status)?.value.orEmpty()).toString()) })
            assertEquals(1,cfg.requests-calls)
            assertTrue("Expected read-only Wi-Fi plan or fallback",approved)
            assertEquals("SUCCESS",outcome?.optString("result"))
                        val net=ctx.getSystemService(android.net.ConnectivityManager::class.java)
            val wifi = net.allNetworks.any { n -> val caps=net.getNetworkCapabilities(n); caps?.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI)==true && !caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_VPN) }
            val expected=if(wifi) "Bir Wi-Fi ağına bağlısın" else "Şu anda bir Wi-Fi ağına bağlı değilsin"
            assertNotNull(expected)
            assertTrue("Verified Wi-Fi state",status.contains(expected!!))
        } finally {
            if(AgentState.running.value) instrument.runOnMainSync { AgentController.stop() }
        }
    }
}