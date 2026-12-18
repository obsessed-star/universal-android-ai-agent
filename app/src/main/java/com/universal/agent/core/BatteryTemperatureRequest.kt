package com.universal.agent.core

import java.util.Locale

/** Explicit battery readings only: never equates battery and processor temperatures. */
internal object BatteryTemperatureRequest {
    private val forms=listOf(
        Regex("""(?:(?:(?:telefon|cihaz)(?:um)? (?:cok |baya )?isin(?:di|mis)|(?:telefon|cihaz)(?:um)? cok sicak)[,.] )?(?:(?:telefonun|telefonumun|telefonumda|cihazin|cihazimin) )?(?:pil|batarya)(?:in|nin|m|min)? (?:kac derece|ne kadar sicak|sicakligi(?: (?:kac(?: derece)?|ne(?: kadar)?|nedir))?|sicakligini (?:bana )?(?:goster|soyle|oku))"""),
        Regex("""(?:pilin|bataryanin) kac derece oldugunu (?:goster|soyle)""")
    )
    fun matches(s:String):Boolean {
        if(s.length>145 || s.any{it.isISOControl() || Character.getType(it)==Character.FORMAT.toInt()})return false
        val line=LocalSpelling.fold(s.trim().lowercase(Locale.forLanguageTag("tr"))).replace(Regex(" +")," ")
            .trimEnd('?','!','.').trimEnd().removePrefix("lutfen ").removeSuffix(" lutfen")
            .replace("sicaklgi","sicakligi").replace("sickligi","sicakligi")
        return forms.any{it.matches(line)}
    }
}