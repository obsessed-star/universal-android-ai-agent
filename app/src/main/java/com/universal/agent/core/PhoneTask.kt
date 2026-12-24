package com.universal.agent.core

import android.app.AlarmManager
import android.app.NotificationManager
import android.os.PowerManager
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.Intent
import android.content.pm.PackageManager
import android.location.LocationManager
import android.provider.Settings
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.provider.AlarmClock
import android.provider.MediaStore
import android.text.format.DateFormat

import com.universal.agent.control.AgentAccessibilityService
import com.universal.agent.tools.AndroidToolExecutor
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.util.Locale

/** Only explicit launches and read-only device facts. No app content is collected. */
internal object PhoneTask {
    enum class Action { APP_INVENTORY, HOME, WIFI_STATUS, WIFI_LINK, BLUETOOTH_STATUS, AIRPLANE_STATUS, LOCATION_STATUS, INTERNET_STATUS, ACTIVE_CONNECTION, METERED_NETWORK, MOBILE_DATA_STATUS, BATTERY_LEVEL, BATTERY_TEMPERATURE, CHARGE_STATUS, POWER_SOURCE_STATUS, POWER_SAVER_STATUS, DND_STATUS, CLOCK_TIME, CLOCK_FORMAT, CLOCK_FORMAT_12, CLOCK_FORMAT_24, CALENDAR_DATE, CLOCK_ZONE, AUTO_CLOCK_STATUS, AUTO_ZONE_STATUS, MEDIA_VOLUME_STATUS, MEDIA_MUTE_STATUS, RING_VOLUME_STATUS, RINGER_MODE_STATUS, BRIGHTNESS_LEVEL_STATUS, AUTO_BRIGHTNESS_STATUS, SCREEN_TIMEOUT_STATUS, AUTO_ROTATE_STATUS, SCREEN_ORIENTATION, SCREEN_IS_LANDSCAPE, SCREEN_IS_PORTRAIT, FONT_SCALE_STATUS, DISPLAY_SCALE_STATUS, NIGHT_THEME_STATUS, STORAGE_FREE, STORAGE_TOTAL, STORAGE_SUMMARY, STORAGE_FREE_PERCENT, NEXT_ALARM_STATUS, DEVICE_BRAND, DEVICE_MODEL, ANDROID_RELEASE, ANDROID_PATCH_LEVEL, CAMERA, ALARMS, PHOTOS, CONTACTS }

    private val tr = Locale.forLanguageTag("tr")
    private val spaces = Regex("\\s+")
    private val prefixedPoliteness = Regex("""^(?:lütfen|lutfen) *, *""")
    private val suffixedPoliteness = Regex(""" *, *(?:lütfen|lutfen)$""")
    private val permissionControllers = setOf(
        "com.android.permissioncontroller", "com.google.android.permissioncontroller",
        "com.android.packageinstaller", "com.google.android.packageinstaller"
    )
    internal fun permissionPromptVisible(packages: Iterable<String?>): Boolean =
        packages.any { it in permissionControllers }
    private val wifi = Regex("""(?:w[iı][ ‑-]?f[iı]|kablosuz ağ) (?:açık mı|kapalı mı|durumu(?:nu göster)?)""")
    private val storage = Regex("""(?:(?:telefonumda|telefonda|cihazda) )?(?:ne kadar boş (?:yer|alan) (?:var|kaldı)|boş (?:alan|yer) ne kadar|(?:boş (?:alanı|yeri)|kalan depolama alanını) göster)""")
    private val launch = Regex("""(alarm listesi(?:ni)?|alarmlar(?:ımı|ı)?|kamera(?:yı)?|fotoğraflar(?:ımı|ı)?|galeri(?:yi)?|kişiler(?:imi|i)?|rehber(?:imi|i)?) (?:aç|göster|açar mısın)""")

    private val appSwitch = Regex("""(kameraya|galeriye|foto[ğg]raflara) (?:ge[çc]|git|gir|ge[çc]er misin|gider misin)""")

    private val cameraGalleryOpen = Regex("""(kamerayi|galeriyi) ac""")

    // Combine a named read-only fact with the user's question, not one list of full phrases.
    // "Connected to a network" is not equivalent to "Wi-Fi is switched on."
    private val answer = "(?:söyle(?:r misin|yebilir misin)?|bildir(?:ir misin)?|göster(?:ir misin)?)"
    private val namedWifi = "(?:w[iı][ ‑-]?f[iı]|kablosuz (?:ağ|bağlantı))"
    private val wifiQuestion = Regex("""$namedWifi (?:açık olup olmadığını|kapalı olup olmadığını) (?:bana )?$answer""")
    private val wifiStatus = Regex("""${namedWifi}(?:nın|ın|'nın|'ın)? durumunu (?:bana )?$answer""")
    private val wifiLink = Regex("""(?:(?:telefon|telefonum) )?(?:w[iı][ ‑-]?f[iı]'?(?:ye|ya)|(?:bir )?kablosuz ağa|kablosuz internete) (?:bağlı mı(?:yım|yız)?|bağlı olup olmadığını (?:bana )?$answer)""")
    private val bluetooth = Regex("""(?:(?:telefonun|telefonumun|telefonda) )?(?:bluetooth(?:'u|'un)?|mavi diş(?:in)?) (?:açık mı|kapalı mı|(?:açık|kapalı) olup olmadığını (?:bana )?$answer|durumunu (?:bana )?$answer)""")
    private val switchQuestion = "(?:açık mı|kapalı mı|etkin mi|durumunu (?:bana )?$answer|(?:açık|kapalı) olup olmadığını (?:bana )?$answer)"
    private val airplane = Regex("""(?:(?:telefon|telefonum|telefonda|cihaz) )?(?:uçak modu $switchQuestion|uçak modunda mı(?:yım)?)""")
    private val location = Regex("""(?:(?:telefonun|telefonumun|telefonda) )?(?:konum(?: servisi| hizmetleri)?|konum ayarı) $switchQuestion""")
    private val internet = Regex("""(?:(?:telefonumda|telefonda) )?(?:internet (?:var mı|çalışıyor mu|bağlantısı var mı)|internete bağlı mı(?:yım|yız)?|internet bağlantısının durumunu (?:bana )?$answer)""")
    private val wifiOrMobile = "(?:$namedWifi m[ıi] (?:mobil|hücresel) veri mi|(?:mobil|hücresel) veri mi $namedWifi m[ıi])"
    private val activeConnection = Regex("""(?:(?:telefon|telefonum|cihaz) (?:şu an )?hangi bağlantıyı kullanıyor|(?:internet|bağlantı) (?:hangi ağdan|nereden) geliyor|(?:internet )?$wifiOrMobile|(?:etkin|aktif) (?:ağ|internet) bağlantısı (?:ne|nedir|hangisi))""")
    private val meteredNetwork = Regex("""(?:(?:internet|ag|baglanti)(?: baglantisi)? kotali mi|(?:bu )?baglanti(?:yi)? android kotali (?:mi sayiyor|goruyor mu))""")
    private val mobileData = Regex("""(?:(?:telefonun|telefonumun|telefonda|telefonumda) )?(?:(?:mobil|hücresel) veri(?:si| ayarı)?|mobil internet) $switchQuestion""")
    private val batteryLevel = Regex("""(?:(?:telefonun|telefonumun|cihazın) )?(?:pil(?:in)? (?:seviyesi(?:ni)?|yüzdesi(?:ni)?|durumu(?:nu)?)|(?:şarj|pil)(?:ım|ı|im)?) (?:(?:yüzde|ne kadar) kaç|yüzde kaç|ne kadar(?: kaldı)?|kaç|(?:bana )?$answer)""")
    private val batteryTemperature = Regex("""(?:(?:telefonun|telefonumun|cihazın|cihazımın) )?(?:pil|batarya)(?:nın|nin)? (?:kaç derece|sıcaklığı (?:kaç(?: derece)?|ne(?: kadar)?|nedir)|sıcaklığını (?:bana )?$answer)""")
    private val charging = Regex("""(?:(?:telefon|telefonum|cihaz) )?(?:şarj oluyor mu|şarjda mı|şarj olmaya devam ediyor mu)""")
    private val powerSource = Regex("""(?:(?:telefon|telefonum|cihaz|cihazım) )?(?:şarja (?:takılı|bağlı) mı(?:yım)?|güç kaynağına bağlı mı|dışarıdan güç alıyor mu|gücünü nereden alıyor|güç kaynağı (?:ne|nedir|hangisi)|güç kaynağını (?:bana )?$answer)""")
    private val saver = Regex("""(?:(?:telefonun|telefonumun|telefonda) )?(?:(?:pil|güç|enerji) tasarrufu(?: modu)?|düşük güç modu) (?:açık mı|kapalı mı|etkin mi|durumunu (?:bana )?$answer)""")
    private val dnd = Regex("""(?:(?:telefonun|telefonumun|telefonda) )?rahatsız etme(?:yin)?(?: modu)? (?:açık mı|kapalı mı|etkin mi|durumunu (?:bana )?$answer)""")
    private val deviceModel = Regex("""(?:(?:telefonun|telefonumun|cihazın|cihazımın) model(?:i (?:ne|nedir|hangisi)|ini (?:bana )?$answer)|(?:bu telefon|telefonum) hangi model)""")
    private val androidRelease = Regex("""(?:(?:(?:telefonun|telefonumun|cihazın) )?android sürüm(?:ü (?:kaç|ne|nedir|hangisi)|ünü (?:bana )?$answer)|(?:bende|telefonda|telefonumda) hangi android sürümü var)""")
    private val patchLevel = Regex("""(?:(?:android )?güvenlik yaması(?:nın)? (?:tarihi (?:ne|nedir)|hangi tarih(?:te)?|tarihini (?:bana )?$answer))""")
    private val clockTime = Regex("""(?:(?:şu an|şimdi|telefonda|telefonun) )?(?:saat(?:i)? (?:kaç|(?:bana )?$answer)|telefon saati kaç|yerel saat kaç)""")
    private val clockFormat = Regex("""(?:telefonun |telefonumun )?saat (?:biçimi|formatı|gösterimi) (?:ne|nedir|hangisi)""")
    private val clockFormatTarget = "(?:saat(?:lik)? (?:(?:saat )?(?:biçimi|formatı) açık mı|biçiminde mi|formatında mı|düzende mi|gösterimde mi)|saatlik mi)"
    private val clockFormat12 = Regex("""(?:(?:telefon|telefonum|cihaz|saat) )?(?:12|on iki) $clockFormatTarget""")
    private val clockFormat24 = Regex("""(?:(?:telefon|telefonum|cihaz|saat) )?(?:24|yirmi dört) $clockFormatTarget""")
    private val calendarDate = Regex("""(?:bugün (?:ayın kaçı|günlerden ne|hangi gün|tarih ne|tarihin kaçı)|(?:bugünün |telefonun )?tarihi (?:ne|kaç|(?:bana )?$answer))""")
    private val clockZone = Regex("""(?:telefon(?:um)? hangi saat diliminde|(?:telefonun |telefonumun |yerel )?saat dilimi (?:ne|nedir|hangisi)|saat dilimini (?:bana )?$answer)""")
    private val autoClock = Regex("""(?:(?:otomatik tarih ve saat|otomatik saat(?: ayarı)?) $switchQuestion|(?:telefonun |telefon )?(?:saati|saat|tarih ve saat) (?:otomatik mi|kendi kendine ayarlanıyor mu))""")
    private val autoZone = Regex("""(?:(?:otomatik saat dilimi(?: ayarı)?) $switchQuestion|(?:telefonun )?saat dilimi (?:otomatik mi|kendi kendine ayarlanıyor mu))""")
    private val volumeQuestion = "(?:kaç(?:ta)?|ne kadar|seviyesi kaç|seviyesini (?:bana )?$answer)"
    private val mediaVolumeStatus = Regex("""(?:(?:telefonun|telefonumun) )?(?:medya|müzik|video) sesi $volumeQuestion""")
    private val mediaMuteStatus = Regex("""(?:(?:telefonun|telefonumun) )?(?:medya(?: sesi)?|(?:müzik|müziğin|video|videonun) sesi) (?:açık mı|kapalı mı|sessizde mi|sessize alınmış mı)""")
    private val ringVolumeStatus = Regex("""(?:(?:telefonun|telefonumun) )?(?:zil|arama zili) sesi $volumeQuestion""")
    private val ringerModeStatus = Regex("""(?:(?:(?:telefon|telefonum|cihaz) )?(?:sessizde mi|titreşimde mi)|(?:(?:telefon(?:un)?|telefonum(?:un)?|cihaz(?:ın)?) )?(?:zil modu (?:ne|nedir)|zil modunu (?:bana )?$answer))""")
    private val brightnessLevelStatus = Regex("""(?:ekran(?:ın)? )?(?:parlaklık|parlaklığı|parlaklığının) (?:kaç(?:ta)?|ne kadar|seviyesi kaç|yüzde kaç|seviyesini (?:bana )?$answer)|ekran ne kadar parlak""")
    private val autoBrightnessStatus = Regex("""(?:otomatik|uyarlanabilir|adaptif) parlaklık (?:açık mı|kapalı mı|etkin mi|durumunu (?:bana )?$answer)""")
    private val storageTotal = Regex("""(?:(?:telefonun|telefonumun|cihazın|dahili) )?(?:depolama kapasitesi|hafızası|depolaması|toplam depolama(?: alanı)?|toplam kapasitesi) (?:toplam )?(?:kaç(?: gb)?|ne kadar|nedir)|(?:toplam depolama kapasitesini|telefonun depolama kapasitesini) (?:bana )?$answer""")
    private val storageSummary = Regex("""(?:(?:dahili|telefonun|telefonumdaki) )?depolama durumunu (?:bana )?$answer|(?:dahili depolamada )?toplam ve boş alanı (?:bana )?$answer""")
    private val storagePercent = Regex("""(?:(?:dahili |telefonun |telefonumun |cihazın )?(?:depolama(?:nın|sının)?|hafıza(?:nın|sının)?) yüzde (?:kaçı|kaç) boş|(?:telefonda |telefonumda |dahili depolamada )yüzde kaç boş alan var|(?:dahili )?boş alan oranı (?:kaç|ne kadar|nedir))""")
    private val screenTimeout = Regex("""(?:(?:telefonun |telefon |telefonumun )?ekran(?:ı)? (?:kaç saniyede|kaç dakikada|ne kadar sürede|ne zaman|ne kadar(?: süre)? sonra) kapanıyor|ekran (?:kapanma süresi|zaman aşımı) (?:ne kadar|kaç saniye|kaç dakika|kaç)|ekran (?:kapanma süresini|zaman aşımını) (?:bana )?$answer)""")
    private val screenSubject = "(?:(?:telefonun|telefonumun|cihazın) )?ekran(?:ı)?"
    private val rightNow = "(?:(?:şu an|şu anda|şimdi) )?"
    private val orientation = Regex("""(?:$rightNow$screenSubject $rightNow(?:hangi yönde|yatay mı dikey mi|dikey mi yatay mı)|ekran yönü (?:ne|nedir))""")
    private val landscape = Regex("""$rightNow$screenSubject ${rightNow}yatay mı""")
    private val portrait = Regex("""$rightNow$screenSubject ${rightNow}dikey mi""")
    private val autoRotate = Regex("""(?:(?:ekranın |ekran )?otomatik (?:döndürme|dönme)(?: modu)? (?:açık mı|kapalı mı|etkin mi|durumunu (?:bana )?$answer)|ekran kendi kendine dönüyor mu|telefonu (?:(?:yana?|yatay) )?(?:çevirince|döndürünce) ekran da dönüyor mu)""")
    private val fontScale = Regex("""(?:(?:telefonun|telefonumun|sistem) )?(?:yazı|metin) boyutu(?: ayarı)? (?:ne kadar|kaç(?:ta)?|yüzde kaç|seviyesi kaç|durumunu (?:bana )?$answer)""")
    private val displayScale = Regex("""(?:(?:telefonun|telefonumun|sistem) )?ekran (?:boyutu ayarı|ölçeği|ölçek ayarı|ölçekleme ayarı) (?:ne|nedir|ne kadar|kaç(?:ta)?|yüzde kaç|durumunu (?:bana )?$answer)""")
    private val nightTheme = Regex("""(?:(?:telefonun|telefonumun|telefonda) )?(?:koyu tema|karanlık mod) $switchQuestion|(?:telefon|telefonum|ekran) (?:koyu temada|karanlık modda) mı""")
    private val storagePlace = "(?:dahili depolamada|telefonumun hafızasında|telefonun hafızasında|telefonumda|telefonda|cihazda|telefonumdaki|telefondaki|cihazdaki) "
    private val storageQuestion = Regex("""(?:$storagePlace)?(?:ne kadar boş (?:yer|alan) (?:var|kaldı)(?: (?:bana )?$answer)?|ne kadar boş (?:yer|alan) (?:kaldığını|olduğunu) (?:bana )?$answer|boş (?:alanı|yeri) (?:bana )?$answer)""")
    private val nextAlarm = Regex("""(?:(?:telefonumda |telefonda )?(?:kurulu|etkin|açık) alarm var mı|(?:bir )?(?:sonraki|sıradaki|en yakın) alarm(?:ım|ın|ı)? (?:kaçta|saat kaçta|ne zaman|saatini (?:bana )?$answer))""")
    private val alarmQuestion = Regex("""(?:(?:saat (?:uygulamasında|uygulamasından|uygulamasındaki) )?(?:kurulu )?(?:alarmları(?:mı)?|alarm (?:listesini|sekmesini|ekranını)) (?:bir )?(?:göster(?:ir misin)?|aç(?:ar mısın|abilir misin)?)|alarm (?:sekmesine|ekranına) (?:git|gider misin|geç|geçer misin))""")

    private val foldedPatterns = listOf(wifi, storage, launch, appSwitch, wifiQuestion, wifiStatus, wifiLink,
        bluetooth, airplane, location, internet, activeConnection, meteredNetwork, mobileData, batteryLevel, batteryTemperature, charging, powerSource, saver, dnd, deviceModel, androidRelease, patchLevel, clockTime, clockFormat, clockFormat12, clockFormat24, calendarDate, clockZone, autoClock, autoZone, mediaVolumeStatus, mediaMuteStatus, ringVolumeStatus, ringerModeStatus, brightnessLevelStatus, autoBrightnessStatus, screenTimeout, autoRotate, orientation, landscape, portrait, fontScale, displayScale, nightTheme, storageQuestion, storageTotal, storageSummary, storagePercent, nextAlarm, alarmQuestion)
        .associateWith { Regex(LocalSpelling.foldLetters(it.pattern)) }
    private val homeCommands = setOf("ana ekrana dön", "ana ekrana git", "ana ekranı aç", "go home")
    private val homeRequest = Regex("""(?:beni )?(?:ana ekrana|başlangıç ekranına) (?:geri )?(?:götür|götürür müsün|dön|döner misin)""")
    private val foldedHomeRequest = Regex(LocalSpelling.foldLetters(homeRequest.pattern))
    private val foldedHomeCommands = homeCommands.map(LocalSpelling::fold).toSet()
    private val tolerated = setOf(Action.APP_INVENTORY, Action.HOME, Action.WIFI_STATUS, Action.WIFI_LINK, Action.BLUETOOTH_STATUS, Action.AIRPLANE_STATUS, Action.LOCATION_STATUS,
        Action.INTERNET_STATUS, Action.ACTIVE_CONNECTION, Action.METERED_NETWORK, Action.MOBILE_DATA_STATUS, Action.BATTERY_LEVEL, Action.BATTERY_TEMPERATURE, Action.CHARGE_STATUS, Action.POWER_SOURCE_STATUS, Action.POWER_SAVER_STATUS,
        Action.DND_STATUS, Action.DEVICE_BRAND, Action.DEVICE_MODEL, Action.ANDROID_RELEASE, Action.ANDROID_PATCH_LEVEL, Action.CLOCK_TIME, Action.CLOCK_FORMAT, Action.CLOCK_FORMAT_12, Action.CLOCK_FORMAT_24, Action.CALENDAR_DATE, Action.CLOCK_ZONE, Action.AUTO_CLOCK_STATUS, Action.AUTO_ZONE_STATUS, Action.MEDIA_VOLUME_STATUS, Action.MEDIA_MUTE_STATUS,
        Action.RING_VOLUME_STATUS, Action.RINGER_MODE_STATUS, Action.BRIGHTNESS_LEVEL_STATUS, Action.AUTO_BRIGHTNESS_STATUS,
        Action.SCREEN_TIMEOUT_STATUS, Action.AUTO_ROTATE_STATUS, Action.SCREEN_ORIENTATION, Action.SCREEN_IS_LANDSCAPE, Action.SCREEN_IS_PORTRAIT, Action.FONT_SCALE_STATUS, Action.DISPLAY_SCALE_STATUS, Action.NIGHT_THEME_STATUS, Action.STORAGE_FREE, Action.STORAGE_TOTAL,
        Action.STORAGE_SUMMARY, Action.STORAGE_FREE_PERCENT, Action.NEXT_ALARM_STATUS, Action.ALARMS)

    internal fun airplaneStatus(state: Int): String? = when (state) {
        0 -> "Airplane mode is off"
        1 -> "Airplane mode is on"
        else -> null
    }

    internal fun isSafeListAction(action: Action): Boolean = action in tolerated

    fun parse(command: String): Action? = parseInternal(command, false)

    fun spellingFallback(command: String): Action? =
        parseInternal(command, true)?.takeIf { it in tolerated }

    private fun parseInternal(command: String, tolerant: Boolean): Action? {
        val raw = command.trim().trimEnd('.', '!', '?').lowercase(tr)
            .replace('’', '\'').replace(spaces, " ").trim().replace(prefixedPoliteness, "")
            .replace(suffixedPoliteness, "").trimEnd('.', '!', '?', ' ').removePrefix("lütfen ").removePrefix("bana ")
            .removeSuffix(" lütfen")
        val text = if (tolerant) LocalSpelling.fold(raw).removePrefix("lutfen ").removeSuffix(" lutfen") else raw
        fun grammar(pattern: Regex) = if (tolerant) foldedPatterns.getValue(pattern) else pattern
        EverydayReadQuestions.parse(raw)?.let { return it }
        if (text in (if (tolerant) foldedHomeCommands else homeCommands) ||
            (if (tolerant) foldedHomeRequest else homeRequest).matches(text)) return Action.HOME
        if (grammar(wifi).matches(text) || grammar(wifiQuestion).matches(text) || grammar(wifiStatus).matches(text)) return Action.WIFI_STATUS
        if (grammar(wifiLink).matches(text)) return Action.WIFI_LINK
        if (grammar(bluetooth).matches(text)) return Action.BLUETOOTH_STATUS
        if (grammar(airplane).matches(text)) return Action.AIRPLANE_STATUS
        if (grammar(location).matches(text)) return Action.LOCATION_STATUS
        if (grammar(internet).matches(text)) return Action.INTERNET_STATUS
        if (grammar(activeConnection).matches(text)) return Action.ACTIVE_CONNECTION
        if (grammar(meteredNetwork).matches(text)) return Action.METERED_NETWORK
        if (grammar(mobileData).matches(text)) return Action.MOBILE_DATA_STATUS
        if (grammar(batteryLevel).matches(text)) return Action.BATTERY_LEVEL
        if (grammar(batteryTemperature).matches(text)) return Action.BATTERY_TEMPERATURE
        if (grammar(charging).matches(text)) return Action.CHARGE_STATUS
        if (grammar(powerSource).matches(text)) return Action.POWER_SOURCE_STATUS
        if (grammar(saver).matches(text)) return Action.POWER_SAVER_STATUS
        if (grammar(dnd).matches(text)) return Action.DND_STATUS
        if (grammar(deviceModel).matches(text)) return Action.DEVICE_MODEL
        if (grammar(androidRelease).matches(text)) return Action.ANDROID_RELEASE
        if (grammar(patchLevel).matches(text)) return Action.ANDROID_PATCH_LEVEL
        if (grammar(clockTime).matches(text)) return Action.CLOCK_TIME
        if (grammar(clockFormat).matches(text)) return Action.CLOCK_FORMAT
        if (grammar(clockFormat12).matches(text)) return Action.CLOCK_FORMAT_12
        if (grammar(clockFormat24).matches(text)) return Action.CLOCK_FORMAT_24
        if (grammar(calendarDate).matches(text)) return Action.CALENDAR_DATE
        if (grammar(clockZone).matches(text)) return Action.CLOCK_ZONE
        if (grammar(autoClock).matches(text)) return Action.AUTO_CLOCK_STATUS
        if (grammar(autoZone).matches(text)) return Action.AUTO_ZONE_STATUS
        if (grammar(mediaVolumeStatus).matches(text)) return Action.MEDIA_VOLUME_STATUS
        if (grammar(mediaMuteStatus).matches(text)) return Action.MEDIA_MUTE_STATUS
        if (grammar(ringVolumeStatus).matches(text)) return Action.RING_VOLUME_STATUS
        if (grammar(ringerModeStatus).matches(text)) return Action.RINGER_MODE_STATUS
        if (grammar(brightnessLevelStatus).matches(text)) return Action.BRIGHTNESS_LEVEL_STATUS
        if (grammar(autoBrightnessStatus).matches(text)) return Action.AUTO_BRIGHTNESS_STATUS
        if (grammar(screenTimeout).matches(text)) return Action.SCREEN_TIMEOUT_STATUS
        if (grammar(autoRotate).matches(text)) return Action.AUTO_ROTATE_STATUS
        if (grammar(orientation).matches(text)) return Action.SCREEN_ORIENTATION
        if (grammar(landscape).matches(text)) return Action.SCREEN_IS_LANDSCAPE
        if (grammar(portrait).matches(text)) return Action.SCREEN_IS_PORTRAIT
        if (grammar(fontScale).matches(text)) return Action.FONT_SCALE_STATUS
        if (grammar(displayScale).matches(text)) return Action.DISPLAY_SCALE_STATUS
        if (grammar(nightTheme).matches(text)) return Action.NIGHT_THEME_STATUS
        if (grammar(storage).matches(text) || grammar(storageQuestion).matches(text)) return Action.STORAGE_FREE
        if (grammar(storageTotal).matches(text)) return Action.STORAGE_TOTAL
        if (grammar(storagePercent).matches(text)) return Action.STORAGE_FREE_PERCENT
        if (grammar(storageSummary).matches(text)) return Action.STORAGE_SUMMARY
        if (grammar(nextAlarm).matches(text)) return Action.NEXT_ALARM_STATUS
        if (grammar(alarmQuestion).matches(text)) return Action.ALARMS
        val app = (grammar(launch).matchEntire(text) ?: grammar(appSwitch).matchEntire(text)
            ?: cameraGalleryOpen.matchEntire(text))
            ?.groupValues?.get(1) ?: return null
        return when {
            app.startsWith("alarm") -> Action.ALARMS
            app.startsWith("kamera") -> Action.CAMERA
            app.startsWith("foto") || app.startsWith("galeri") -> Action.PHOTOS
            app.startsWith("kişi") || app.startsWith("rehber") -> Action.CONTACTS
            else -> null
        }
    }

    // Snapshot only transport/capability flags. No network names or addresses; never start a network request.
    @Suppress("DEPRECATION")
    private fun wifiPresent(connectivity: ConnectivityManager): Boolean =
        connectivity.allNetworks.any { network ->
            val capabilities = connectivity.getNetworkCapabilities(network) ?: return@any false
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) &&
                !capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
        }

    internal fun bluetoothStatus(state: Int): String? = when (state) {
        BluetoothAdapter.STATE_ON -> "Bluetooth is on"
        BluetoothAdapter.STATE_OFF -> "Bluetooth is off"
        BluetoothAdapter.STATE_TURNING_ON -> "Bluetooth is turning on"
        BluetoothAdapter.STATE_TURNING_OFF -> "Bluetooth is turning off"
        else -> null
    }

    internal fun dndStatus(filter: Int): String? = when (filter) {
        NotificationManager.INTERRUPTION_FILTER_ALL -> "Do Not Disturb is off"
        NotificationManager.INTERRUPTION_FILTER_PRIORITY -> "Do Not Disturb is on (priority notifications only)"
        NotificationManager.INTERRUPTION_FILTER_ALARMS -> "Do Not Disturb is on (alarms only)"
        NotificationManager.INTERRUPTION_FILTER_NONE -> "Do Not Disturb is on (no interruptions)"
        else -> null
    }

    private fun resolve(pm: PackageManager, action: Action): String {
        val intent = when (action) {
            Action.HOME -> Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            Action.CAMERA -> Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)
            Action.ALARMS -> Intent(AlarmClock.ACTION_SHOW_ALARMS)
            Action.CONTACTS -> Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_CONTACTS)
            Action.PHOTOS -> Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_GALLERY)
            else -> error("This task does not open an app.")
        }
        // Resolve only the requested role. Never select a similarly named app.
        val flags = if (action == Action.HOME) PackageManager.MATCH_DEFAULT_ONLY else PackageManager.MATCH_SYSTEM_ONLY
        val resolved = pm.resolveActivity(intent, flags)?.activityInfo
        check(resolved != null && resolved.exported && resolved.packageName != "android") {
            if (action == Action.ALARMS) throw TaskFailure(TaskResult.HUMAN_INTERVENTION_REQUIRED,
                "No Clock app can open the alarm list. No alarms were changed.")
            "No compatible app was found, or there are multiple options."
        }
        return resolved.packageName
    }

    suspend fun run(action: Action, executor: AndroidToolExecutor, service: AgentAccessibilityService): String {
        currentCoroutineContext().ensureActive()
        check(service.unlocked()) { "Your phone is locked." }
        if (action == Action.APP_INVENTORY) {
            val pm = service.packageManager
            val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val packages = pm.queryIntentActivities(launcher,0).map { it.activityInfo.packageName }.distinct()
            check(packages.isNotEmpty()) { "No application inventory available" }
            val visible = pm.getInstalledApplications(0).map { it.packageName }.distinct()
            return "${packages.size} installed apps with launcher icons, ${visible.size} packages visible to Zerage. " +
                "Android visibility restrictions apply. Neither is a count of all system packages."
        }
        if (action == Action.WIFI_STATUS) {
            val wifiManager = service.applicationContext.getSystemService(WifiManager::class.java)
            return when (wifiManager?.wifiState) {
                WifiManager.WIFI_STATE_ENABLED -> "Wi-Fi is on"
                WifiManager.WIFI_STATE_DISABLED -> "Wi-Fi is off"
                WifiManager.WIFI_STATE_ENABLING -> "Wi-Fi is turning on"
                WifiManager.WIFI_STATE_DISABLING -> "Wi-Fi is turning off"
                else -> error("Could not read Wi-Fi status.")
            }
        }
        if (action == Action.BLUETOOTH_STATUS) {
            // Radio state only. Do not request Nearby Devices access, scan, pair or enumerate devices.
            val adapter = service.getSystemService(BluetoothManager::class.java)?.adapter
                ?: throw TaskFailure(TaskResult.HUMAN_INTERVENTION_REQUIRED, "Bluetooth is unavailable on this device.")
            val state = try { adapter.state } catch (_: SecurityException) {
                throw TaskFailure(TaskResult.HUMAN_INTERVENTION_REQUIRED,
                    "Android blocked access to Bluetooth status. Check Bluetooth settings.")
            }
            return bluetoothStatus(state) ?: throw TaskFailure(TaskResult.HUMAN_INTERVENTION_REQUIRED,
                "Could not verify Bluetooth status.")
        }
        if (action == Action.AIRPLANE_STATUS) {
            val state = try { Settings.Global.getInt(service.contentResolver, Settings.Global.AIRPLANE_MODE_ON, -1) }
            catch (_: SecurityException) { -1 }
            return airplaneStatus(state) ?: throw TaskFailure(TaskResult.HUMAN_INTERVENTION_REQUIRED,
                "Android could not verify airplane mode.")
        }
        if (action == Action.LOCATION_STATUS) {
            // This is only Android's location switch, not a position, GPS fix or permission check.
            val location = service.getSystemService(LocationManager::class.java)
                ?: throw TaskFailure(TaskResult.HUMAN_INTERVENTION_REQUIRED, "Android could not read the location setting.")
            val enabled = try { location.isLocationEnabled } catch (_: SecurityException) {
                throw TaskFailure(TaskResult.HUMAN_INTERVENTION_REQUIRED, "Android blocked access to the location setting.")
            }
            return if (enabled) "Location is on" else "Location is off"
        }
        if (action == Action.MOBILE_DATA_STATUS) return ConnectionStatus.readMobileData(service)
        if (action == Action.METERED_NETWORK) {
            val manager = service.getSystemService(ConnectivityManager::class.java)
                ?: throw TaskFailure(TaskResult.HUMAN_INTERVENTION_REQUIRED, "Android did not report the network.")
            return ConnectionStatus.readMetered(manager)
        }
        if (action in setOf(Action.WIFI_LINK, Action.INTERNET_STATUS, Action.ACTIVE_CONNECTION)) {
            val connectivity = service.getSystemService(ConnectivityManager::class.java)
                ?: error("Could not read Android network status.")
            if (action == Action.WIFI_LINK) {
                return if (wifiPresent(connectivity)) "You are connected to Wi-Fi"
                else "You are not connected to Wi-Fi"
            }
            return ConnectionStatus.read(connectivity, reportRoute = action == Action.ACTIVE_CONNECTION)
        }
        if (action in setOf(Action.DEVICE_BRAND, Action.DEVICE_MODEL, Action.ANDROID_RELEASE, Action.ANDROID_PATCH_LEVEL)) {
            return DeviceAbout.read(action)
        }
        if (action in setOf(Action.CLOCK_TIME, Action.CLOCK_FORMAT, Action.CLOCK_FORMAT_12, Action.CLOCK_FORMAT_24, Action.CALENDAR_DATE, Action.CLOCK_ZONE)) {
            return DeviceClock.read(action, clock24 = DateFormat.is24HourFormat(service))
        }
        if (action == Action.AUTO_CLOCK_STATUS || action == Action.AUTO_ZONE_STATUS) {
            return DeviceClock.readAutomaticPreference(service.contentResolver, action == Action.AUTO_ZONE_STATUS)
        }
        if (action in setOf(Action.MEDIA_VOLUME_STATUS, Action.MEDIA_MUTE_STATUS, Action.RING_VOLUME_STATUS, Action.RINGER_MODE_STATUS)) {
            return AudioStatus.read(service, action)
        }
        if (action == Action.BRIGHTNESS_LEVEL_STATUS || action == Action.AUTO_BRIGHTNESS_STATUS) {
            return DisplayStatus.read(service, action == Action.BRIGHTNESS_LEVEL_STATUS)
        }
        if (action in setOf(Action.SCREEN_TIMEOUT_STATUS, Action.AUTO_ROTATE_STATUS,
                Action.SCREEN_ORIENTATION, Action.SCREEN_IS_LANDSCAPE, Action.SCREEN_IS_PORTRAIT,
                Action.FONT_SCALE_STATUS, Action.DISPLAY_SCALE_STATUS, Action.NIGHT_THEME_STATUS)) {
            return DisplayPreferences.read(service, action)
        }
        if (action == Action.POWER_SAVER_STATUS) {
            val power = service.getSystemService(PowerManager::class.java)
                ?: throw TaskFailure(TaskResult.HUMAN_INTERVENTION_REQUIRED, "Could not read Battery Saver status.")
            return if (power.isPowerSaveMode) "Battery Saver is on" else "Battery Saver is off"
        }
        if (action == Action.DND_STATUS) {
            val notifications = service.getSystemService(NotificationManager::class.java)
            val filter = try { notifications?.currentInterruptionFilter } catch (_: SecurityException) { null }
            return filter?.let(::dndStatus)
                ?: throw TaskFailure(TaskResult.HUMAN_INTERVENTION_REQUIRED, "Could not verify Do Not Disturb status.")
        }
        if (action in setOf(Action.BATTERY_LEVEL, Action.BATTERY_TEMPERATURE, Action.CHARGE_STATUS, Action.POWER_SOURCE_STATUS)) {
            return BatteryStatus.read(service, action)
        }
        if (action in setOf(Action.STORAGE_FREE, Action.STORAGE_TOTAL, Action.STORAGE_SUMMARY, Action.STORAGE_FREE_PERCENT)) {
            return DeviceStorage.read(service, action)
        }
        if (action == Action.NEXT_ALARM_STATUS) {
            val manager = service.getSystemService(AlarmManager::class.java)
                ?: throw TaskFailure(TaskResult.HUMAN_INTERVENTION_REQUIRED, "Android alarm information is unavailable.")
            val next = try { manager.nextAlarmClock?.triggerTime } catch (_: SecurityException) {
                throw TaskFailure(TaskResult.HUMAN_INTERVENTION_REQUIRED, "Android blocked access to alarm information.")
            }
            return DeviceClock.nextAlarm(next, clock24 = DateFormat.is24HourFormat(service))
        }
        val pkg = resolve(service.packageManager, action)
        val authorization = AgentController.accessSession.current.value
        val summary = when (action) {
            Action.HOME -> {
                check(executor.execute("press_home", JSONObject()).optBoolean("ok")) { "Could not return to the home screen." }
                "Home screen opened"
            }
            Action.ALARMS -> {
                try {
                    executor.showAlarms(pkg)
                } catch (_: SecurityException) {
                    error("The Clock app did not allow Zerage to open your alarms.")
                }
                "Alarm list opened"
            }
            else -> {
                val launch = executor.execute("launch_app", JSONObject().put("package", pkg))
                check(launch.optBoolean("ok")) { "Could not open the app." }
                when (action) {
                    Action.CAMERA -> "Camera opened"
                    Action.PHOTOS -> "Photos opened"
                    Action.CONTACTS -> "Contacts opened"
                    else -> error("Unknown app")
                }
            }
        }
        check(withTimeoutOrNull(8_000) {
            var stable = 0
            var switchedAlarmTab = false
            while (stable < 7) {
                check(service.unlocked()) { "Your phone is locked." }
                val current = service.foregroundPackage()
                val activeRoot = service.rootInActiveWindow?.packageName?.toString()
                val visibleRoots = service.windows.asSequence().filter { it.isActive || it.isFocused }
                    .map { it.root?.packageName?.toString() }.toList()
                // Android can report the launching app and the OS dialog through different windows.
                if (permissionPromptVisible(listOf(current, activeRoot) + visibleRoots)) {
                    throw TaskFailure(TaskResult.HUMAN_INTERVENTION_REQUIRED,
                        "Android is asking for permission. Choose whether to allow it. Remaining steps stopped.")
                }
                val destinationVerified = current == pkg && (action != Action.ALARMS ||
                    AlarmDestination.verify(service.rootInActiveWindow, pkg))
                if (!destinationVerified && action == Action.ALARMS && current == AlarmDestination.zte &&
                    pkg == current && !switchedAlarmTab && AgentController.accessSession.current.value == authorization) {
                    val target = AlarmDestination.zteAlarmTab(service.rootInActiveWindow)
                    if (target != null) {
                        currentCoroutineContext().ensureActive()
                        val fresh = AlarmDestination.zteAlarmTab(service.rootInActiveWindow)
                        if (fresh == target && service.unlocked() && service.foregroundPackage() == pkg &&
                            AgentController.accessSession.current.value == authorization) {
                            switchedAlarmTab = true
                            fresh.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK)
                        }
                    }
                }
                stable = if (destinationVerified) stable + 1 else 0
                if (stable == 7) break
                delay(150)
            }
            service.unlocked()
        } == true) {
            if (action == Action.ALARMS) throw TaskFailure(TaskResult.HUMAN_INTERVENTION_REQUIRED,
                "Could not verify the alarm list. Check the Alarms tab in the Clock app. No alarms were changed.")
            if (action == Action.CONTACTS) throw TaskFailure(TaskResult.HUMAN_INTERVENTION_REQUIRED,
                "Could not verify the Contacts screen. If asked, select an app or respond to the permission request and try again. Zerage did not read any contacts.")
            "Could not verify the requested screen. If Android is asking for permission, respond and try again."
        }
        return summary
    }
}
