package com.universal.agent.core

import java.util.Locale

/** Distinguishes hiding preview content from hiding notifications. Changes neither. */
internal object LockNoticePrivacy {
    enum class Goal(val hint:String){
        CONTENT("Bildirimler kalsın ama ayrıntılar görünmesin istiyorsan Hassas içerik seçeneğini kontrol et."),
        ALL("Kilit ekranında hiç bildirim istemiyorsan Bildirimleri gösterme seçeneğini ara."),
        VIEW("Kilit ekranındaki bildirimleri veya yalnızca hassas içeriği burada yönetebilirsin.")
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
        val navigation=if(fallback)"Bu cihazda doğrudan kısayol yok. Bildirim ayarları açılacak; Kilit ekranında bildirimler bölümüne bak."
            else "Android’in kilit ekranı bildirim ayarları açılacak."
        return "$navigation ${goal.hint} Orbit bu seçimi senin yerine değiştirmez."
    }
}
