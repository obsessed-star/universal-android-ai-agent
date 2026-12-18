package com.universal.agent.core

import java.util.Locale

internal object LargePrintCommand {
    private val patterns=Regex("""(?:lutfen )?(?:buyuk yaziyla goster|buyuk puntoda goster|(?:bu |su )?metni buyuk goster|(?:bunu|sunu) buyuk goster|okuma gorunumu|show (?:this|the text|this text|it) in (?:large print|big letters)|(?:show|display) in large print)(?: lutfen)?""")
    private fun normalize(s:String)=LocalSpelling.fold(s.trim().lowercase(Locale.forLanguageTag("tr"))).replace(Regex(" +")," ")
    fun isRequest(input:String):Boolean{
        val text=normalize(input.take(100))
        val match=patterns.find(text) ?: return false
        return match.range.first==0 && (match.range.last==text.lastIndex || text[match.range.last+1] in ": ?!.\n")
    }
    fun parse(input:String):String? {
        if(input.length>2300)return null
        val split=input.indexOf(':')
        if(split<1 || !patterns.matches(normalize(input.substring(0,split))))return null
        val text=input.substring(split+1).trim()
        return text.takeIf{it.length in 1..2000 && it.none{c->c.isISOControl() && c !in "\r\n\t"}}
    }
}

internal enum class ReadingScale(val sp:Int){
    LARGE(28), EXTRA_LARGE(36), HUGE(48), MAXIMUM(60);
    fun bigger()=entries[(ordinal+1).coerceAtMost(entries.lastIndex)]
    fun smaller()=entries[(ordinal-1).coerceAtLeast(0)]
}
