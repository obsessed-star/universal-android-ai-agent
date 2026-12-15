package com.universal.agent.core

import android.content.Context
import android.os.PowerManager
import java.util.Locale

/** A read-only snapshot, not proof of the reason or of how bright the physical display is. */
internal object ScreenDimming {
    private val variants=listOf(
        Regex("""(?:(?:telefon(?:un|umun)? )?ekran(?:im|i)?|ekranin parlakligi) (?:niye |neden )?(?:bir anda |durduk yere |kendi kendine |cok )?(?:karardi|karariyor|karanlik(?:lasti)?|soluk|kisildi|azaldi|dustu)(?: (?:bir bak|gibi|neden|niye))?"""),
        Regex("""(?:parlaklik|ekran parlakligi) (?:niye |neden )?(?:durduk yere |birden |bir anda |kendi kendine )?(?:dustu|dusuyor|azaldi|azaliyor|kisildi|kisiliyor)"""),
        Regex("""ekran los oldu""")
    )
    fun matches(s:String):Boolean {
        if(s.length>125 || s.any{it.isISOControl() || Character.getType(it)==Character.FORMAT.toInt()})return false
        val line=LocalSpelling.fold(s.trim().lowercase(Locale.forLanguageTag("tr")))
            .replace(Regex(" +")," ").trimEnd('?','!','.').trimEnd()
            .removePrefix("lutfen ").removeSuffix(" lutfen").replace("karradi","karardi")
        return variants.any{it.matches(line)}
    }
    internal fun details(brightness:String?,saving:Boolean?):List<String> = listOf(
        brightness ?: "Android parlaklık ayarını doğrulayamadı.",
        when(saving){true->"Pil tasarrufu açık";false->"Pil tasarrufu kapalı";null->"Pil tasarrufu durumu okunamadı."},
        "Bunlar mevcut ayarlardır; ekranın neden karardığını kesinleştirmez. Hiçbir ayar değiştirilmedi."
    )
    fun read(c:Context):List<String> = details(
        runCatching{DisplayStatus.read(c,includeLevel=true)}.getOrNull(),
        runCatching{c.getSystemService(PowerManager::class.java)?.isPowerSaveMode}.getOrNull()
    )
}