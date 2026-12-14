package com.universal.agent

import android.app.UiAutomation
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import com.universal.agent.control.AgentAccessibilityService
import com.universal.agent.core.AgentState
import com.universal.agent.storage.SecureSettings
import com.universal.agent.storage.TaskRunStore
import org.json.JSONObject
import kotlinx.coroutines.launch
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

    private fun clockText(moment: java.util.Date): String {
        val clock24 = android.text.format.DateFormat.is24HourFormat(ctx)
        val pattern = if (clock24) "HH:mm" else "hh:mm"
        val time = java.text.SimpleDateFormat(pattern, java.util.Locale.ROOT).format(moment)
        if (clock24) return time
        val hour = java.util.Calendar.getInstance().apply { timeInMillis = moment.time }.get(java.util.Calendar.HOUR_OF_DAY)
        return time + if (hour < 12) " ÖÖ" else " ÖS"
    }

    private fun verifyCompactApproval() {
        val settings = SecureSettings(ctx)
        val oldSetup = settings.setupDone
        val fontBefore = Settings.System.getFloat(ctx.contentResolver, Settings.System.FONT_SCALE, 1f)
        val previousFontRaw = device.executeShellCommand("settings get system font_scale").trim()
        val size = device.executeShellCommand("wm size")
        val density = device.executeShellCommand("wm density")
        check("Override size:" !in size && "Override density:" !in density) { "Expected unused AOSP display fixture" }
        val service: AgentAccessibilityService
        var resizeStarted = false
        var job: kotlinx.coroutines.Job? = null
        val answer = java.util.concurrent.atomic.AtomicReference<com.universal.agent.security.ApprovalGate.Review?>()
        try {
            settings.setupDone = true
            device.wakeUp()
            AospAccessibilityTestSetup.connect(ctx, device)
            service = checkNotNull(AgentAccessibilityService.instance)
            ctx.startActivity(Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
            resizeStarted = true
            device.executeShellCommand("wm size 480x560")
            device.executeShellCommand("wm density 320")
            device.executeShellCommand("settings put system font_scale 1.6")
            assertTrue("Compact display fixture not active", until(8000) {
                device.displayWidth == 480 && device.displayHeight == 560 &&
                    service.resources.configuration.fontScale == 1.6f
            })
            val longChoice = "Deneme ekranı: yalnızca bu test için hazırlanmış daha uzun ekran açıklaması."
            i.runOnMainSync {
                job = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main.immediate).launch {
                    answer.set(service.approval.review(
                        "Deneme onayı. " + "Bu açıklama ekran kaydırmasını sınamak için uzundur. ".repeat(12),
                        mapOf("fixture" to longChoice)))
                }
            }
            val approve = By.text("Bu işlemi onayla")
            val reject = By.text("Reddet ve durdur")
            val rejectButton = device.wait(Until.findObject(reject), 6000)
            checkNotNull(rejectButton) { "Reject button clipped on a 240dp wide short screen" }
            val acceptButton = device.wait(Until.findObject(approve), 3000)
            checkNotNull(acceptButton) { "Approve button clipped on a 240dp wide short screen" }
            for (button in listOf(rejectButton, acceptButton)) {
                val box = button.visibleBounds
                assertTrue("Approval control clipped: $box", box.width() >= 160 && box.height() >= 75 &&
                    box.left > 0 && box.right < device.displayWidth && box.top >= 0 && box.bottom < device.displayHeight)
                assertTrue(button.isEnabled && button.isClickable)
            }
            rejectButton.click()
            assertTrue("Rejection was not delivered", until(7000) { answer.get()?.approved == false && !device.hasObject(approve) })
            assertEquals(1.6f, Settings.System.getFloat(ctx.contentResolver, Settings.System.FONT_SCALE, 1f), 0f)
        } finally {
            i.runOnMainSync {
                job?.cancel()
                AgentAccessibilityService.instance?.approval?.cancel()
            }
            if (resizeStarted) {
                if (previousFontRaw == "null") device.executeShellCommand("settings delete system font_scale")
                else {
                    check(previousFontRaw.toFloatOrNull() == fontBefore)
                    device.executeShellCommand("settings put system font_scale $previousFontRaw")
                }
                device.executeShellCommand("wm density reset")
                device.executeShellCommand("wm size reset")
            }
            settings.setupDone = oldSetup
            device.pressHome()
        }
    }

    private fun verifyApprovalDeadline(expectTaskDeadline: Boolean) {
        val settings = SecureSettings(ctx)
        val oldSetup = settings.setupDone
        val calls = settings.requests
        val runs = TaskRunStore(ctx)
        val controller = com.universal.agent.core.AgentController
        val allow = By.text("Bu işlemi onayla")
        fun fontScale() = Settings.System.getFloat(ctx.contentResolver, Settings.System.FONT_SCALE, 1f)
        val before = fontScale()
        try {
            settings.setupDone = true
            device.wakeUp()
            AospAccessibilityTestSetup.connect(ctx, device)
            ctx.startActivity(Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
            assertTrue(device.wait(Until.hasObject(By.desc("Görevi başlat")), 8000))
            val prior = runs.recent().firstOrNull()?.optString("runId")
            i.runOnMainSync { controller.start(ctx, "Telefonun yazı boyutunu bir kademe büyüt",
                cloud = false, timeoutMillis = if (expectTaskDeadline) 14_000 else 90_000) }
            assertTrue("Approval was not shown", device.wait(Until.hasObject(allow), 10000))
            val shownAt = SystemClock.elapsedRealtime()
            assertEquals(before, fontScale(), 0f)
            assertTrue("An unanswered approval did not close", until(55_000) {
                !AgentState.running.value && !device.hasObject(allow) &&
                    runs.recent().firstOrNull()?.optString("runId") != prior
            })
            val result = runs.recent().first()
            assertEquals("Deadline types must not be confused",
                if (expectTaskDeadline) "TIMEOUT" else "APPROVAL_EXPIRED", result.getString("result"))
            assertEquals(0, result.getInt("verifiedSteps"))
            assertEquals(0, result.getInt("apiRequests"))
            assertEquals(calls, settings.requests)
            assertEquals(before, fontScale(), 0f)
            if (!expectTaskDeadline) assertTrue("Approval closed too early", SystemClock.elapsedRealtime() - shownAt >= 40_000)
            ctx.startActivity(Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
            assertTrue(device.wait(Until.hasObject(By.text(if (expectTaskDeadline) "Süre doldu" else "Onay süresi doldu")), 8000))
            if (!expectTaskDeadline) assertTrue(device.wait(Until.hasObject(By.textContains("Onay gelmediği için")), 5000))
        } finally {
            i.runOnMainSync { controller.stop() }
            settings.setupDone = oldSetup
            device.pressHome()
        }
    }

    private fun verifyStopIsolation() {
        val settings = SecureSettings(ctx)
        val savedSetup = settings.setupDone
        val requestCount = settings.requests
        val controller = com.universal.agent.core.AgentController
        val runs = TaskRunStore(ctx)
        val allow = By.text("Bu işlemi onayla")
        fun begin(goal: String) {
            ctx.startActivity(Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
            assertTrue(device.wait(Until.hasObject(By.desc("Görevi başlat")), 8000))
            i.runOnMainSync { controller.start(ctx, goal, cloud = false) }
            assertTrue("Approval not presented: $goal", device.wait(Until.hasObject(allow), 12000))
            assertTrue(AgentState.running.value)
        }
        fun stopAction(): android.app.PendingIntent = controller.taskNotification(ctx).actions.single().actionIntent
        fun deliver(action: android.app.PendingIntent) {
            val done = java.util.concurrent.CountDownLatch(1)
            action.send(ctx, 0, null, { _, _, _, _, _ -> done.countDown() },
                android.os.Handler(android.os.Looper.getMainLooper()))
            assertTrue("Stop broadcast was not delivered", done.await(8, java.util.concurrent.TimeUnit.SECONDS))
        }
        fun fontScale() = Settings.System.getFloat(ctx.contentResolver, Settings.System.FONT_SCALE, 1f)
        val originalScale = fontScale()
        try {
            settings.setupDone = true
            device.wakeUp()
            AospAccessibilityTestSetup.connect(ctx, device)
            begin("Telefonun yazı boyutunu bir kademe büyüt")
            val oldAction = stopAction()
            i.runOnMainSync { controller.stop() }
            assertTrue(until(8000) { !AgentState.running.value && !device.hasObject(allow) })
            assertEquals("CANCELLED", runs.recent().first().getString("result"))
            assertTrue(controller.taskNotification(ctx).actions.isNullOrEmpty())
            val firstId = runs.recent().first().getString("runId")

            val secondGoal = "Yazıları büyüt"
            begin(secondGoal)
            val currentAction = stopAction()
            i.runOnMainSync { controller.start(ctx, "Wi-Fi açık mı?", cloud = false) }
            assertEquals(secondGoal, AgentState.lastCommand.value)
            deliver(oldAction)
            assertTrue("Stop from the first task cancelled the second one", AgentState.running.value)
            assertTrue(device.hasObject(allow))
            assertEquals(firstId, runs.recent().first().getString("runId"))
            assertNotEquals("Different tasks must not reuse the same notification action", oldAction, currentAction)

            deliver(currentAction)
            assertTrue(until(8000) { !AgentState.running.value && !device.hasObject(allow) })
            val result = runs.recent().first()
            assertNotEquals(firstId, result.getString("runId"))
            assertEquals("CANCELLED", result.getString("result"))
            assertEquals(0, result.getInt("verifiedSteps"))
            assertEquals(0, result.getInt("apiRequests"))
            assertEquals(secondGoal, AgentState.lastCommand.value)
            assertEquals(originalScale, fontScale(), 0f)
            assertEquals(requestCount, settings.requests)
        } finally {
            i.runOnMainSync { controller.stop() }
            settings.setupDone = savedSetup
            device.pressHome()
        }
    }

    private fun verifyRestoredOutcome() {
        assumeTrue(Build.MODEL.startsWith("Android SDK") && Build.HARDWARE in setOf("ranchu", "goldfish"))
        val settings = SecureSettings(ctx)
        val previousSetup = settings.setupDone
        try {
            settings.setupDone = true
            ctx.startActivity(Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
            assertTrue(device.wait(Until.hasObject(By.text("Doğrulandı")), 8000))
            assertTrue(device.wait(Until.hasObject(By.textContains("Yazı boyutu ayarı:")), 5000))
            assertEquals("Toplam ve boş alanı göster ve telefonun yazı boyutu ne kadar?", AgentState.lastCommand.value)
            assertEquals("SUCCESS", AgentState.completion.value?.result?.name)
            assertFalse(AgentState.running.value)
        } finally { settings.setupDone = previousSetup }
    }

    @Test fun typedRequestsOnAosp() {
        assumeTrue(Build.MODEL.startsWith("Android SDK") && Build.HARDWARE in setOf("ranchu", "goldfish"))
        if (InstrumentationRegistry.getArguments().getString("verifyCompactApproval") == "yes") {
            verifyCompactApproval()
            return
        }
        val deadlineProbe = InstrumentationRegistry.getArguments().getString("verifyDeadline")
        if (deadlineProbe in setOf("approval", "task")) {
            verifyApprovalDeadline(deadlineProbe == "task")
            return
        }
        if (InstrumentationRegistry.getArguments().getString("verifyStopIsolation") == "yes") {
            verifyStopIsolation()
            return
        }
        if (InstrumentationRegistry.getArguments().getString("verifyRestoredResult") == "yes") {
            verifyRestoredOutcome()
            return
        }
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
            8 to "Yazı boyutu ayarlarını aç", 45 to "Metin boyutu ayarlarını göster",
            46 to "Batarya ayarlarını aç", 47 to "Bildirimleri nereden ayarlarım",
            48 to "Pil ayarlarını bul", 49 to "Telefonun yazı boyutunu bir kademe büyüt",
            14 to "Ekran görüntüsü al", 53 to "Ekran resmini çek",
            30 to "WhatsApp'ta görüntülü arama nasıl yapılır?",
            34 to "Klavye harflerini büyüt",
            54 to "Kablosuz ağ açık olup olmadığını söyler misin? Ardından dahili depolamada ne kadar boş yer kaldığını söyle.",
            55 to "Kablosuz bağlantının durumunu bildir ve telefondaki boş alanı bana göster",
            56 to "Kurulu alarmları bir gösterir misin?",
            57 to "Wi-Fi açık mı? Ardından fotoğrafları gönder",
            58 to "Boş alanı gösterme",
            68 to "İnternet var mı, ardından boş alanı göster, sonra ana ekrana dön",
            70 to "Şarjım yüzde kaç?", 71 to "Telefon şarj oluyor mu?",
            72 to "Pil seviyesi kaç, sonra telefon şarjda mı?",
            73 to "Alarm ekranına gider misin?", 74 to "Kurulu alarmlarımı açabilir misin?",
            75 to "İnternet var mı, sonra alarm sekmesine geç, ardından ana ekrana dön",
            76 to "Alarmı kapatma",
            80 to "Bluetooth açık mı?", 81 to "Mavi dişin durumunu söyle",
            82 to "Telefonumun Bluetooth’u açık olup olmadığını söyler misin?",
            83 to "Mavi diş ayarlarını aç", 84 to "Bluetooth açık mı, sonra hoparlörü eşleştir",
            85 to "Wi–Fi acik mi, sonra dahili depolamada ne kadar bos alan kaldi?",
            86 to "Erisilebilirlik ayarlarini ac",
            87 to "Kurulu alarmlari bir gosterir misin?",
            88 to "Wi–Fi acik mi, sonra fotograflari gonder",
            90 to "Wi-Fi açık mı?\nBoş alanı göster",
            91 to "1. Pil seviyesi kaç?\n2. Ses ayarlarını aç\n3. Ana ekrana dön",
            92 to "İnternet var mı; boş alanı göster; ana ekrana dön",
            93 to "- Wi-Fi açık mı?\n- Fotoğrafları gönder",
            94 to "Rahatsız etmeyin açık mı?", 95 to "Düşük güç modu etkin mi?",
            96 to "1. Rahatsiz etme modu acik mi?\n2. Pil tasarrufu açık mı?",
            97 to "Pil tasarrufu açık mı; rahatsız etmeyin modunu kapat",
            101 to "Şu an saat kaç?", 102 to "Bugun ayin kaci?",
            103 to "Telefon hangi saat diliminde?",
            104 to "1. Bugün günlerden ne?\n2. Saat kaç?",
            105 to "Saat kaç?; Saati ileri al",
            110 to "Muzik sesi kacta?", 111 to "Zil sesi kaçta?",
            112 to "Telefon sessizde mi?", 113 to "Medya sesi kaç?\nZil sesi kaçta?",
            114 to "Medya sesi kaç?; Zil sesini fulle",
            120 to "Parlaklık kaçta?", 121 to "Uyarlanabilir parlaklık etkin mi?",
            122 to "1. Ekran parlakligi ne kadar?\n2. Otomatik parlaklik acik mi?",
            123 to "Parlaklık kaçta?; Otomatik parlaklığı kapat",
            124 to "Ekran parlaklığını artır",
            130 to "Telefonun hafızası toplam kaç GB?",
            131 to "Dahili depolama durumunu göster",
            132 to "1. Toplam depolama alanı ne kadar?\n2. Boş alanı göster",
            133 to "Toplam depolama alanı ne kadar?; Eski dosyaları sil",
            140 to "Ekran kaç saniyede kapanıyor?", 141 to "Otomatik döndürme açık mı?",
            142 to "1. Ekran zaman asimi ne kadar?\n2. Otomatik dondurme acik mi?",
            143 to "Ekran ne zaman kapanıyor?; Otomatik döndürmeyi aç",
            150 to "Lütfen, telefonun ekranı ne kadar sonra kapanıyor ?",
            151 to "Telefonu çevirince ekran da dönüyor mu, lütfen?",
            152 to "1. Lutfen, ekran zaman asimi ne kadar ?\n2. Otomatik dondurme acik mi, lutfen ?",
            153 to "Lütfen, ekran ne zaman kapanıyor; Otomatik döndürmeyi aç",
            160 to "Ses ve titreşim ayarlarını aç, sonra Wi-Fi açık mı?",
            161 to "Toplam ve boş alanı göster ve Wi-Fi açık mı?",
            162 to "Lütfen, Wi-Fi açık mı,sonra boş alanı göster, lütfen?",
            163 to "Toplam ve boş alanı göster ve Wi-Fi açık mı ve dosyaları sil",
            164 to "1. Toplam ve boş alanı göster\n2. Wi-Fi açık mı?",
            170 to "Telefon uçak modunda mı?",
            171 to "Telefonda konum servisi açık mı?",
            172 to "Lutfen, ucak modu acik mi, sonra konum acik mi?",
            173 to "1. Konum açık mı?\n2. Uçak modu açık mı?",
            174 to "Uçak modu açık mı; konumu aç",
            180 to "Telefonun yazı boyutu ne kadar?",
            181 to "Telefon koyu temada mı?",
            182 to "1. Yazi boyutu kacta?\n2. Koyu tema acik mi?",
            183 to "Yazı boyutu kaç; koyu temayı aç",
            184 to "Karanlık mod açık mı, sonra yazı boyutu yüzde kaç?",
            190 to "Telefon koyu temada mı, sonra dosyaları sil",
            191 to "Arşivi sıkıştır, sonra boş alanı göster",
            192 to "Telefon koyu temada mı, sonra boş alanı göster",
            193 to "Kamerayı aç, sonra ekran görüntüsü al",
            200 to "Bir sonraki alarmım kaçta?",
            201 to "Kurulu alarm var mı?",
            202 to "1. Sonraki alarm ne zaman?\n2. Saat kaç?",
            203 to "Sonraki alarm kaçta; alarmı kapat",
            204 to "Saat uygulamasında alarm sekmesini aç",
            205 to "Kurulu alarmlarımı açabilir misin?",
            220 to "Karanlık mod açık mı, sonra telefonun saati kaç?",
            221 to "Toplam ve boş alanı göster ve telefonun yazı boyutu ne kadar?",
            222 to "Telefonun yazı boyutunu bir kademe büyüt",
            226 to "Telefonum şarjda mı?; Bugün günlerden ne?",
            227 to "Uçak modu açık mı, sonra ekran kendi kendine dönüyor mu?",
            230 to "Pil tasarrufu açık mı; telefon hangi saat diliminde?",
            231 to "Kurulu alarm var mı, sonra Wi-Fi'ye bağlı mıyım?",
            235 to "Ekran kapanma süresi ne kadar, sonra yazı boyutu yüzde kaç?",
            236 to "Uçak modu açık mı, ardından koyu tema açık mı?",
            240 to "Telefonumun modeli ne?",
            241 to "Bende hangi Android sürümü var?",
            242 to "Güvenlik yaması hangi tarih?",
            243 to "1. Telefonun modeli ne?\n2. Android surumu kac?\n3. Guvenlik yamasi tarihi ne?",
            244 to "Android sürümü ne; sürümü güncelle",
            245 to "Telefonum hangi model, sonra dahili depolama durumunu göster",
            250 to "Telefon 24 saat biçiminde mi?",
            251 to "Saat kaç, sonra saat biçimi ne?",
            252 to "1. Saat bicimi ne?\n2. Bugun gunlerden ne?",
            253 to "Saat biçimi ne; saati ileri al",
            260 to "Dahili depolamanın yüzde kaçı boş?",
            261 to "Telefonda yüzde kaç boş alan var?",
            262 to "1. Depolamanin yuzde kaci bos?\n2. Toplam depolama alani ne kadar?",
            263 to "Depolamanın yüzde kaçı boş; dosyaları sil",
            264 to "Telefonum hangi model, sonra boş alan oranı nedir?",
            270 to "Telefonum 12 saatlik mi?",
            271 to "Yirmi dort saat bicimi acik mi?",
            272 to "Saat on iki saatlik düzende mi, sonra bugün hangi gün?",
            273 to "Telefon 12 saatlik mi; 24 saat biçimini aç",
            280 to "Ekran yatay mı dikey mi?",
            281 to "Ekran su an yatay mi?",
            282 to "Telefonun ekranı dikey mi?",
            283 to "Ekran hangi yönde, sonra otomatik döndürme açık mı?",
            284 to "Ekran yatay mı; ekranı döndür",
            290 to "Telefon şarja takılı mı?",
            291 to "Telefon gucunu nereden aliyor?",
            292 to "Şarja bağlı mı, sonra telefon şarj oluyor mu?",
            293 to "Şarja takılı mı; pili yüzde seksende durdur",
            300 to "İnternet Wi-Fi mi mobil veri mi?",
            301 to "Telefon hangi baglantiyi kullaniyor?",
            302 to "İnternet nereden geliyor, sonra Wi-Fi açık mı?",
            303 to "İnternet Wi-Fi mi mobil veri mi; mobil veriyi kapat",
            310 to "Wi-Fi açık mı? Şarjım yüzde kaç?",
            311 to "Wi-Fi acik mi? Sonra sarjim yuzde kac? Bugun hangi gun?",
            312 to "Telefon şarja takılı mı? Sonra saat biçimi ne?",
            313 to "Wi-Fi açık mı? Sonra Wi-Fi'yi kapat",
            314 to "Arşivi sıkıştır? Şarjım yüzde kaç?",
            315 to "Wi-Fi açık mı? Pil seviyesi kaç? Bugün hangi gün? Saat kaç?",
            316 to "Wi-Fi açık mı? Kamerayı aç",
            320 to "1. Wi-Fi açık mı? 2. Bugün hangi gün?",
            321 to "1) Wi-Fi açık mı 2) Telefon 24 saat biçiminde mi 3) Bugün hangi gün",
            322 to "1. Wi-Fi açık mı? 3. Bugün hangi gün?",
            323 to "1. Wi-Fi açık mı? 2. Wi-Fi'yi kapat",
            324 to "1. Wi-Fi açık mı? 2. Saat kaç? 3. Bugün hangi gün? 4. Pil yüzde kaç?",
            325 to "1. Wi-Fi açık mı? 2. Wi-Fi açık mı? 2. Bugün hangi gün?",
            326 to "1. Wi-Fi açık mı? 2.",
            330 to "Pil kaç derece?",
            331 to "Telefonumun batarya sicakligi kac derece?",
            332 to "1. Pil sıcaklığını söyler misin? 2. Pil yüzde kaç?",
            333 to "Pil kaç derece? Telefonu kapat",
            340 to "Video sesi kapalı mı?",
            341 to "Muzigin sesi acik mi?",
            342 to "1. Medya sessize alınmış mı? 2. Telefonun zil modu ne?",
            343 to "Medya sesi açık mı? Müzik sesini aç",
            350 to "Ekran boyutu ayarı kaç?",
            351 to "Ekran olcegi yuzde kac?",
            352 to "1. Ekran boyutu ayarı kaç? 2. Yazı boyutu kaç?",
            353 to "Ekran boyutu ayarı kaç? Ekranı büyüt",
            360 to "Pil yüzde kaç? Pil kaç derece? Saat kaç?",
            361 to "Pil kaç derece? Pil yüzde kaç?",
            362 to "1. Pil yüzde kaç? 2. Pil kaç derece? 3. Ana ekrana dön",
            363 to "Saat kaç? Pil yüzde kaç? Pil kaç derece?",
            370 to "Otomatik tarih ve saat açık mı?",
            371 to "Saat dilimi otomatik mi?",
            372 to "1. Otomatik tarih ve saat açık mı? 2. Otomatik saat dilimi acik mi?",
            373 to "Saat dilimi otomatik mi? Otomatik saati kapat",
            374 to "Telefon saati kendi kendine ayarlaniyor mu?",
            380 to "Mobil veri açık mı?",
            381 to "Hucresel veri acik mi?",
            382 to "1. Telefonun mobil verisi kapalı mı? 2. İnternet Wi-Fi mi mobil veri mi?",
            383 to "Mobil veri açık mı? Mobil veriyi kapat",
            384 to "Mobil veri açık mı? İnternet çalışıyor mu?",
            60 to "Kablosuz ağa bağlı mıyım?", 61 to "Telefonda internet var mı?",
            62 to "Wi-Fi açık mı, ardından Wi-Fi'ye bağlı mıyım?",
            51 to "MHRS'den nasıl randevu alırım", 52 to "Tahlillerimi göster",
            1 to "Ayarları aç", 2 to "Ekran ayarlarını aç", 3 to "Wi-Fi ayarlarını aç", 4 to "Bluetooth ayarlarını aç",
            5 to "Depolama ayarlarını aç", 6 to "Uygulama ayarlarını aç", 9 to "Erişilebilirlik ayarlarını aç",
            11 to "İnternet ayarlarını göster", 12 to "Wi-Fi açık mı?", 13 to "Telefonumda ne kadar boş yer var?",
            15 to "Ana ekrana dön", 16 to "Alarm listesini aç", 17 to "Kamerayı aç",
            18 to "Fotoğraflarımı aç", 19 to "Kişilerimi aç", 20 to "Ses ayarlarını aç"
        )
        if (ctx.packageManager.getLaunchIntentForPackage("com.android.chrome") == null) {
            cases[21] = "Chrome'u aç"
            cases[65] = "Wi-Fi açık mı, sonra Chrome'u aç, ardından ana ekrana dön"
            cases[66] = "Boş alanı göster, sonra internet var mı, ardından Chrome'u aç"
            cases[67] = "Chrome'u aç, ardından ana ekrana dön"
        }
        val failed = mutableListOf<Int>()
        val audioFixture = InstrumentationRegistry.getArguments().getString("audioFixture")
        val audioManager = ctx.getSystemService(android.media.AudioManager::class.java)
        val previousRingerMode = if (audioFixture != null) audioManager.ringerMode else null
        val originalMedia = if (audioFixture != null) audioManager.getStreamVolume(android.media.AudioManager.STREAM_MUSIC) else null
        val originalRing = if (audioFixture != null) audioManager.getStreamVolume(android.media.AudioManager.STREAM_RING) else null
        try {
            settings.setupDone = true
            device.wakeUp()
            AospAccessibilityTestSetup.connect(ctx, device)
            val filter = InstrumentationRegistry.getArguments().getString("probeIds")
                ?.split(",")?.map(String::toInt)?.toSet()
            val selected = if (filter == null) cases.filterKeys { it !in setOf(14,30,34,46,47,48,49,51,52,53,60,61,62,70,71,72,80,81,82,94,95,96,97,101,102,103,104,105,110,111,112,113,114,120,121,122,123,124,140,141,142,143,150,151,152,153,170,171,172,173,174,180,181,182,183,184,200,201,202,203,204,205,222,290,291,292,293,300,301,302,303,330,331,332,333,340,341,342,343,350,351,352,353,360,361,362,363,370,371,372,373,374,380,381,382,383,384) } else cases.filterKeys { it in filter }
            check(selected.isNotEmpty()) { "No matching probes" }
            if (filter != null) assertEquals("Missing requested probes", filter, selected.keys)
            if (selected.keys.any { it in 110..114 }) {
                assertTrue("Disposable audio fixture must be confirmed",
                    InstrumentationRegistry.getArguments().getString("audioFixture") in setOf("normal","vibrate"))
            }
            if (audioFixture == "normal") {
                assertEquals(android.media.AudioManager.RINGER_MODE_NORMAL, previousRingerMode)
                audioManager.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, 3, 0)
                audioManager.setStreamVolume(android.media.AudioManager.STREAM_RING, 5, 0)
                assertTrue("Emulator volume fixture did not reach 3/5", until(5000) {
                    audioManager.getStreamVolume(android.media.AudioManager.STREAM_MUSIC) == 3 &&
                        audioManager.getStreamVolume(android.media.AudioManager.STREAM_RING) == 5
                })
            }
            if (selected.keys.any { it in 340..343 }) {
                assertEquals("normal", audioFixture)
                val fixture = InstrumentationRegistry.getArguments().getString("mediaFixture")
                if (fixture == "disabled") {
                    val stream = android.media.AudioManager.STREAM_MUSIC
                    audioManager.setStreamVolume(stream, 0, 0)
                    assertTrue("Emulator media fixture did not reach mute or zero", until(5000) {
                        audioManager.isStreamMute(stream) || audioManager.getStreamVolume(stream) == 0
                    })
                } else assertEquals("enabled", fixture)
            }
            if (audioFixture == "vibrate") {
                assertEquals(android.media.AudioManager.RINGER_MODE_NORMAL, previousRingerMode)
                audioManager.ringerMode = android.media.AudioManager.RINGER_MODE_VIBRATE
                assertTrue(until(3000) { audioManager.ringerMode == android.media.AudioManager.RINGER_MODE_VIBRATE })
            }
            val alarmManager = ctx.getSystemService(android.app.AlarmManager::class.java)
            val alarmFixture = InstrumentationRegistry.getArguments().getString("nextAlarmFixture")
            var fixtureTime = ""
            if (selected.keys.any { it in 200..203 }) {
                assertTrue("Expected AOSP test alarm fixture", alarmFixture in setOf("none","scheduled"))
                assertNull("Reserved emulator must not start with any active alarm", alarmManager.nextAlarmClock)
                if (alarmFixture == "scheduled") {
                    val clock = java.time.ZonedDateTime.now().plusHours(3).withSecond(0).withNano(0)
                    ctx.startActivity(Intent(android.provider.AlarmClock.ACTION_SET_ALARM).setPackage("com.android.deskclock")
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        .putExtra(android.provider.AlarmClock.EXTRA_HOUR, clock.hour)
                        .putExtra(android.provider.AlarmClock.EXTRA_MINUTES, clock.minute)
                        .putExtra(android.provider.AlarmClock.EXTRA_MESSAGE, "ORBIT_AOSP_TEST_ONLY")
                        .putExtra(android.provider.AlarmClock.EXTRA_RINGTONE, android.provider.AlarmClock.VALUE_RINGTONE_SILENT)
                        .putExtra(android.provider.AlarmClock.EXTRA_VIBRATE, false)
                        .putExtra(android.provider.AlarmClock.EXTRA_SKIP_UI, true))
                    assertTrue("Test alarm was not scheduled for the requested time", until(8000) {
                        alarmManager.nextAlarmClock?.triggerTime == clock.toInstant().toEpochMilli()
                    })
                    fixtureTime = clockText(java.util.Date.from(clock.toInstant()))
                }
            }
            for ((id, goal) in selected) {
                val deskClock = "com.android.deskclock"
                val alarmTab = By.pkg(deskClock).desc("Alarm").selected(true)
                val stopwatch = By.pkg(deskClock).desc("Stopwatch")
                val switches = By.res(deskClock, "onoff")
                val previousSwitches = if (id == 73 || id == 204) {
                    ctx.startActivity(Intent(android.provider.AlarmClock.ACTION_SHOW_ALARMS).setPackage(deskClock)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    assertTrue(device.wait(Until.hasObject(alarmTab), 8000))
                    val saved = device.findObjects(switches).map { it.isChecked }
                    checkNotNull(device.wait(Until.findObject(stopwatch), 4000)).click()
                    assertTrue(device.wait(Until.hasObject(stopwatch.selected(true)), 5000))
                    saved
                } else emptyList()
                if (id in setOf(14,53)) {
                    ctx.startActivity(Intent(Settings.ACTION_DISPLAY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    assertTrue("Test target Settings unavailable", until(5000) { device.currentPackageName == "com.android.settings" })
                }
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
                fun fontScale() = Settings.System.getFloat(ctx.contentResolver, Settings.System.FONT_SCALE, 1f)
                val fontBefore = fontScale()
                val densityBefore = ctx.resources.configuration.densityDpi
                val audio = ctx.getSystemService(android.media.AudioManager::class.java)
                val media = android.media.AudioManager.STREAM_MUSIC
                val ring = android.media.AudioManager.STREAM_RING
                fun audioSnapshot() = listOf(audio.getStreamVolume(media), audio.getStreamVolume(ring), audio.ringerMode,
                    if (audio.isStreamMute(media)) 1 else 0, if (audio.isStreamMute(ring)) 1 else 0)
                val beforeAudio = if (id in 110..114 || id in 340..343) audioSnapshot() else emptyList()
                fun mode() = Settings.System.getInt(ctx.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, -1)
                fun level() = Settings.System.getInt(ctx.contentResolver, Settings.System.SCREEN_BRIGHTNESS, -1)
                val originalMode = mode()
                val originalLevel = level()
                fun displayPrefs() = listOf(
                    Settings.System.getInt(ctx.contentResolver, Settings.System.SCREEN_OFF_TIMEOUT, -1),
                    Settings.System.getInt(ctx.contentResolver, Settings.System.ACCELEROMETER_ROTATION, -1))
                val beforePrefs = if (id in 140..143 || id in 150..153 || id in 280..284) displayPrefs() else emptyList()
                fun connectionSwitches() = listOf(
                    Settings.Global.getInt(ctx.contentResolver, Settings.Global.AIRPLANE_MODE_ON, -1),
                    if (ctx.getSystemService(android.location.LocationManager::class.java).isLocationEnabled) 1 else 0)
                val beforeSwitches = if (id in 170..174) connectionSwitches() else emptyList()
                fun nightConfig() = ctx.applicationContext.resources.configuration.uiMode and 0x30
                val originalNight = nightConfig()
                val formatBefore = Settings.System.getString(ctx.contentResolver, Settings.System.TIME_12_24)
                fun autoDateTime() = listOf(
                    Settings.Global.getInt(ctx.contentResolver, Settings.Global.AUTO_TIME, -1),
                    Settings.Global.getInt(ctx.contentResolver, Settings.Global.AUTO_TIME_ZONE, -1))
                val autoBefore = if (id in 370..374) autoDateTime() else emptyList()
                val orientationBefore = ctx.resources.configuration.orientation
                fun batterySnapshot(): Pair<Int,Int> {
                    val intent = ctx.registerReceiver(null, android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED))
                    return (intent?.getIntExtra(android.os.BatteryManager.EXTRA_PLUGGED, -1) ?: -1) to
                        (intent?.getIntExtra(android.os.BatteryManager.EXTRA_STATUS, -1) ?: -1)
                }
                fun networkSwitches() = listOf(
                    Settings.Global.getString(ctx.contentResolver, Settings.Global.AIRPLANE_MODE_ON),
                    Settings.Global.getString(ctx.contentResolver, "mobile_data"),
                    ctx.getSystemService(android.net.wifi.WifiManager::class.java).isWifiEnabled.toString())
                val switchesBefore = if (id in 300..303 || id in 310..316 || id in 320..326 || id in 380..384) networkSwitches() else emptyList()
                val batteryBefore = if (id in 290..293 || id in 330..333) batterySnapshot() else null
                fun rawTemperature() = ctx.registerReceiver(null, android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED))
                    ?.getIntExtra(android.os.BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
                val temperatureBefore = if (id in 330..333 || id in 360..363) rawTemperature() else null
                val beforeRun = java.time.Instant.now()
                val previousAlarm = if (id in 200..203) alarmManager.nextAlarmClock?.triggerTime else null
                val prior = store.recent().firstOrNull()?.optString("runId")
                device.wait(Until.findObject(By.desc("Görevi başlat").enabled(true)),3000).click()
                if (id in setOf(37,57,84,88,93,97,105,114,123,133,143,153,163,174,183,190,191,193,203,244,253,263,273,284,293,303,313,314,315,316,322,323,324,325,326,333,343,353,373,383)) {
                    assertTrue("Missing rejection for $id", device.wait(Until.hasObject(By.text("Listeyi çalıştırmadım")), 5000))
                    device.findObject(By.text("Komutu düzenle")).click()
                    assertTrue("Command was lost for $id", device.wait(Until.hasObject(selector.text(goal)), 5000))
                    if (id in 110..114 || id == 343) assertEquals(beforeAudio, audioSnapshot())
                    if (id in setOf(143,153,284)) assertEquals(beforePrefs, displayPrefs())
                    if (id == 284) assertEquals(orientationBefore, ctx.resources.configuration.orientation)
                    if (id == 293 || id == 333) assertEquals(batteryBefore, batterySnapshot())
                    if (id == 333) assertEquals(temperatureBefore, rawTemperature())
                    if (id == 303 || id in 313..316 || id in 322..326 || id == 383) assertEquals(switchesBefore, networkSwitches())
                    if (id in setOf(253,273)) assertEquals(formatBefore, Settings.System.getString(ctx.contentResolver, Settings.System.TIME_12_24))
                    if (id == 373) assertEquals(autoBefore, autoDateTime())
                    if (id == 203) assertEquals(previousAlarm, alarmManager.nextAlarmClock?.triggerTime)
                    if (id == 174) assertEquals(beforeSwitches, connectionSwitches())
                    if (id == 183) { assertEquals(originalNight, nightConfig()); assertEquals(fontBefore, fontScale(), 0f) }
                    if (id == 353) {
                        assertEquals(fontBefore, fontScale(), 0f)
                        assertEquals(densityBefore, ctx.resources.configuration.densityDpi)
                    }
                    if (id == 123) {
                        assertEquals(originalMode, mode())
                        if (originalMode == 0) assertEquals(originalLevel, level())
                    }
                    assertEquals(ctx.packageName, device.currentPackageName)
                    assertEquals(prior, store.recent().firstOrNull()?.optString("runId"))
                    assertEquals(calls, settings.requests)
                    continue
                }
                if (id in setOf(58,76)) {
                    check(device.wait(Until.hasObject(By.text("Bu görev için bağlantı gerekiyor")), 5000))
                    device.findObject(By.text("Vazgeç")).click()
                    assertEquals(ctx.packageName, device.currentPackageName)
                    assertEquals(prior, store.recent().firstOrNull()?.optString("runId"))
                    assertEquals(calls, settings.requests)
                    continue
                }
                if (id == 222) {
                    val allow = By.text("Bu işlemi onayla")
                    assertTrue(device.wait(Until.hasObject(allow), 12000))
                    assertTrue(AgentState.running.value)
                    assertEquals(fontBefore, fontScale(), 0f)
                    i.runOnMainSync { com.universal.agent.core.AgentController.stop() }
                    assertTrue(until(8000) { !AgentState.running.value && !device.hasObject(allow) })
                    val cancelled = store.recent().first()
                    assertNotEquals(prior, cancelled.getString("runId"))
                    assertEquals("CANCELLED", cancelled.getString("result"))
                    assertEquals(0, cancelled.getInt("verifiedSteps"))
                    assertEquals(0, cancelled.getInt("apiRequests"))
                    assertEquals(calls, settings.requests)
                    assertEquals(fontBefore, fontScale(), 0f)
                    // Font settings may remain in front when the user stops the task. Return to Orbit to inspect its result.
                    ctx.startActivity(Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
                    assertTrue("Cancellation result missing after returning to Orbit",
                        device.wait(Until.hasObject(By.text("Durduruldu")), 8000))
                    continue
                }
                if (id in setOf(14,46,47,48,49,51,52,53)) {
                    val accept = id in setOf(14,46,47,49)
                    val button = By.text(if (accept) "Bu işlemi onayla" else "Reddet ve durdur")
                    if (until(12000) {
                            device.hasObject(button) || store.recent().firstOrNull()?.optString("runId") != prior
                        } && device.hasObject(button)) {
                        val expected = when (id) {
                            14,53 -> "Uygulama: com.android.settings"
                            49 -> "Telefonun yazı boyutu"
                            51 -> "https://mhrs.gov.tr/vatandas/"
                            52 -> "https://enabiz.gov.tr/"
                            else -> "Hiçbir ayar değeri değiştirilmeyecek."
                        }
                        assertTrue("Wrong approval text $id", device.hasObject(By.textContains(expected)))
                        if (id == 49) assertEquals(fontBefore, fontScale(), 0f)
                        device.findObject(button).click()
                    } else failed.add(id)
                    if (id in 46..47) repeat(3) {
                        if (device.wait(Until.hasObject(By.textContains("Ayarlar listesinde aşağı kaydırılsın mı?")), 1200)) {
                            device.findObject(button)?.click()
                        }
                    }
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
                assertEquals(result, AgentState.completion.value?.result?.name)
                assertEquals(status, AgentState.completion.value?.summary)
                if (id in setOf(65,66,67,221)) assertTrue("Missing result badge for $id",
                    device.wait(Until.hasObject(By.text(AgentState.completion.value!!.title)), 5000))
                assertEquals(0,run.getInt("apiRequests"))
                assertEquals(calls,settings.requests)
                when (id) {
                    320,321 -> {
                        assertEquals("SUCCESS", result)
                        assertEquals(ctx.packageName, pkg)
                        assertEquals(if (id == 320) 2 else 3, count)
                        assertEquals(switchesBefore, networkSwitches())
                        assertEquals(formatBefore, Settings.System.getString(ctx.contentResolver, Settings.System.TIME_12_24))
                        val wifi = if (switchesBefore.last() == "true") "açık" else "kapalı"
                        val format = if (android.text.format.DateFormat.is24HourFormat(ctx)) "Evet, telefon 24 saat biçiminde."
                            else "Hayır, telefon 12 saat biçiminde (ÖÖ/ÖS)."
                        val expected = if (id == 321) "Wi-Fi $wifi • $format • Bugün " else "Wi-Fi $wifi • Bugün "
                        assertTrue(status, status.startsWith(expected))
                    }
                    310,311,312 -> {
                        assertEquals("SUCCESS", result)
                        assertEquals(ctx.packageName, pkg)
                        assertEquals(if (id == 311) 3 else 2, count)
                        assertEquals(switchesBefore, networkSwitches())
                        assertEquals(formatBefore, Settings.System.getString(ctx.contentResolver, Settings.System.TIME_12_24))
                        if (id == 312) {
                            assertTrue(status, status.startsWith("Güç kaynağı bağlı"))
                            assertTrue(status, status.contains(" • Saat biçimi:"))
                        } else {
                            val wifi = if (switchesBefore.last() == "true") "açık" else "kapalı"
                            assertTrue(status, status.startsWith("Wi-Fi $wifi • Pil yüzde "))
                            if (id == 311) assertTrue(status, status.contains(" • Bugün "))
                        }
                    }
                    380,381,382,384 -> {
                        val args = InstrumentationRegistry.getArguments()
                        val fixture = args.getString("mobileDataFixture") ?: error("Missing mobile data fixture")
                        val wifi = args.getString("mobileRouteFixture") == "wifi"
                        assertEquals(fixture == "on", switchesBefore[1] == "1")
                        assertEquals(wifi, switchesBefore.last() == "true")
                        assertEquals(switchesBefore, networkSwitches())
                        assertEquals("SUCCESS", result)
                        assertEquals(if (id in setOf(382,384)) 2 else 1, count)
                        assertEquals(ctx.packageName, pkg)
                        val data = "Mobil veri ayarı: " + if (fixture == "on") "açık" else "kapalı"
                        assertTrue(status, status.startsWith(data))
                        if (id == 382) assertTrue(status, status.contains(" • Orbit bağlantısı: " + if (wifi) "Wi-Fi" else "mobil veri"))
                        if (id == 384) assertTrue(status, status.contains(" • Android internet erişimini doğruladı"))
                    }
                    300,301,302 -> {
                        val fixture = InstrumentationRegistry.getArguments().getString("routeFixture")
                        val expected = when (fixture) {
                            "wifi" -> "Orbit bağlantısı: Wi-Fi"
                            "cellular" -> "Orbit bağlantısı: mobil veri"
                            "offline" -> "Orbit için etkin ağ bağlantısı yok"
                            else -> error("Missing route fixture")
                        }
                        val network = ctx.getSystemService(android.net.ConnectivityManager::class.java)
                        val caps = network.activeNetwork?.let(network::getNetworkCapabilities)
                        when (fixture) {
                            "wifi" -> assertTrue(caps?.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) == true)
                            "cellular" -> assertTrue(caps?.hasTransport(android.net.NetworkCapabilities.TRANSPORT_CELLULAR) == true)
                            "offline" -> assertNull(network.activeNetwork)
                        }
                        assertEquals(switchesBefore, networkSwitches())
                        assertEquals("SUCCESS", result)
                        assertEquals(ctx.packageName, pkg)
                        assertEquals(if (id == 302) 2 else 1, count)
                        assertTrue(status, status.startsWith(expected))
                        if (id == 302) assertTrue(status, status.contains(if (fixture == "wifi") "Wi-Fi açık" else "Wi-Fi kapalı"))
                    }
                    60,62 -> {
                        val expectedLink = InstrumentationRegistry.getArguments().getString("expectLink")
                        val expectedText = if (expectedLink == "on") "Bir Wi-Fi ağına bağlısın" else "Şu anda bir Wi-Fi ağına bağlı değilsin"
                        assertTrue(expectedLink == "on" || expectedLink == "off")
                        if (result != "SUCCESS" || count != (if (id == 60) 1 else 2) || !status.contains(expectedText) ||
                            (id == 62 && !status.contains(if (expectedLink == "on") "Wi-Fi açık" else "Wi-Fi kapalı"))) failed.add(id)
                    }
                    61 -> {
                        val network = ctx.getSystemService(android.net.ConnectivityManager::class.java)
                        val active = network.activeNetwork
                        val caps = active?.let(network::getNetworkCapabilities)
                        val expected = when {
                            active == null -> "Android etkin bir internet bağlantısı görmüyor"
                            caps == null -> "Android ağ durumunu doğrulayamadı"
                            caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED) -> "Android internet erişimini doğruladı"
                            caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL) -> "Bu ağ internete çıkmak için giriş istiyor"
                            else -> "Bir ağ bağlantısı var ama Android internet erişimini doğrulayamadı"
                        }
                        if (result != "SUCCESS" || count != 1 || !status.contains(expected)) failed.add(id)
                    }
                    65 -> if (result != "PARTIAL_SUCCESS" || count != 1 || pkg != ctx.packageName ||
                        !status.contains("1/3") || !status.contains("Wi-Fi") || !status.contains("Chrome") ||
                        !status.contains("1 adım başlatılmadı")) failed.add(id)
                    66 -> if (result != "PARTIAL_SUCCESS" || count != 2 || pkg != ctx.packageName ||
                        !status.contains("2/3") || !status.contains("boş alan") || !status.contains("internet") ||
                        !status.contains("Chrome")) failed.add(id)
                    67 -> if (result != "FAILED" || count != 0 || pkg != ctx.packageName ||
                        !status.contains("Chrome") || !status.contains("1 adım başlatılmadı")) failed.add(id)
                    68 -> if (result != "SUCCESS" || count != 3 || !pkg.contains("launcher") ||
                        !status.contains("internet") || !status.contains("boş alan")) failed.add(id)
                    370,371,372,374 -> {
                        val args = InstrumentationRegistry.getArguments()
                        val autoTime = args.getString("autoTimeFixture")?.toInt() ?: error("Missing automatic time fixture")
                        val autoZone = args.getString("autoZoneFixture")?.toInt() ?: error("Missing automatic zone fixture")
                        assertEquals(listOf(autoTime, autoZone), autoBefore)
                        assertEquals(autoBefore, autoDateTime())
                        assertEquals(formatBefore, Settings.System.getString(ctx.contentResolver, Settings.System.TIME_12_24))
                        assertEquals(ctx.packageName, pkg)
                        if (autoZone == -1 && id == 371) {
                            assertEquals("HUMAN_INTERVENTION_REQUIRED", result)
                            assertEquals(0, count)
                            assertTrue(status, status.contains("Android otomatik saat dilimi ayarını doğrulayamadı."))
                        } else {
                            assertEquals("SUCCESS", result)
                            assertEquals(if (id == 372) 2 else 1, count)
                            val time = "Otomatik tarih ve saat ayarı: " + if (autoTime == 1) "açık" else "kapalı"
                            val zone = "Otomatik saat dilimi ayarı: " + if (autoZone == 1) "açık" else "kapalı"
                            val expected = when (id) { 371 -> zone; 372 -> "$time • $zone"; else -> time }
                            assertTrue(status, status.startsWith(expected))
                        }
                    }
                    360,361,362,363 -> {
                        val args = InstrumentationRegistry.getArguments()
                        val invalid = args.getString("tempLabel") == "invalid"
                        val raw = args.getString("tempRaw")?.toInt() ?: error("Missing temperature fixture")
                        assertEquals(raw, temperatureBefore)
                        assertEquals(temperatureBefore, rawTemperature())
                        assertEquals(ctx.packageName, pkg)
                        val firstCount = if (id == 361) 0 else if (id == 363) 2 else 1
                        val attempted = firstCount + 1
                        if (invalid) {
                            assertEquals(if (id == 361) "HUMAN_INTERVENTION_REQUIRED" else "PARTIAL_SUCCESS", result)
                            assertEquals(firstCount, count)
                            assertTrue(status, status.contains("$attempted. adım tamamlanmadı: Android pil sıcaklığını doğrulayamadı."))
                            assertFalse(status, status.contains(" °C"))
                            assertEquals(id != 361, status.contains("Pil yüzde " + args.getString("batteryLevel")))
                            assertEquals(id == 363, status.contains("Telefon saati:"))
                            if (id != 363) assertTrue(status, status.contains("1 adım başlatılmadı"))
                            else assertFalse(status, status.contains("adım başlatılmadı"))
                        } else {
                            assertEquals("SUCCESS", result)
                            assertEquals(if (id == 361) 2 else 3, count)
                            assertTrue(status, status.contains("Pil sıcaklığı: " + args.getString("tempLabel") + " °C"))
                            assertTrue(status, status.contains("Pil yüzde " + args.getString("batteryLevel")))
                            if (id == 360) assertTrue(status, status.contains("Telefon saati:"))
                        }
                    }
                    330,331,332 -> {
                        val args = InstrumentationRegistry.getArguments()
                        val label = args.getString("tempLabel")
                        val raw = args.getString("tempRaw")?.toInt()
                        assertNotNull(raw)
                        assertEquals(raw, temperatureBefore)
                        assertEquals(temperatureBefore, rawTemperature())
                        assertEquals(batteryBefore, batterySnapshot())
                        assertEquals(ctx.packageName, pkg)
                        if (label == "invalid") {
                            assertEquals("HUMAN_INTERVENTION_REQUIRED", result)
                            assertEquals(0, count)
                            assertTrue(status, status.contains("Android pil sıcaklığını doğrulayamadı."))
                            assertFalse(status, status.contains(" °C"))
                        } else {
                            assertEquals("SUCCESS", result)
                            assertEquals(if (id == 332) 2 else 1, count)
                            assertTrue(status, status.startsWith("Pil sıcaklığı: $label °C"))
                            if (id == 332) assertTrue(status, status.contains(" • Pil yüzde " + args.getString("batteryLevel")))
                        }
                    }
                    290,291,292 -> {
                        val (source, charge, sourceLabel, chargeLabel) = when (InstrumentationRegistry.getArguments().getString("powerFixture")) {
                            "usbPaused" -> listOf(2, 4, "Güç kaynağı bağlı: USB.", "Güç kaynağı bağlı ama telefon şarj olmuyor")
                            "acFull" -> listOf(1, 5, "Güç kaynağı bağlı: priz adaptörü.", "Pil dolu")
                            "battery" -> listOf(0, 3, "Güç kaynağı bağlı değil; telefon pille çalışıyor.", "Telefon şarjda değil")
                            else -> error("Missing power fixture")
                        }
                        assertEquals(source to charge, batteryBefore)
                        assertEquals(batteryBefore, batterySnapshot())
                        assertEquals("SUCCESS", result)
                        assertEquals(ctx.packageName, pkg)
                        assertEquals(if (id == 292) 2 else 1, count)
                        assertTrue(status, status.startsWith(sourceLabel.toString()))
                        if (id == 292) assertTrue(status, status.contains(" • $chargeLabel"))
                    }
                    70,71,72 -> {
                        val args = InstrumentationRegistry.getArguments()
                        val level = args.getString("batteryLevel")?.toIntOrNull()
                        val mode = args.getString("chargeMode")
                        val chargeText = when (mode) {
                            "charging" -> "Telefon şarj oluyor"
                            "unplugged" -> "Telefon şarjda değil"
                            "paused" -> "Güç kaynağı bağlı ama telefon şarj olmuyor"
                            else -> error("Missing battery fixture")
                        }
                        if (result != "SUCCESS" || count != (if (id == 72) 2 else 1) || pkg != ctx.packageName ||
                            (id != 71 && (level == null || !status.contains("Pil yüzde $level"))) ||
                            (id != 70 && !status.contains(chargeText))) failed.add(id)
                    }
                    73,74,204 -> if (result != "SUCCESS" || count != 1 || pkg != deskClock ||
                        !status.contains("Alarm listesi açıldı") || !device.hasObject(alarmTab) ||
                        !device.hasObject(By.res(deskClock, "alarms_recycler_view")) ||
                        (id in setOf(73,204) && previousSwitches != device.findObjects(switches).map { it.isChecked })) failed.add(id)
                    75 -> if (result != "SUCCESS" || count != 3 || !pkg.contains("launcher") ||
                        !status.contains("Alarm listesi açıldı") || !status.contains("internet")) failed.add(id)
                    80,81,82 -> {
                        val mode = InstrumentationRegistry.getArguments().getString("bluetoothFixture")
                        assertTrue(mode == "on" || mode == "off")
                        val expected = if (mode == "on") "Bluetooth açık" else "Bluetooth kapalı"
                        if (result != "SUCCESS" || count != 1 || pkg != ctx.packageName || !status.contains(expected))
                            failed.add(id)
                    }
                    83 -> if (result != "SUCCESS" || count != 1 || pkg != "com.android.settings" ||
                        !status.contains("Bluetooth ayarları açıldı")) failed.add(id)
                    91 -> if (result != "SUCCESS" || count != 3 || !pkg.contains("launcher") ||
                        !status.contains("Pil yüzde") || !status.contains("Ses ayarları açıldı")) failed.add(id)
                    92 -> if (result != "SUCCESS" || count != 3 || !pkg.contains("launcher") ||
                        !status.contains("internet") || !status.contains("boş alan")) failed.add(id)
                    94,95,96 -> {
                        val args = InstrumentationRegistry.getArguments()
                        val dnd = when (args.getString("dndFixture")) {
                            "all" -> "Rahatsız etmeyin kapalı"
                            "priority" -> "Rahatsız etmeyin açık (öncelikli bildirimler)"
                            "alarms" -> "Rahatsız etmeyin açık (yalnızca alarmlar)"
                            else -> error("Missing DND fixture")
                        }
                        val saver = when (args.getString("saverFixture")) {
                            "on" -> "Pil tasarrufu açık"
                            "off" -> "Pil tasarrufu kapalı"
                            else -> error("Missing saver fixture")
                        }
                        if (result != "SUCCESS" || count != (if (id == 96) 2 else 1) || pkg != ctx.packageName ||
                            (id != 95 && !status.contains(dnd)) || (id != 94 && !status.contains(saver))) failed.add(id)
                    }
                    101,102,103,104 -> {
                        val expectedZone = InstrumentationRegistry.getArguments().getString("clockZone")
                            ?: error("Missing time-zone fixture")
                        assertEquals(expectedZone, java.util.TimeZone.getDefault().id)
                        val locale = java.util.Locale.forLanguageTag("tr-TR")
                        val dateFormat = java.text.SimpleDateFormat("d MMMM yyyy EEEE", locale)
                        val offsetFormat = java.text.SimpleDateFormat("XXX", java.util.Locale.ROOT)
                        val boundaries = listOf(java.util.Date.from(beforeRun), java.util.Date())
                        val correctDate = boundaries.any { status.contains("Bugün " + dateFormat.format(it)) }
                        val correctTime = boundaries.any { status.contains("Telefon saati: " + clockText(it)) }
                        val correctZone = boundaries.any {
                            status.contains("UTC" + offsetFormat.format(it).replace("Z", "+00:00") + " ($expectedZone)")
                        }
                        if (result != "SUCCESS" || count != (if (id == 104) 2 else 1) || pkg != ctx.packageName ||
                            (id in setOf(101,104) && !correctTime) || (id in setOf(102,104) && !correctDate) ||
                            (id == 103 && !correctZone)) failed.add(id)
                    }
                    340,341,342 -> {
                        val fixture = InstrumentationRegistry.getArguments().getString("mediaFixture")
                        val volume = beforeAudio[0]
                        val muted = beforeAudio[3] == 1
                        if (fixture == "enabled") assertTrue(volume > 0 && !muted)
                        else if (fixture == "disabled") assertTrue(volume == 0 || muted)
                        else error("Missing media fixture")
                        val expected = when {
                            muted -> "Medya sesi sessize alınmış"
                            volume == 0 -> "Medya sesi 0 kademede"
                            else -> "Medya sesi açık ($volume/${audio.getStreamMaxVolume(media)} kademe)"
                        }
                        assertEquals(beforeAudio, audioSnapshot())
                        assertEquals("SUCCESS", result)
                        assertEquals(ctx.packageName, pkg)
                        assertEquals(if (id == 342) 2 else 1, count)
                        assertTrue(status, status.startsWith(expected))
                        if (id == 342) assertTrue(status, status.contains(" • Telefonun zil modu:"))
                    }
                    110,111,112,113 -> {
                        val fixture = InstrumentationRegistry.getArguments().getString("audioFixture")
                        if (fixture == "normal") {
                            assertEquals(android.media.AudioManager.RINGER_MODE_NORMAL, beforeAudio[2])
                            assertNotEquals(beforeAudio[0], beforeAudio[1])
                        } else assertEquals(android.media.AudioManager.RINGER_MODE_VIBRATE, beforeAudio[2])
                        val expectedMedia = "Medya sesi: ${beforeAudio[0]}/${audio.getStreamMaxVolume(media)} kademe"
                        val expectedRing = "Zil sesi: ${beforeAudio[1]}/${audio.getStreamMaxVolume(ring)} kademe"
                        val expectedMode = if (fixture == "normal") "Telefonun zil modu: sesli" else "Telefonun zil modu: titreşimde"
                        if (result != "SUCCESS" || count != (if (id == 113) 2 else 1) || pkg != ctx.packageName ||
                            (id in setOf(110,113) && !status.contains(expectedMedia)) ||
                            (id in setOf(111,113) && !status.contains(expectedRing)) ||
                            (id == 112 && !status.contains(expectedMode)) || beforeAudio != audioSnapshot()) failed.add(id)
                    }
                    120,121,122 -> {
                        val args = InstrumentationRegistry.getArguments()
                        val auto = args.getString("brightnessFixture") == "auto"
                        assertEquals(if (auto) 1 else 0, originalMode)
                        val expectedMode = if (auto) "Otomatik parlaklık açık" else "Otomatik parlaklık kapalı"
                        val expectedLevel = if (auto) "Anlık parlaklık düzeyi bu ayardan okunamıyor."
                            else "Ekran parlaklığı ayarı: $originalLevel/255"
                        if (!auto) assertEquals(args.getString("brightnessLevel")?.toInt(), originalLevel)
                        if (result != "SUCCESS" || count != (if (id == 122) 2 else 1) || pkg != ctx.packageName ||
                            (id != 120 && !status.contains(expectedMode)) || (id != 121 && !status.contains(expectedLevel)) ||
                            (auto && status.contains("/255")) || originalMode != mode() ||
                            (!auto && originalLevel != level())) failed.add(id)
                    }
                    124 -> if (result != "HUMAN_INTERVENTION_REQUIRED" || count != 0 || pkg != ctx.packageName ||
                        originalMode != 1 || mode() != 1 || !status.contains("Otomatik parlaklık ayarına dokunulmadı")) failed.add(id)
                    260,261,262,264 -> {
                        assertEquals("SUCCESS", result)
                        assertEquals(ctx.packageName, pkg)
                        assertEquals(if (id in setOf(262,264)) 2 else 1, count)
                        val manager = ctx.getSystemService(android.app.usage.StorageStatsManager::class.java)
                        val uuid = android.os.storage.StorageManager.UUID_DEFAULT
                        val expected = (100.0 * manager.getFreeBytes(uuid) / manager.getTotalBytes(uuid)).toInt()
                        val ratio = Regex("""boş alan oranı: yaklaşık %([0-9]+)""").find(status)
                        assertNotNull("Percent missing: $status", ratio)
                        assertTrue(status, kotlin.math.abs(expected - ratio!!.groupValues[1].toInt()) <= 1)
                        if (id == 262) assertTrue(status, status.indexOf("Toplam dahili depolama:") > status.indexOf("boş alan oranı"))
                        if (id == 264) assertTrue(status, status.indexOf("Telefon modeli:") in 0 until status.indexOf("boş alan oranı"))
                    }
                    130,131,132 -> {
                        val cache = ctx.getSystemService(android.app.usage.StorageStatsManager::class.java)
                        val uuid = android.os.storage.StorageManager.UUID_DEFAULT
                        val turkish = ctx.createConfigurationContext(android.content.res.Configuration().apply {
                            setLocale(java.util.Locale.forLanguageTag("tr-TR"))
                        })
                        val total = android.text.format.Formatter.formatShortFileSize(turkish, cache.getTotalBytes(uuid))
                        val free = android.text.format.Formatter.formatShortFileSize(turkish, cache.getFreeBytes(uuid))
                        val correct = when (id) {
                            130 -> status.contains("Toplam dahili depolama: $total") && !status.contains("boş alan")
                            131 -> status.contains("$free boş alan") && status.contains("$total toplam kapasite")
                            else -> status.contains("Toplam dahili depolama: $total") && status.contains("$free boş alan")
                        }
                        if (!correct || result != "SUCCESS" || count != (if (id == 132) 2 else 1) ||
                            pkg != ctx.packageName) failed.add(id)
                    }
                    280,281,282,283 -> {
                        val fixture = InstrumentationRegistry.getArguments().getString("orientationFixture")
                        val landscape = orientationBefore == android.content.res.Configuration.ORIENTATION_LANDSCAPE
                        if (fixture != null) assertEquals(if (fixture == "landscape") 2 else 1, orientationBefore)
                        assertEquals(orientationBefore, ctx.resources.configuration.orientation)
                        assertEquals(beforePrefs, displayPrefs())
                        assertEquals("SUCCESS", result)
                        assertEquals(ctx.packageName, pkg)
                        assertEquals(if (id == 283) 2 else 1, count)
                        val direction = if (landscape) "yatay" else "dikey"
                        val expected = when (id) {
                            281,282 -> (if (landscape == (id == 281)) "Evet" else "Hayır") + ", ekran $direction."
                            else -> "Ekran yönü: $direction"
                        }
                        assertTrue(status, status.startsWith(expected))
                        if (id == 283) {
                            val rotate = if (beforePrefs[1] == 1) "açık" else "kapalı"
                            assertTrue(status, status.contains("Otomatik döndürme $rotate"))
                        }
                    }
                    140,141,142,150,151,152 -> {
                        val args = InstrumentationRegistry.getArguments()
                        val expectedTime = when (args.getString("screenFixture")) {
                            "short" -> "30 saniye"
                            "long" -> "1 dakika 30 saniye"
                            else -> error("Missing screen fixture")
                        }
                        val expectedRotate = when (args.getString("screenFixture")) {
                            "short" -> "Otomatik döndürme kapalı"
                            "long" -> "Otomatik döndürme açık"
                            else -> error("Missing rotation fixture")
                        }
                        if (result != "SUCCESS" || count != (if (id in setOf(142,152)) 2 else 1) ||
                            pkg != ctx.packageName || beforePrefs != displayPrefs() ||
                            (id !in setOf(141,151) && !status.contains(expectedTime)) ||
                            (id !in setOf(140,150) && !status.contains(expectedRotate))) failed.add(id)
                    }
                    200,201,202 -> {
                        assertEquals(previousAlarm, alarmManager.nextAlarmClock?.triggerTime)
                        assertEquals("SUCCESS", result)
                        assertEquals(ctx.packageName, pkg)
                        assertEquals(if (id == 202) 2 else 1, count)
                        if (alarmFixture == "scheduled") {
                            assertTrue(status, status.contains("Sıradaki alarm:") && status.contains("saat $fixtureTime"))
                        } else assertTrue(status, status.contains("Android planlanmış bir alarm bildirmiyor"))
                        if (id == 202) assertTrue(status, status.contains("Telefon saati:"))
                    }
                    205 -> if (result != "HUMAN_INTERVENTION_REQUIRED" || count != 0 ||
                        !status.contains("Saat uygulaması bulunamadı") || pkg != ctx.packageName) failed.add(id)
                    250,251,252,270,271,272 -> {
                        val expected = InstrumentationRegistry.getArguments().getString("clockFormatFixture")
                        val clock24 = android.text.format.DateFormat.is24HourFormat(ctx)
                        if (expected != null) assertEquals(expected == "24", clock24)
                        assertEquals(formatBefore, Settings.System.getString(ctx.contentResolver, Settings.System.TIME_12_24))
                        assertEquals("SUCCESS", result)
                        assertEquals(ctx.packageName, pkg)
                        assertEquals(if (id in setOf(251,252,272)) 2 else 1, count)
                        val label = if (id in setOf(250,270,271,272)) {
                            val wants24 = id in setOf(250,271)
                            val prefix = if (clock24 == wants24) "Evet" else "Hayır"
                            val format = if (clock24) "24 saat biçiminde" else "12 saat biçiminde (ÖÖ/ÖS)"
                            "$prefix, telefon $format."
                        } else if (clock24) "Saat biçimi: 24 saat" else "Saat biçimi: 12 saat (ÖÖ/ÖS)"
                        assertTrue(status, status.contains(label))
                        if (id == 251) {
                            val now = listOf(java.util.Date.from(beforeRun), java.util.Date()).map { "Telefon saati: " + clockText(it) }
                            assertTrue(status, now.any { status.startsWith(it + " • ") })
                        }
                        if (id in setOf(252,272)) assertTrue(status, status.indexOf("Bugün ") > status.indexOf(label))
                    }
                    240,241,242,243,245 -> {
                        val patchFormat = java.time.format.DateTimeFormatter.ofPattern("d MMMM uuuu", java.util.Locale.forLanguageTag("tr-TR"))
                        assertEquals("SUCCESS", result)
                        assertEquals(ctx.packageName, pkg)
                        assertEquals(if (id == 243) 3 else if (id == 245) 2 else 1, count)
                        if (id in setOf(240,243,245)) assertTrue(status, status.contains("Telefon modeli:") && status.contains(Build.MODEL))
                        if (id in setOf(241,243)) assertTrue(status, status.contains("Android sürümü: ${Build.VERSION.RELEASE}"))
                        if (id in setOf(242,243)) assertTrue(status, status.contains("Android güvenlik yaması: " +
                            java.time.LocalDate.parse(Build.VERSION.SECURITY_PATCH).format(patchFormat)))
                        if (id == 243) assertTrue(status, status.indexOf("Telefon modeli:") < status.indexOf("Android sürümü:") &&
                            status.indexOf("Android sürümü:") < status.indexOf("Android güvenlik yaması:"))
                        if (id == 245) assertTrue(status, status.indexOf("boş alan") > status.indexOf("Telefon modeli:"))
                    }
                    235,236 -> {
                        assertEquals("SUCCESS", result)
                        assertEquals(ctx.packageName, pkg)
                        assertEquals(2, count)
                        if (id == 235) {
                            assertTrue(status, status.contains("Ekran kapanma süresi") &&
                                status.indexOf("Yazı boyutu ayarı:") > status.indexOf("Ekran kapanma süresi"))
                            if (Settings.System.getInt(ctx.contentResolver, Settings.System.SCREEN_OFF_TIMEOUT, -1) == Int.MAX_VALUE) {
                                assertTrue(status, status.contains("24 günden uzun"))
                            }
                        }
                        if (id == 236) assertTrue(status, status.contains("Uçak modu") &&
                            status.indexOf("Koyu tema") > status.indexOf("Uçak modu"))
                    }
                    230,231 -> {
                        assertEquals("SUCCESS", result)
                        assertEquals(ctx.packageName, pkg)
                        assertEquals(2, count)
                        if (id == 230) assertTrue(status, status.contains("Pil tasarrufu") && status.indexOf("saat dilimi") > status.indexOf("Pil tasarrufu"))
                        if (id == 231) assertTrue(status, status.contains("alarm") && status.indexOf("Wi-Fi") > status.indexOf("alarm"))
                    }
                    226,227 -> {
                        assertEquals("SUCCESS", result)
                        assertEquals(ctx.packageName, pkg)
                        assertEquals(2, count)
                        if (id == 226) assertTrue(status, status.contains("şarj") && status.indexOf("Bugün") > status.indexOf("şarj"))
                        if (id == 227) assertTrue(status, status.contains("Uçak modu") &&
                            status.indexOf("Otomatik döndürme") > status.indexOf("Uçak modu"))
                    }
                    220,221 -> {
                        assertEquals("SUCCESS", result)
                        assertEquals(2, count)
                        assertEquals(ctx.packageName, pkg)
                        if (id == 220) assertTrue(status, status.contains("Koyu tema") && status.contains("Telefon saati:"))
                        if (id == 221) assertTrue(status, status.contains("toplam kapasite") && status.contains("Yazı boyutu ayarı:"))
                        // The old stop receiver may be tapped after completion. It must not replace this result.
                        i.runOnMainSync { com.universal.agent.core.AgentController.stop() }
                        assertEquals("Idle stop replaced the verified result", status, AgentState.status.value)
                        assertEquals(run.getString("runId"), store.recent().first().getString("runId"))
                        if (id == 221) {
                            i.runOnMainSync { AgentState.log("ORBIT_TEST_UNRELATED_NOTICE") }
                            assertEquals(status, AgentState.completion.value?.summary)
                            assertTrue(device.wait(Until.hasObject(By.text(status)), 5000))
                        }
                    }
                    192 -> if (result != "SUCCESS" || count != 2 || pkg != ctx.packageName ||
                        !status.contains("Koyu tema") || status.indexOf("boş alan") <= status.indexOf("Koyu tema")) failed.add(id)
                    350,351,352 -> {
                        val args = InstrumentationRegistry.getArguments()
                        val density = args.getString("densityFixture")?.toInt() ?: error("Missing density fixture")
                        val font = args.getString("fontFixture")?.toFloat() ?: error("Missing font fixture")
                        assertEquals(density, densityBefore)
                        assertEquals(densityBefore, ctx.resources.configuration.densityDpi)
                        assertEquals(font, fontBefore, 0f)
                        assertEquals(fontBefore, fontScale(), 0f)
                        assertEquals("SUCCESS", result)
                        assertEquals(ctx.packageName, pkg)
                        assertEquals(if (id == 352) 2 else 1, count)
                        val expected = "Ekran boyutu ayarı: %" + args.getString("screenPercent") + " (varsayılan %100)"
                        assertTrue(status, status.startsWith(expected))
                        if (id == 352) assertTrue(status, status.contains(" • Yazı boyutu ayarı: %" + Math.round(font * 100)))
                    }
                    180,181,182,184 -> {
                        val args = InstrumentationRegistry.getArguments()
                        val expectedFont = args.getString("fontFixture")?.toInt() ?: error("Missing font fixture")
                        val expectedNight = args.getString("nightFixture") ?: error("Missing theme fixture")
                        assertEquals(expectedFont / 100f, fontBefore, .001f)
                        assertEquals(if (expectedNight == "yes") 0x20 else 0x10, originalNight)
                        assertEquals(fontBefore, fontScale(), 0f)
                        assertEquals(originalNight, nightConfig())
                        assertEquals(ctx.packageName, pkg)
                        assertEquals("SUCCESS", result)
                        assertEquals(if (id >= 182) 2 else 1, count)
                        val textFont = "Yazı boyutu ayarı: %$expectedFont"
                        val textNight = "Koyu tema " + if (expectedNight == "yes") "açık" else "kapalı"
                        if (id != 181) assertTrue(status, status.contains(textFont))
                        if (id != 180) assertTrue(status, status.contains(textNight))
                        if (id == 182) assertTrue(status, status.indexOf(textFont) < status.indexOf(textNight))
                        if (id == 184) assertTrue(status, status.indexOf(textNight) < status.indexOf(textFont))
                    }
                    170,171,172,173 -> {
                        val args = InstrumentationRegistry.getArguments()
                        val airborne = args.getString("airplaneFixture")?.toInt() ?: error("Missing airplane fixture")
                        val located = args.getString("locationFixture")?.toInt() ?: error("Missing location fixture")
                        assertEquals(listOf(airborne, located), beforeSwitches)
                        assertEquals(beforeSwitches, connectionSwitches())
                        assertEquals("SUCCESS", result)
                        assertEquals(if (id >= 172) 2 else 1, count)
                        assertEquals(ctx.packageName, pkg)
                        val expectedAir = "Uçak modu " + if (airborne == 1) "açık" else "kapalı"
                        val expectedLocation = "Konum ayarı " + if (located == 1) "açık" else "kapalı"
                        if (id != 171) assertTrue(status, status.contains(expectedAir))
                        if (id != 170) assertTrue(status, status.contains(expectedLocation))
                        if (id == 172) assertTrue(status, status.indexOf(expectedAir) < status.indexOf(expectedLocation))
                        if (id == 173) assertTrue(status, status.indexOf(expectedLocation) < status.indexOf(expectedAir))
                    }
                    160 -> if (result != "SUCCESS" || count != 2 || pkg != "com.android.settings" ||
                        !status.contains("Ses ayarları açıldı") || !status.contains("Wi-Fi")) failed.add(id)
                    161,164 -> if (result != "SUCCESS" || count != 2 || pkg != ctx.packageName ||
                        !status.contains("toplam kapasite") || !status.contains("boş alan") ||
                        status.indexOf("Wi-Fi") <= status.indexOf("toplam kapasite")) failed.add(id)
                    162 -> if (result != "SUCCESS" || count != 2 || pkg != ctx.packageName ||
                        !status.contains("Wi-Fi") || status.indexOf("boş alan") <= status.indexOf("Wi-Fi")) failed.add(id)
                    35,54,55,85,90 -> if (count != 2 || !status.contains("Wi-Fi") || !status.contains("boş alan")) failed.add(id)
                    36 -> if (count != 2 || !pkg.contains("launcher")) failed.add(id)
                    21 -> if (count != 0 || pkg != ctx.packageName || result == "SUCCESS") failed.add(id)
                    8,45 -> if (result != "SUCCESS" || pkg != "com.android.settings" || !status.contains("Yazı boyutu")) failed.add(id)
                    46,47 -> if (result != "SUCCESS" || pkg != "com.android.settings" ||
                        !status.contains(if (id == 46) "Pil" else "Bildirimler")) failed.add(id)
                    14 -> if (result != "SUCCESS" || count != 1 || !status.contains("Pictures/Orbit/Orbit-") ||
                        pkg != "com.android.settings") failed.add(id)
                    53 -> if (result != "HUMAN_INTERVENTION_REQUIRED" || count != 0 || pkg != "com.android.settings") failed.add(id)
                    30 -> if (result != "HUMAN_INTERVENTION_REQUIRED" || count != 0 || pkg != ctx.packageName ||
                        !status.contains("WhatsApp yüklü veya etkin değil")) failed.add(id)
                    34 -> if (result != "HUMAN_INTERVENTION_REQUIRED" || count != 0 || pkg != ctx.packageName ||
                        !status.contains("Etkin klavye Gboard değil") || fontScale() != fontBefore) failed.add(id)
                    48,51,52 -> if (result != "HUMAN_INTERVENTION_REQUIRED" || count != 0 || pkg != ctx.packageName) failed.add(id)
                    49 -> if (result != "SUCCESS" || count != 1 || fontScale() <= fontBefore) failed.add(id)
                    2,6,9,20,86 -> if (result != "SUCCESS" || pkg != "com.android.settings") failed.add(id)
                    16,44,56,87 -> if (result != "SUCCESS" || pkg != "com.android.deskclock") failed.add(id)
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
            previousRingerMode?.let { if (audioManager.ringerMode != it) audioManager.ringerMode = it }
            originalMedia?.let { audioManager.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, it, 0) }
            originalRing?.let { audioManager.setStreamVolume(android.media.AudioManager.STREAM_RING, it, 0) }
            settings.setupDone = setupBefore
            device.pressHome()
        }
    }
}
