package com.universal.agent.core

import java.util.Locale

/** Only complete, read-only questions. Never turns a related directive into a write. */
internal object EverydayReadQuestions {
    private val tr = Locale.forLanguageTag("tr")
    private val spaces = Regex("""\s+""")
    private val targets = mapOf(
        PhoneTask.Action.DEVICE_MODEL to Regex("""(?:bu cihaz tam olarak hangi model|telefonun model adi ne|bu telefonun tam modelini soyle|telefonumun mo(?:del|dle)i hangisi)"""),
        PhoneTask.Action.ANDROID_RELEASE to Regex("""(?:bu telefon android kac kullaniyor|android kac yuklu bu telefonda|telefonda android'?in hangi versiyonu kurulu|android suru(?:mu|um) kac bu cihazda)"""),
        PhoneTask.Action.ANDROID_PATCH_LEVEL to Regex("""(?:guvenlik yamasinin tarihi kactir|android'?in son yuklu guvenlik yamasi hangi gunden|telefonda kurulu guvenlik yamasi ne tarihli|guvenlik ya(?:ma|am)sinin tarihi ne)"""),
        PhoneTask.Action.DEVICE_BRAND to Regex("""(?:bu telefonun markasi (?:ne|hangisi)|telefonum hangi marka|cihazin markasini (?:bana )?soyle|telefonun (?:markasi|makrasi) ne)"""),
        PhoneTask.Action.WIFI_LINK to Regex("""(?:(?:evdeki )?kablosuz aga (?:su an )?baglanmis miyim|kablosuz modeme (?:bagli miyim|bagliyim mi)|(?:telefon )?wi-?fi'?ye (?:gercekten )?bagli mi)"""),
        PhoneTask.Action.ACTIVE_CONNECTION to Regex("""(?:internet(?:im)? su an kablosuzdan mi (?:geliyor, telefondaki paketten mi|mobil veriden mi geliyor)|(?:bu )?telefon internete kablosuzdan mi mobil veriden mi cikiyor)"""),
        PhoneTask.Action.DND_STATUS to Regex("""(?:(?:bildirimleri susturan )?rahatsiz etmeyin modu calisiyor mu|(?:telefonda )?rahatsiz etmeyin (?:su an )?devrede mi)"""),
        PhoneTask.Action.STORAGE_FREE_PERCENT to Regex("""(?:(?:telefon )?hafiza(?:nin|sinin) yuzde kaci (?:(?:hala|hâlâ) )?bos|depolamanin yuzde kacini daha kullanabilirim)"""),
        PhoneTask.Action.AUTO_ROTATE_STATUS to Regex("""telefonu (?:yan |yana )?(?:cevirdigimde|cevirince|yatirinca) ekran(?: da)?(?: kendi kendine)? (?:doner mi|donecek mi)"""),
        PhoneTask.Action.AUTO_BRIGHTNESS_STATUS to Regex("""(?:ekran isigini|(?:ekran )?parlakligi(?:ni)?) telefon (?:kendi mi ayarliyor|kendisi mi ayarliyor|kendi kendine ayarliyor mu)"""),
        PhoneTask.Action.CHARGE_STATUS to Regex("""(?:(?:prize|sarja) takili ama (?:gercekten )?sarj oluyor mu|kablo (?:bagliyken|takiliyken) pil (?:dolmaya devam ediyor mu|doluyor mu)|(?:telefon )?sarjda ama pil doluyor mu)"""),
        PhoneTask.Action.RINGER_MODE_STATUS to Regex("""(?:(?:bu )?telefon(?:un)? zil modu sessiz mi yoksa titresimde mi|(?:bu )?telefon zil calacak mi yoksa titresimde mi)"""),
        PhoneTask.Action.SCREEN_TIMEOUT_STATUS to Regex("""(?:ekran bosta kalinca (?:kac saniyede|kac dakikada|ne kadar surede) (?:karariyor|kapaniyor)|telefona dokunmazsam ekran (?:ne kadar surede|kac saniyede|kac dakikada) kapanir)"""),
        PhoneTask.Action.AUTO_CLOCK_STATUS to Regex("""(?:(?:telefon|telefonun) saati (?:kendiliginden|kendi kendine) mi ayarlaniyor|saatini telefon kendi kendine mi ayarliyor)""")
    )
    private val english=mapOf(
        PhoneTask.Action.BATTERY_LEVEL to Regex("""what(?: is|['’]s) (?:my|the) battery percentage|(?:check|show(?: me)?) (?:my|the) battery (?:level|percentage)"""),
        PhoneTask.Action.STORAGE_FREE to Regex("""how much (?:internal )?storage is (?:free|left|available)|(?:check|show(?: me)?) (?:the )?(?:available|free) storage"""),
        PhoneTask.Action.CLOCK_TIME to Regex("""what time is it|(?:show|tell) me (?:the )?(?:device |local )?time"""),
        PhoneTask.Action.CALENDAR_DATE to Regex("""what(?: is|['’]s) (?:the date today|today['’]s date)|show (?:me )?(?:the )?(?:device |current )?date""")
    )
    fun parse(input: String): PhoneTask.Action? {
        if (input.length > 150 || input.any { it.isISOControl() }) return null
        val folded = LocalSpelling.fold(input.lowercase(tr)).trim().trimEnd('?', '.', '!')
             .replace('’', '\'').replace(spaces, " ").removePrefix("lutfen ").removeSuffix(" lutfen")
        val en=input.trim().lowercase(Locale.ROOT).trimEnd('?','.','!').replace(spaces," ")
            .removePrefix("please ").removeSuffix(" please")
        return targets.entries.singleOrNull { (_, pattern) -> pattern.matches(folded) }?.key
            ?: english.entries.singleOrNull { (_, pattern) -> pattern.matches(en) }?.key
    }
}