package com.universal.agent.core

import java.util.Locale

/** Distinguishes hiding preview content from hiding notifications. Changes neither. */
internal object LockNoticePrivacy {
    enum class Goal(val hint:String){
        CONTENT("To show notifications without details, check the Sensitive notifications setting."),
        ALL("To hide all lock screen notifications, select the option to hide notifications."),
        VIEW("Choose whether to hide notifications or just sensitive details here.")
    }
    private val tr=Locale.forLanguageTag("tr")
    private val rules=mapOf(
        Goal.CONTENT to Regex("""telefon kilitliyken mesaj icerigi gorunmesin|kilit ekraninda (?:mesaj|bildirim) icerigini gizle|kilit ekraninda mesajlarin ici gorunmesin|bildirim gelsin ama kilit ekraninda icerigi gorunmesin|mesajlar kilit ekraninda okunmasin|kilit ekraninda mesaj onizlemelerini gizle"""),
        Goal.ALL to Regex("""kilit ekraninda (?:hic )?bildirim gorunmesin|kilit ekranindaki bildirimleri (?:gizle|gosterme)|telefon kilitliyken bildirim(?:ler)? gorunmesin"""),
        Goal.VIEW to Regex("""kilit ekrani bildirim(?:lerini| ayarlarini) (?:ac|goster)|kilit ekranindaki bildirim ayarlari nerede""")
    )
    fun parse(s:String):Goal? {
        if(s.length>145 || s.any{it.isISOControl() || Character.getType(it)==Character.FORMAT.toInt()})return null
        val v=LocalSpelling.fold(s.trim().lowercase(tr)).replace(Regex(" +")," ")
            .trimEnd('?','!','.').trimEnd().removePrefix("lutfen ").removeSuffix(" lutfen")
        return rules.entries.singleOrNull{it.value.matches(v)}?.key
    }
    fun guidance(goal:Goal,fallback:Boolean):String {
        val navigation=if(fallback)"No direct shortcut on this phone. Look for Lock screen notifications in Notification settings."
            else "Open Android lock screen notification settings."
        return "$navigation ${goal.hint} Orbit will leave the choice to you."
    }
}
