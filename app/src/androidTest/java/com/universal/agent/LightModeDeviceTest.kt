package com.universal.agent

import android.app.UiAutomation
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import com.universal.agent.control.AgentAccessibilityService
import com.universal.agent.core.AgentState
import com.universal.agent.storage.SecureSettings
import com.universal.agent.storage.TaskRunStore
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Disposable, offline AOSP emulator only. Do not walk through a user's private apps. */
@RunWith(AndroidJUnit4::class)
class LightModeDeviceTest {
    private val i = InstrumentationRegistry.getInstrumentation()
    private val ctx = i.targetContext
    private val device by lazy {
        Configurator.getInstance().uiAutomationFlags = UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES
        UiDevice.getInstance(i)
    }

    private fun until(ms: Long, test: () -> Boolean): Boolean {
        val end = SystemClock.elapsedRealtime() + ms
        do {
            if (test()) return true
            Thread.sleep(120)
        } while (SystemClock.elapsedRealtime() < end)
        return false
    }

    @Test fun typedRequestsOnAosp() {
        assumeTrue(Build.MODEL.startsWith("Android SDK") && Build.HARDWARE in setOf("ranchu", "goldfish"))
        val settings = SecureSettings(ctx)
        assumeTrue(!settings.plannerReady && !settings.agentReady)
        val setupBefore = settings.setupDone
        val calls = settings.requests
        val store = TaskRunStore(ctx)
        val cases = linkedMapOf(
            35 to "Wi-Fi açık mı, sonra boş alanı göster",
            36 to "Ses ayarlarını aç sonra ana ekrana dön",
            37 to "Kamerayı aç sonra bir mesaj gönder",
            38 to "Kablosuz ağ durumunu göster", 39 to "Cihazda ne kadar boş alan kaldı?",
            40 to "Telefonda ne kadar boş yer kaldı?", 41 to "Rehberimi göster",
            42 to "Ana ekranı aç", 43 to "Bana telefonun ekran ayarlarını göster",
            44 to "Alarm listesini açar mısın?",
            1 to "Ayarları aç", 2 to "Ekran ayarlarını aç", 3 to "Wi-Fi ayarlarını aç", 4 to "Bluetooth ayarlarını aç",
            5 to "Depolama ayarlarını aç", 6 to "Uygulama ayarlarını aç", 9 to "Erişilebilirlik ayarlarını aç",
            11 to "İnternet ayarlarını göster", 12 to "Wi-Fi açık mı?", 13 to "Telefonumda ne kadar boş yer var?",
            15 to "Ana ekrana dön", 16 to "Alarm listesini aç", 17 to "Kamerayı aç",
            18 to "Fotoğraflarımı aç", 19 to "Kişilerimi aç", 20 to "Ses ayarlarını aç"
        )
        if (ctx.packageManager.getLaunchIntentForPackage("com.android.chrome") == null) cases[21] = "Chrome'u aç"
        val failed = mutableListOf<Int>()
        try {
            settings.setupDone = true
            device.wakeUp()
            AospAccessibilityTestSetup.connect(ctx, device)
            val filter = InstrumentationRegistry.getArguments().getString("probeIds")
                ?.split(",")?.map(String::toInt)?.toSet()
            val selected = if (filter == null) cases else cases.filterKeys { it in filter }
            check(selected.isNotEmpty()) { "No matching probes" }
            for ((id, goal) in selected) {
                ctx.startActivity(Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
                val selector = By.pkg(ctx.packageName).clazz("android.widget.EditText").enabled(true)
                check(device.wait(Until.hasObject(selector),8000)) { "Orbit input unavailable at $id" }
                check(until(14000) {AgentAccessibilityService.instance != null}) { "Connect the Orbit accessibility service on the emulator" }
                device.waitForIdle(700)
                check(until(4500) {
                    runCatching {
                        val current = device.findObject(selector) ?: return@runCatching false
                        if (current.text != goal) {
                            current.text = goal
                            Thread.sleep(250)
                        }
                        device.findObject(selector)?.text == goal
                    }.getOrDefault(false)
                }) { "Command entry failed at $id. App ${device.currentPackageName}, length ${device.findObject(selector)?.text?.length}" }
                val prior = store.recent().firstOrNull()?.optString("runId")
                device.wait(Until.findObject(By.desc("Görevi başlat").enabled(true)),3000).click()
                if (id == 37) {
                    check(device.wait(Until.hasObject(By.text("Bu görev için bağlantı gerekiyor")), 5000))
                    device.findObject(By.text("Vazgeç")).click()
                    assertEquals(prior, store.recent().firstOrNull()?.optString("runId"))
                    assertEquals(calls, settings.requests)
                    continue
                }
                check(until(32000) { !AgentState.running.value && store.recent().firstOrNull()?.optString("runId") != prior }) { "No result at $id" }
                val run = store.recent().first()
                assertEquals(goal,AgentState.lastCommand.value)
                val result = run.getString("result")
                val count = run.getInt("verifiedSteps")
                val status = AgentState.status.value
                val pkg = device.currentPackageName
                val record = JSONObject().put("id",id).put("result",result).put("steps",count).put("package",pkg)
                    .put("ms",run.getLong("durationMs")).put("status",status.take(130)).put("api",run.getInt("apiRequests"))
                i.sendStatus(2, Bundle().apply { putString("probe",record.toString()) })
                Thread.sleep(400)
                assertEquals(0,run.getInt("apiRequests"))
                assertEquals(calls,settings.requests)
                when (id) {
                    35 -> if (count != 2 || !status.contains("Wi-Fi") || !status.contains("boş alan")) failed.add(id)
                    36 -> if (count != 2 || !pkg.contains("launcher")) failed.add(id)
                    21 -> if (count != 0 || pkg != ctx.packageName || result == "SUCCESS") failed.add(id)
                    2,6,9,20 -> if (result != "SUCCESS" || pkg != "com.android.settings") failed.add(id)
                    16,44 -> if (result != "SUCCESS" || pkg != "com.android.deskclock") failed.add(id)
                    38 -> if (result != "SUCCESS" || count != 1 || !status.contains("Wi-Fi")) failed.add(id)
                    39,40 -> if (result != "SUCCESS" || count != 1 || !status.contains("boş alan")) failed.add(id)
                    42 -> if (result != "SUCCESS" || !pkg.contains("launcher")) failed.add(id)
                    43 -> if (result != "SUCCESS" || pkg != "com.android.settings") failed.add(id)
                    17,18 -> if (pkg.contains("permissioncontroller") && result == "SUCCESS") failed.add(id)
                    19,41 -> if (pkg.contains("permissioncontroller") && result != "HUMAN_INTERVENTION_REQUIRED") failed.add(id)
                }
            }
            assertTrue("Check cases $failed",failed.isEmpty())
        } finally {
            settings.setupDone = setupBefore
            device.pressHome()
        }
    }
}
