package com.universal.agent.core

import android.content.Intent
import androidx.core.net.toUri
import com.universal.agent.control.AgentAccessibilityService
import com.universal.agent.tools.AndroidToolExecutor
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeoutOrNull
import java.net.URI
import java.util.Locale

/** Single, user-initiated requests. Never compose them or accept them from a model. */
internal enum class LocalAction {
    RING_UP, RING_MAX, MEDIA_UP, MEDIA_DOWN, MEDIA_MAX, FONT_OPEN, FONT_UP, WHATSAPP_VIDEO, MHRS, LAB_RESULTS,
    BRIGHTNESS_UP, BRIGHTNESS_MAX, BRIGHTNESS_MIN, SCREENSHOT, PAGE_ZOOM, KEYBOARD_UP, RECENT_PHOTO, BATTERY_MENU, NOTIFICATIONS_MENU;

    companion object {
        private val tr = Locale.forLanguageTag("tr")
        private val calls = Regex("""whatsapp(?:'?(?:ta|tan)| üzerinden)? (?:nasıl görüntülü ararım|görüntülü (?:arama nasıl yapılır|arama yap|ara|arama ekranını aç|arama başlat))""")
        private val appointment = Regex("""mhrs(?:'?(?:de|den)| üzerinden)? randevu(?:su nasıl alınır| almayı adım adım anlat| (?:nasıl )?al(?:ırım)?| (?:sayfasını|ekranını) aç)""")
        private val results = Regex("""(?:e-?nabız(?:'?(?:da|dan))? )?tahlil (?:sonuçlarıma nereden bakabilirim|sonuçlarımı (?:nerede görebilirim|aç|göster))""")
        private val ring = Regex("""(?:telefonun |telefonumun )?zil sesini (?:nasıl yükseltirim|(?:bir kademe )?(?:yükselt|artır|arttır|aç))""")
        private const val fontTarget = """(?:telefonun |telefondaki )?(?:yazıları|yazı(?: tipi)? boyutunu|yazı tipini|metin boyutunu)"""
        private val font = Regex("""$fontTarget (?:bir kademe )?(?:büyüt|artır|arttır)""")
        private val fontHelp = Regex("""$fontTarget nasıl (?:büyütürüm|artırırım|arttırırım)""")

        fun asksFontHelp(text: String): Boolean =
            fontHelp.matches(text.trim().lowercase(tr).trimEnd('?', '.', '!').removePrefix("lütfen ").replace(Regex("""\s+"""), " "))
        private val fontPage = Regex("""(?:yazı(?: tipi)? boyutu|yazı tipi|metin boyutu) ayarlarını (?:aç|göster)""")

        private val fontPageFolded = Regex(LocalSpelling.foldLetters(fontPage.pattern))
        private val fontPageEnglish = Regex("""(?:please )?(?:open|show(?: me)?) (?:the )?(?:font|text) size settings""")
        private val increase = "(?:artır|arttır|yükselt|büyüt)"
        private val screenshot = Regex("""(?:ekran görüntüsü(?:nü)?|ekran resmi(?:ni)?|screenshot) (?:al|çek|kaydet)""")
            private val plainScreenCapture = Regex("""(?:ekranın|ekranın üzerindekinin) (?:bir )?(?:resmini|fotoğrafını|görüntüsünü) (?:çek|çeker misin|çekebilir misin|alır mısın)""")
        private val zoom = Regex("""(?:chrome'?da|tarayıcıda) (?:bu )?(?:sayfadaki (?:yazıyı|yazıları|metni)|sayfayı|yazıları) (?:büyüt|yakınlaştır)""")
        private val keyboard = Regex("""(?:klavye(?:deki)? (?:harflerini|harfleri|yazılarını|yazıları|yazı boyutunu)|klavyenin yazı boyutunu) $increase""")
        private val recentPhoto = Regex("""(?:son çektiğim|en son çektiğim|çektiğim son) fotoğrafı (?:paylaşmadan )?(?:göster|aç)""")

        fun parse(text: String): LocalAction? {
            val goal = text.lowercase(tr).replace('’', '\'').trimEnd('?', '.', '!').removePrefix("lütfen ")
            DeviceControlIntent.resolve(goal)?.let { return it }
            return when {
                goal in setOf("pil ayarlarını aç","batarya ayarlarını aç","pil ayarlarını bul") -> BATTERY_MENU
                goal in setOf("bildirim ayarlarını aç","bildirimleri nereden ayarlarım","bildirim ayarlarını bul") -> NOTIFICATIONS_MENU
                screenshot.matches(goal) || plainScreenCapture.matches(goal) -> SCREENSHOT
                zoom.matches(goal) -> PAGE_ZOOM
                keyboard.matches(goal) -> KEYBOARD_UP
                recentPhoto.matches(goal) -> RECENT_PHOTO
                ring.matches(goal) -> RING_UP
                fontPageFolded.matches(LocalSpelling.fold(goal)) || fontPageEnglish.matches(goal.replace(Regex("\\s+"), " ")) -> FONT_OPEN
                font.matches(goal) -> FONT_UP
                calls.matches(goal) -> WHATSAPP_VIDEO
                appointment.matches(goal) || goal == "mhrs'den nasıl randevu alırım" -> MHRS
                results.matches(goal) || goal == "tahlillerimi göster" -> LAB_RESULTS
                else -> null
            }
        }
    }

    suspend fun run(service: AgentAccessibilityService, executor: AndroidToolExecutor, ensureActive: () -> Unit): String =
        when (this) {
            BATTERY_MENU -> throw MenuUnavailable("battery", "Zerage will look up the battery settings menu.")
            NOTIFICATIONS_MENU -> throw MenuUnavailable("notifications","Zerage will look up the notification settings menu.")
            BRIGHTNESS_UP, BRIGHTNESS_MAX, BRIGHTNESS_MIN -> BrightnessTask.raise(service, executor, ensureActive, maximum = this == BRIGHTNESS_MAX, minimum = this == BRIGHTNESS_MIN)
            SCREENSHOT -> LocalScreenshot.capture(service, ensureActive)
            PAGE_ZOOM -> ChromeZoom.enlarge(service, executor, ensureActive)
            KEYBOARD_UP -> KeyboardSizeTask.raise(service, executor, ensureActive)
            RECENT_PHOTO -> CameraReview.open(service, executor, ensureActive)
            MEDIA_UP, MEDIA_DOWN, MEDIA_MAX -> RingVolume.raise(service, ensureActive, media = true, maximum = this == MEDIA_MAX, lower = this == MEDIA_DOWN)
            RING_UP, RING_MAX -> try {
                RingVolume.raise(service, ensureActive, maximum = this == RING_MAX)
            } catch (stop: TaskFailure) {
                if (stop.result != TaskResult.HUMAN_INTERVENTION_REQUIRED) throw stop
                ensureActive()
                AgentController.local("sound", executor, service, allowReuse = false)
                throw TaskFailure(stop.result, "Sound settings opened. ${stop.message}")
            }
            FONT_OPEN, FONT_UP -> FontSizeTask.run(service, executor, this == FONT_UP, ensureActive)
            WHATSAPP_VIDEO -> WhatsAppCalls.open(service, executor, ensureActive)
            MHRS, LAB_RESULTS -> openPortal(service, ensureActive)
        }

    private val portal: String get() = when (this) {
        MHRS -> "https://mhrs.gov.tr/vatandas/"
        LAB_RESULTS -> "https://enabiz.gov.tr/"
        else -> error("Not a portal")
    }

    // Match the browser's own address bar, ignoring login fragments but never trusting page text.
    internal fun atPortal(address: String): Boolean {
        val expected = URI(portal)
        val current = runCatching { URI(if ("://" in address) address else "https://$address") }.getOrNull() ?: return false
        return current.scheme == "https" && current.rawUserInfo == null && current.port == -1 &&
            current.host?.removePrefix("www.") == expected.host &&
            (this != MHRS || current.path == "/vatandas" || current.path.startsWith("/vatandas/"))
    }

    private suspend fun openPortal(service: AgentAccessibilityService, ensureActive: () -> Unit): Nothing {
        val label = if (this == MHRS) "MHRS" else "e-Nabız"
        ensureActive()
        check(service.agentInForeground()) { "Return to Zerage first." }
        if (!service.approval.confirm("Open $label in Chrome?\n$portal\nYou will sign in and handle personal details yourself.")) {
            throw ActionDeclined()
        }
        currentCoroutineContext().ensureActive()
        ensureActive()
        check(service.agentInForeground()) { "The screen changed during approval." }
        try {
            service.startActivity(Intent(Intent.ACTION_VIEW, portal.toUri()).setPackage(ChromeTask.PACKAGE)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: android.content.ActivityNotFoundException) {
            error("Chrome is unavailable or disabled.")
        }
        val reached = withTimeoutOrNull(10000) {
            while (true) {
                delay(250)
                ensureActive()
                if (service.foregroundPackage() != ChromeTask.PACKAGE) continue
                val field = service.rootInActiveWindow?.findAccessibilityNodeInfosByViewId("com.android.chrome:id/url_bar")
                    ?.singleOrNull { it.packageName == ChromeTask.PACKAGE && it.isVisibleToUser && !it.isFocused && !it.isPassword }
                if (field != null && atPortal(field.text?.toString().orEmpty())) break
            }
            true
        }
        check(reached == true) { "Could not verify the $label address in Chrome." }
        throw TaskFailure(TaskResult.HUMAN_INTERVENTION_REQUIRED, if (this == MHRS)
            "The MHRS appointments page is open in Chrome. Sign in and choose an appointment. No appointment was booked."
            else "e-Nabız is open in Chrome. You control access to your records. Zerage did not read any test results.")
    }
}
