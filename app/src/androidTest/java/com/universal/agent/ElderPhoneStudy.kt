package com.universal.agent

import android.app.UiAutomation
import android.content.Intent
import android.content.ContentUris
import android.provider.MediaStore
import org.json.JSONObject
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

/** Opt-in check for an unlocked test phone. Never log UI contents, accept terms or place calls. */
@RunWith(AndroidJUnit4::class)
class ElderPhoneStudy {
    @Test fun typedDeviceTasks() {
        val options = InstrumentationRegistry.getArguments()
        assumeTrue(options.getString("study") == "elder-owned-redmagic" && android.os.Build.MODEL == "NX799J")
        val i = InstrumentationRegistry.getInstrumentation()
        val ctx = i.targetContext
        val settings = SecureSettings(ctx)
        val store = TaskRunStore(ctx)
        val calls = settings.requests
        Configurator.getInstance().uiAutomationFlags = UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES
        val device = UiDevice.getInstance(i)
        Configurator.getInstance().waitForIdleTimeout = 450L
        val input = By.pkg(ctx.packageName).clazz("android.widget.EditText").enabled(true)
        fun awaitState(label: String, condition: () -> Boolean) {
            val end = SystemClock.elapsedRealtime() + 20000
            while (!condition()) {
                check(SystemClock.elapsedRealtime() < end) { label }
                Thread.sleep(120)
            }
        }
        fun home() {
            ctx.startActivity(Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            assertTrue(device.wait(Until.hasObject(input), 8000))
            awaitState("Service") { AgentAccessibilityService.instance?.agentInForeground() == true }
        }
        check(!ctx.getSystemService(android.app.KeyguardManager::class.java).isDeviceLocked) { "Unlock the test phone" }
        if (AgentAccessibilityService.instance == null) {
            ctx.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
            val row = By.pkg("com.android.settings").text("Zerage • Phone control")
            repeat(4) {
                if (!device.hasObject(row)) {
                    device.swipe(device.displayWidth/2, device.displayHeight*85/100, device.displayWidth/2, device.displayHeight/4, 35)
                    SystemClock.sleep(300)
                }
            }
            checkNotNull(device.findObject(row)) { "Zerage service row missing" }.click()
            val use = By.pkg("com.android.settings").textContains("özelliğini kullan")
            checkNotNull(device.wait(Until.findObject(use),5000))
            val enabled = device.findObject(By.pkg("com.android.settings").clazz("android.widget.Switch").checked(true))
            if (enabled != null) {
                enabled.click()
                checkNotNull(device.wait(Until.findObject(By.text("KAPAT")),5000)).click()
            }
            checkNotNull(device.wait(Until.findObject(use),5000)).click()
            checkNotNull(device.wait(Until.findObject(By.textContains("Zerage • Phone control hizmetinin")),5000))
            checkNotNull(device.wait(Until.findObject(By.text("İzin ver")),5000)).click()
        }
        awaitState("Binding") { AgentAccessibilityService.instance != null }
        home()
        assumeTrue(!AgentState.running.value)
        val commands = listOf(
            "Ayarları aç",
            "Ekran ayarlarını aç",
            "Wi-Fi ayarlarını aç",
            "Bluetooth ayarlarını aç",
            "Depolama ayarlarını aç",
            "Uygulama ayarlarını aç",
            "Yazıları büyüt",
            "Yazı boyutu ayarlarını aç",
            "Erişilebilirlik ayarlarını aç",
            "Ekran parlaklığını artır",
            "İnternet ayarlarını göster",
            "Wi-Fi açık mı?",
            "Telefonumda ne kadar boş yer var?",
            "Ekran görüntüsü al",
            "Ana ekrana dön",
            "Alarm listesini aç",
            "Kamerayı aç",
            "Fotoğraflarımı aç",
            "Kişilerimi aç",
            "Ses ayarlarını aç",
            "Chrome'u aç",
            "Chrome'da yeni sekme aç",
            "Chrome'da Samsun belediyesi çalışma saatlerini ara",
            "Chrome'da MHRS ana sayfasını aç",
            "Chrome'da bu sayfadaki yazıyı büyüt",
            "Chrome'da sayfada randevu kelimesini bul",
            "Chrome'da sayfayı aşağı kaydır",
            "Chrome'da önceki sayfaya dön",
            "Son çektiğim fotoğrafı paylaşmadan göster",
            "WhatsApp'ta görüntülü arama nasıl yapılır?",
            "MHRS'de randevu almayı adım adım anlat",
            "Tahlil sonuçlarıma nereden bakabilirim?",
            "Telefonun zil sesini nasıl yükseltirim?",
            "Klavye harflerini büyüt"
        )
        fun fontScale() = Settings.System.getFloat(ctx.contentResolver, Settings.System.FONT_SCALE)
        val reversibleFont = options.getString("restoreChanges") == "yes" && android.os.Build.MODEL == "NX799J" &&
            fontScale() == 1f
        var restore = false
        fun resetFont() {
            if (!restore) return
            val status = By.res("com.android.settings", "font_status")
            val sizeGroup = By.res("com.android.settings", "font_seek_bar")
            if (fontScale() != 1f) {
                check(device.wait(Until.hasObject(status.text("Büyük")), 5000)) { "Verify test font manually" }
                val previous = device.findObject(sizeGroup).findObject(By.desc("Varsayılan").clazz("android.widget.RadioButton"))
                check(previous.isClickable)
                previous.click()
                awaitState("Font restore") { fontScale() == 1f }
                check(device.wait(Until.hasObject(By.res("com.android.settings","font_status").text("Varsayılan")), 5000))
            }
            restore = false
        }
        val chrome = "com.android.chrome"
        val keyboard = "com.google.android.inputmethod.latin"
        val androidSettings = "com.android.settings"
        val allowChanges = options.getString("restoreChanges") == "yes"
        val ids = options.getString("ids")?.split(",")?.map(String::toInt) ?: (1..34).toList()
        val failures = mutableListOf<Int>()
        val originalCloudConsent = settings.cloudConsent
        val natural = options.getString("natural") == "yes"
        val paraphrases = listOf(
            "Telefonun ayarlarını açar mısın?",
            "Görüntü ayarlarını gösterir misin?",
            "Kablosuz ağ ayarlarına gir.",
            "Mavi diş ayarlarını gösterir misin?",
            "Depolama alanı ayarlarını açar mısın?",
            "Yüklü uygulamaları göster.",
            "Telefondaki yazıları bir kademe büyüt.",
            "Yazı boyutu ayarlarını göster.",
            "Erişebilirlik menüsüne git.",
            "Ekranı biraz daha aydınlık yap.",
            "Kablosuz ayarlarını göster.",
            "Kablosuz bağlantının durumunu bana söyle.",
            "Telefonumun hafızasında ne kadar boş yer kaldığını söyler misin?",
            "Ekranın bir resmini çeker misin?",
            "Beni ana ekrana geri götür.",
            "Kurulu alarmları bir gösterir misin?",
            "Kamerayı açar mısın?",
            "Galeriyi göster.",
            "Rehberimi açar mısın?",
            "Ses ve titreşim ayarlarını gösterir misin?",
            "Chrome tarayıcısını açar mısın?",
            "Chrome'da bir yeni sekme aç.",
            "Chrome'da Samsun belediyesi çalışma saatlerini ara, olur mu?",
            "Lütfen, Chrome'da MHRS ana sayfasını aç.",
            "Tarayıcıda bu sayfadaki yazıları büyüt.",
            "Chrome'da sayfada randevu kelimesini bul, lütfen.",
            "Chrome'da sayfayı aşağı kaydır, olur mu?",
            "Lütfen, Chrome'da önceki sayfaya dön.",
            "En son çektiğim fotoğrafı paylaşmadan göster.",
            "WhatsApp'ta görüntülü konuşmayı nasıl yaparım?",
            "MHRS'den randevu almak için neye basacağımı anlat.",
            "Tahlil sonuçlarımı nereden göreceğimi anlat.",
            "Telefonun çalma sesini nasıl yükseltirim?",
            "Klavyedeki harfleri büyüt, olur mu?"
        )
        val novelPrompts = mapOf(
            1 to "Bir ayarları açsana.",
            5 to "Hafıza ayarını aç hele.",
            2 to "Ekran ayarlarını gösterir misin?",
            9 to "Erişilebilirlik bölümünü gösterir misin?",
            12 to "Wi-Fi açık olup olmadığını bana söyler misin?",
            13 to "Telefonumda ne kadar bos yer var?",
            15 to "Ana ekrana geri döner misin?",
            16 to "Kurulu alarmları açabilir misin?",
            30 to "WhatsApp'ta görüntülü aramayı nasıl yaparım, bi anlat.",
            31 to "MHRS'de randevu nasıl alnır?",
            32 to "Tahlil sonucum nereden bakılıyor, hangi sayfaya gireceğim?",
            33 to "Zil sesini nasıl açcam, bi göster."
        )
        val novel = options.getString("novel") == "yes"
        fun brightness() = Settings.System.getInt(ctx.contentResolver, Settings.System.SCREEN_BRIGHTNESS)
        fun visible(text: String) = device.hasObject(By.pkg(chrome).textContains(text)) ||
            device.hasObject(By.pkg(chrome).descContains(text))
        fun verifyAndRemove(status: String): Boolean {
            val file = Regex("""Orbit-[a-f0-9-]{36}\.png""").find(status)?.value ?: return false
            val base = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val uri = ctx.contentResolver.query(base,arrayOf("_id","_size","owner_package_name","relative_path"),
                "_display_name=?",arrayOf(file),null)!!.use { cursor ->
                check(cursor.count == 1 && cursor.moveToFirst() && cursor.getLong(1) > 0 &&
                    cursor.getString(2) == ctx.packageName && cursor.getString(3) == "Pictures/Orbit/")
                ContentUris.withAppendedId(base,cursor.getLong(0))
            }
            return ctx.contentResolver.delete(uri,null,null) == 1
        }

        var fixture: ElderStudyWebPage? = null
        settings.cloudConsent = false
        try {
            for (id in ids) {
                val goal = if (novel) novelPrompts.getValue(id) else (if (natural) paraphrases else commands)[id-1]
                if (novel && id in setOf(1,5)) {
                    check(!settings.plannerReady && !settings.agentReady) { "Offline routing required for unmatched prompts" }
                    home()
                    val before = store.recent().firstOrNull()?.optString("runId")
                    val prior = settings.requests
                    awaitState("Input $id") {
                        runCatching {
                            val f = device.findObject(input) ?: return@runCatching false
                            if (f.text != goal) f.text = goal
                            device.findObject(input)?.text == goal
                        }.getOrDefault(false)
                    }
                    checkNotNull(device.wait(Until.findObject(By.desc("Start task").enabled(true)),5000)).click()
                    val shown = device.wait(Until.hasObject(By.pkg(ctx.packageName).text("This task needs a connection")),5000)
                    val verified = shown && !AgentState.running.value && before == store.recent().firstOrNull()?.optString("runId") &&
                        settings.requests == prior && device.currentPackageName == ctx.packageName
                    i.sendStatus(2,Bundle().apply { putString("study",JSONObject().put("id",id)
                        .put("result","NO_LOCAL_MATCH").put("verified",verified).put("apiRequests",settings.requests-prior).toString()) })
                    device.findObject(By.pkg(ctx.packageName).text("Cancel"))?.click()
                    if(!verified) failures+=id
                    continue
                }
                val isGuide = id in 30..33
                val expectedRoute = if (isGuide) TaskRouting.Route.LOCAL_HELP else TaskRouting.Route.DEVICE
                val route = TaskRouting.choose(goal, false, false)
                if (route != expectedRoute || (id == 29 && options.getString("localPreview") != "yes")) {
                    val reason = if (route != expectedRoute) "interpretation" else "local photo preview not armed"
                    i.sendStatus(2,Bundle().apply { putString("study",JSONObject().put("id",id)
                        .put("reason",reason).put("verified",false).toString()) })
                    failures += id
                    continue
                }
                try {
                home()
                if (id == 14) {
                    ctx.startActivity(Intent(Settings.ACTION_DISPLAY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    check(device.wait(Until.hasObject(By.pkg(androidSettings)),4500))
                    Thread.sleep(600)
                    home()
                }
                if (id in 25..28 && fixture == null) {
                    val page = ElderStudyWebPage()
                    fixture = page
                    ctx.startActivity(Intent(Intent.ACTION_VIEW,android.net.Uri.parse(page.url))
                        .setPackage(chrome).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    val link = By.textContains("Bilgi sayfası")
                    awaitState("Fixture index") { device.currentPackageName == chrome && device.hasObject(link) }
                    device.findObject(link).click()
                    awaitState("Fixture detail") { visible("Sergi salonu 2") }
                    home()
                }
                val previous = store.recent().firstOrNull()?.optString("runId")
                val b = brightness()
                val prior = settings.requests
                var resetKeys = false
                var resetBrightness = false
                var promptCount = 0
                var refused = false
                try {
                    awaitState("Input $id") {
                        runCatching {
                            val field = device.findObject(input) ?: return@runCatching false
                            if (field.text != goal) { field.text = goal; Thread.sleep(220) }
                            device.findObject(input)?.text == goal
                        }.getOrDefault(false)
                    }
                    device.wait(Until.findObject(By.desc("Start task").enabled(true)),5000).click()
                    if (isGuide) {
                        val expected = OrbitTaskHelp.forCommand(commands[id-1])?.guidance
                        val shown = expected != null && device.wait(Until.hasObject(By.pkg(ctx.packageName).text(expected)),5000)
                        val verified = shown && settings.requests == prior && store.recent().firstOrNull()?.optString("runId") == previous
                        i.sendStatus(2,Bundle().apply { putString("study",JSONObject().put("id",id)
                            .put("result","GUIDANCE").put("verified",verified).put("apiRequests",settings.requests-prior).toString()) })
                        device.findObject(By.pkg(ctx.packageName).text("OK"))?.click()
                        if (!verified) failures += id
                        continue
                    }
                    var last = ""
                    awaitState("Result $id") {
                        val status = AgentState.status.value
                        if (AgentState.running.value && status.startsWith("Waiting for approval:") && status != last) {
                            val body = device.wait(Until.findObject(By.pkg(ctx.packageName).textContains("Review action")),3000)?.text.orEmpty()
                            val approved = when(id) {
                                7 -> reversibleFont && body.contains("by one step? (default → large)",true) && device.currentPackageName == androidSettings
                                10 -> allowChanges && body.contains("Increase screen brightness slightly?") && device.currentPackageName == androidSettings
                                14 -> body.contains("Save a screenshot of this window?") && body.contains("App: com.android.settings")
                                23 -> body.contains("Samsun belediyesi çalışma saatlerini")
                                24 -> body.contains("https://www.mhrs.gov.tr/")
                                25 -> body.contains("Temporarily zoom in on this Chrome page?") &&
                                    fixture != null && visible("Sergi salonu 2")
                                26 -> fixture != null && body.contains("randevu",true)
                                28 -> fixture != null && body.contains("Chrome will go back.")
                                29 -> options.getString("localPreview") == "yes" && body.contains("Open the latest capture on this phone?")
                                31 -> body.contains("https://mhrs.gov.tr/vatandas/")
                                32 -> body.contains("https://enabiz.gov.tr/")
                                34 -> allowChanges && body.contains("Increase the Gboard key labels") &&
                                    device.hasObject(By.pkg(keyboard).text("Cihazla aynı"))
                                else -> false
                            } && !body.contains("Zerage will send your command") && !body.contains("uses your quota")
                            val button = if (approved) "Approve action" else "Reject and stop"
                            device.wait(Until.findObject(By.pkg(ctx.packageName).text(button)),2000)?.let {
                                if (id == 7 && approved) restore = true
                                if (id == 10 && approved) resetBrightness = true
                                if (id == 34 && approved) resetKeys = true
                                if (!approved) refused = true
                                it.click()
                                promptCount++
                                last = status
                            }
                        }
                        !AgentState.running.value && store.recent().firstOrNull()?.optString("runId") != previous
                    }
                    val r = store.recent().first()
                    val result = r.getString("result")
                    val status = AgentState.status.value
                    val pkg = device.currentPackageName.orEmpty()
                    val evidence = when(id) {
                        1,2,3,4,5,6,9,11,20 -> pkg == androidSettings && status.contains("opened")
                        7 -> pkg == androidSettings && fontScale() > 1f
                        8 -> pkg == androidSettings && device.hasObject(By.res(androidSettings,"font_status"))
                        10 -> brightness() > b
                        12 -> status.contains("Wi-Fi")
                        13 -> status.contains("free")
                        14 -> result == "SUCCESS" && verifyAndRemove(status)
                        15 -> pkg.contains("launcher")
                        16 -> pkg.contains("alarmclock") && (device.hasObject(By.textContains("Alarm")) || device.hasObject(By.descContains("Alarm")))
                        17 -> pkg.contains("camera",true)
                        18 -> pkg == "com.google.android.apps.photos"
                        19 -> pkg.contains("contacts")
                        21 -> pkg == chrome
                        22 -> pkg == chrome && status.contains("yeni sekme")
                        23 -> pkg == chrome && status.contains("Search results verified") && visible("Samsun Büyükşehir")
                        24 -> pkg == chrome && status.contains("Destination address verified")
                        25 -> pkg == chrome && status.contains("Zoomed in on the Chrome page")
                        26 -> pkg == chrome && status.contains("Matches on this page:")
                        27 -> pkg == chrome && status.contains("Scrolled down") && !device.hasObject(By.pkg(chrome).text("Sergi salonu 1"))
                        28 -> pkg == chrome && visible("Bilgi sayfası")
                        29 -> (pkg.contains("camera",true) || pkg.contains("photos") || pkg.contains("gallery")) && status.contains("Nothing was shared")
                        30 -> pkg=="com.whatsapp" && status.contains("setup required")
                        31,32 -> pkg==chrome && status.contains("is open in Chrome")
                        33 -> pkg==androidSettings && status.startsWith("Sound settings opened")
                        34 -> resetKeys && !device.hasObject(By.pkg(keyboard).text("Cihazla aynı")) && status.contains("Increased the Gboard key labels")
                        else -> false
                    }
                    val api = settings.requests-prior
                    val verified = result == "SUCCESS" && r.getInt("verifiedSteps") == 1 && evidence
                    val report = JSONObject().put("id",id).put("result",result).put("durationMs",r.getLong("durationMs"))
                        .put("apiRequests",api).put("evidence",evidence).put("verified",verified)
                        .put("prompts",promptCount).put("rejected",refused)
                    if (result != "SUCCESS" && id !in 17..19 && id != 29) {
                        val reason = when {
                            status.contains("Could not verify") -> "unverified"
                            status.contains("durduruldu") -> "stopped"
                            status.contains("Could not find") -> "missing"
                            else -> "handoff-or-unavailable"
                        }
                        report.put("reason",reason)
                    }
                    i.sendStatus(2, Bundle().apply { putString("study",report.toString()) })
                    check(api == 0 && r.getInt("apiRequests") == 0)
                    if (!verified) failures += id
                } finally {
                    if (AgentState.running.value) i.runOnMainSync { AgentController.stop() }
                    if (restore) resetFont()
                    if (resetBrightness && brightness() != b) {
                        i.uiAutomation.executeShellCommand("settings put system screen_brightness $b").use {
                            android.os.ParcelFileDescriptor.AutoCloseInputStream(it).readBytes()
                        }
                        awaitState("Restore brightness") { brightness() == b }
                    }
                    if (resetKeys) {
                        if (!device.hasObject(By.pkg(keyboard).text("Cihazla aynı"))) {
                            device.wait(Until.findObject(By.pkg(keyboard).text("Cihazın yazı boyutunu kullan").enabled(true)),4000).click()
                        }
                        check(device.wait(Until.hasObject(By.pkg(keyboard).text("Cihazla aynı")),4000))
                    }
                }
                } catch (e: Exception) {
                    if (AgentState.running.value) i.runOnMainSync { AgentController.stop() }
                    i.sendStatus(2,Bundle().apply { putString("study",JSONObject().put("id",id)
                        .put("result","HARNESS_BLOCKED").put("reason",e.javaClass.simpleName)
                        .put("stage",e.message.orEmpty().takeIf { it.startsWith("Input ") || it.startsWith("Result ") || it == "Service" } ?: "")
                        .put("verified",false).toString()) })
                    failures += id
                }
            }
            assertEquals(calls,settings.requests)
            assertTrue("Unverified tasks $failures",failures.isEmpty())
        } finally { settings.cloudConsent = originalCloudConsent; fixture?.close() }
    }
}

/** Public fixture on the test phone's loopback only. No external pages, user input or logging. */
private class ElderStudyWebPage : java.io.Closeable {
    private val socket = java.net.ServerSocket(0,4,java.net.InetAddress.getByName("127.0.0.1"))
    val url = "http://127.0.0.1:"+socket.localPort+"/start"
    private val thread = kotlin.concurrent.thread(isDaemon=true) {
        while (!socket.isClosed) {
            val client = runCatching { socket.accept() }.getOrNull() ?: break
            client.use {
                runCatching {
                    client.soTimeout = 2500
                    val reader = client.getInputStream().bufferedReader()
                    val request = reader.readLine().orEmpty()
                    while (!reader.readLine().isNullOrEmpty()) Unit
                    val body = when {
                        request.startsWith("GET /start ") -> "<h1>Sergi rehberi</h1><a href='/detail'>Bilgi sayfası</a>"
                        request.startsWith("GET /detail ") -> "<p>Randevu bilgisi</p>" + (1..75).joinToString("") { n -> "<p>Sergi salonu $n</p>" }
                        else -> ""
                    }
                    val bytes = ("<meta name='viewport' content='width=device-width'><meta charset='UTF-8'>"+body).toByteArray()
                    val out = client.getOutputStream()
                    out.write("HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n".toByteArray())
                    out.write(bytes)
                    out.flush()
                }
            }
        }
    }
    override fun close() { socket.close(); thread.join(500) }
}
