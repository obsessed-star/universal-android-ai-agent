package com.universal.agent.core

import java.util.Locale

internal object SpeechCommand {
    private val pattern=Regex("""(?:lutfen )?(?:sesli oku(?:r musun)?|(?:bu |su )?metni sesli oku(?:r musun)?|yazdigimi sesli oku|yaziyi sesli oku|bunu sesli oku|sunu sesli oku)(?: lutfen)?""")
    private fun fold(s:String)=LocalSpelling.fold(s.trim().lowercase(Locale.forLanguageTag("tr"))).replace(Regex(" +")," ")
    fun isRequest(input:String):Boolean = isLiteral(input) || isCalculatedRequest(input)
    fun isCalculatedRequest(input:String):Boolean = !isLiteral(input) && !ListComparison.isRequest(input) && SpokenResult.isRequest(input)
    private fun isLiteral(input:String):Boolean {
        val s=fold(input.take(100))
        val m=pattern.find(s) ?: return false
        return m.range.first==0 && (m.range.last==s.lastIndex || s[m.range.last+1] in " :?!.\n\t")
    }
    fun payload(input:String):String? {
        if(isCalculatedRequest(input))return SpokenResult.calculate(input)
        if(input.length>1100)return null
        val i=input.indexOf(':')
        if(i<1 || !pattern.matches(fold(input.substring(0,i))))return null
        return input.substring(i+1).trim().takeIf { it.length in 1..1000 &&
            it.none { c -> c.isISOControl() && c!='\n' && c!='\r' && c!='\t' } }
    }
}
