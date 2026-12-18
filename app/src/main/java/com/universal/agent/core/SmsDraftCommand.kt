package com.universal.agent.core

import java.util.Locale

/** Validates a single typed recipient and preserves literal draft text. */
internal object SmsDraftCommand {
    data class Draft(val recipient:String,val body:String)
    private val tr=Locale.forLanguageTag("tr")
    private val header=Regex("""(?:sms|yazi mesaji) taslagi(?: hazirla| olustur)?""")
    private val prefix=Regex("""^(?:sms|yazi mesaji) taslagi(?=[:\s?!]|$)""")
    private val englishHeader=Regex("""(?:draft|prepare|write) (?:an? )?(?:sms|text message)(?: draft)?""")
    private val phone=Regex("""\+?(?:[0-9]+|(?:[0-9]+[ -]?)?\([0-9]{2,4}\))(?:(?:[ -])[0-9]+)*""")
    private fun fold(s:String)=LocalSpelling.fold(s.trim().lowercase(tr)).replace(Regex("[ \t]+")," ")
    private fun matchesHeader(s:String)=header.matches(fold(s)) ||
        englishHeader.matches(s.trim().lowercase(Locale.ROOT).replace(Regex("[ \t]+")," ").removePrefix("please "))
    fun isRequest(s:String):Boolean {
        val colon=s.indexOf(':')
        return prefix.containsMatchIn(fold(s.take(100))) ||
            (colon in 2..100 && matchesHeader(s.substring(0,colon)))
    }
    fun parse(s:String):Draft? {
        if(s.length>610 || s.any{it.isISOControl() && it !in "\r\n\t" ||
                Character.getType(it)==Character.FORMAT.toInt() && it!='\u200d'})return null
        val colon=s.indexOf(':')
        if(colon<1 || !matchesHeader(s.substring(0,colon)))return null
        val separator=s.indexOf('|',colon+1)
        if(separator<0)return null
        val supplied=s.substring(colon+1,separator).trim().replace(Regex(" +")," ")
        if(!phone.matches(supplied))return null
        val number=supplied.filter{it in "0123456789+"}
        val digits=number.removePrefix("+")
        if(digits.length !in 8..15 || number.startsWith("+0") || digits.all{it=='0'})return null
        val body=s.substring(separator+1).trim()
        if(body.length !in 1..480)return null
        return Draft(number,body)
    }
}
